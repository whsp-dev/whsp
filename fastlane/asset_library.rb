# The product page header and the search results image, one of each per language. fastlane has no action for them yet, so this
# speaks the App Store Connect API's asset library itself: an image is uploaded into the app's library, then placed on a
# version's localisation. Used by the Fastfile's appstore_headers, after app_store_connect_api_key has set Spaceship's token.

require "digest"
require "json"
require "net/http"

module AssetLibrary
  UI = FastlaneCore::UI
  HOST = "api.appstoreconnect.apple.com"
  # What each placement shows: the render's name in mobile/store/framed/appstore/<locale>/.
  PLACEMENTS = {
    "PRODUCT_PAGE_HEADER_ASSET" => "search-header-3840x1646",
    "APP_STORE_SEARCH_RESULTS_ASSET" => "search-header-5244x2950",
  }.freeze
  # A version's placements can change only in these states; in review, Apple refuses.
  EDITABLE = %w[PREPARE_FOR_SUBMISSION DEVELOPER_REJECTED REJECTED METADATA_REJECTED INVALID_BINARY].freeze

  class << self
    # Gives every localisation of the app's version its own two images, leaving the ones already in place. Returns the number
    # changed. With dry_run it only says what it would change.
    def place(bundle_id:, version:, folder:, locales: nil, dry_run: false)
      app = get("/v1/apps?filter[bundleId]=#{bundle_id}")["data"].first
      UI.user_error!("No app with the bundle id #{bundle_id} on App Store Connect") unless app
      record = get("/v1/apps/#{app['id']}/appStoreVersions?filter[versionString]=#{version}&filter[platform]=IOS")["data"].first
      UI.user_error!("No version #{version} on App Store Connect") unless record
      state = record["attributes"]["appVersionState"]
      UI.user_error!("Version #{version} is #{state}: its images can't be changed") unless dry_run || EDITABLE.include?(state)

      library = nil
      changed = 0
      localisations = get("/v1/appStoreVersions/#{record['id']}/appStoreVersionLocalizations?limit=50")["data"]
      localisations.sort_by { |l| l["attributes"]["locale"] }.each do |localisation|
        locale = localisation["attributes"]["locale"]
        next if locales && !locales.include?(locale)

        placed = get("/v1/appStoreVersionLocalizations/#{localisation['id']}/placements?limit=200&include=image")["data"]
        PLACEMENTS.each do |type, render|
          file = File.join(folder, locale, "#{render}.png")
          UI.user_error!("No render at #{file}") unless File.exist?(file)
          current = placed.find { |p| p["attributes"]["placementType"] == type }
          next if current && same?(current.dig("relationships", "image", "data", "id"), file, "#{render}-#{locale}")

          changed += 1
          UI.message("#{locale}: #{dry_run ? 'would place' : 'placing'} #{render}")
          next if dry_run

          # A reference name can't be used twice in the library: the content's hash keeps a new render's apart.
          name = "#{render}-#{locale}-#{Digest::SHA256.file(file).hexdigest[0, 8]}.png"
          library ||= images(app["id"])
          image = library.find { |i| i["attributes"]["referenceName"] == name && ready?(i) }
          image_id = image ? image["id"] : upload(app["id"], file, name)
          # One of each per localisation, and a placement can't be changed: the old one goes first.
          request("DELETE", "/v1/appAssetLibraryPlacements/#{current['id']}") if current
          create_placement(type, image_id, localisation["id"])
        end
      end
      changed
    end

    private

    def request(method, path, body = nil)
      uri = URI("https://#{HOST}#{path}")
      headers = { "Authorization" => "Bearer #{Spaceship::ConnectAPI.token.text}", "Content-Type" => "application/json" }
      message = Net::HTTPGenericRequest.new(method, !body.nil?, true, uri, headers)
      response = Net::HTTP.start(uri.host, uri.port, use_ssl: true) { |http| http.request(message, body && JSON.dump(body)) }
      json = response.body.to_s.empty? ? {} : JSON.parse(response.body)
      return json if response.is_a?(Net::HTTPSuccess)

      details = (json["errors"] || []).map { |e| e["detail"] }.join("; ")
      UI.user_error!("App Store Connect #{response.code} on #{method} #{path}: #{details}")
    end

    def get(path)
      request("GET", path)
    end

    def images(app_id)
      all = []
      path = "/v1/appAssetLibraries/#{app_id}/images?limit=200"
      while path
        page = get(path)
        all.concat(page["data"])
        path = page.dig("links", "next")&.delete_prefix("https://#{HOST}")
      end
      all
    end

    def ready?(image)
      %w[PREPARE_FOR_SUBMISSION APPROVED].include?(image["attributes"]["state"])
    end

    # The library keeps no checksum: the same name and size is taken to be the same render.
    def same?(image_id, file, prefix)
      attributes = get("/v1/appAssetLibraryImages/#{image_id}")["data"]["attributes"]
      attributes["referenceName"].start_with?(prefix) && attributes["fileSize"] == File.size(file)
    end

    def upload(app_id, file, name)
      data = File.binread(file)
      image = request("POST", "/v1/appAssetLibraryImages", { data: {
        type: "appAssetLibraryImages",
        attributes: { fileName: name, referenceName: name, fileSize: data.bytesize, category: "CREATIVE_ASSETS" },
        relationships: { assetLibrary: { data: { type: "appAssetLibraries", id: app_id } } },
      } })["data"]
      image["attributes"]["uploadOperations"].each { |operation| send_part(operation, data) }
      id = image["id"]
      request("PATCH", "/v1/appAssetLibraryImages/#{id}",
              { data: { type: "appAssetLibraryImages", id: id, attributes: { uploaded: true } } })
      wait_until_processed(id, name)
    end

    # The upload addresses are signed already: they get the headers they ask for and no token.
    def send_part(operation, data)
      uri = URI(operation["url"])
      headers = operation["requestHeaders"].to_h { |header| [header["name"], header["value"]] }
      part = data.byteslice(operation["offset"], operation["length"])
      response = Net::HTTP.start(uri.host, uri.port, use_ssl: true) do |http|
        http.send_request(operation["method"], uri.request_uri, part, headers)
      end
      UI.user_error!("Uploading an image failed with #{response.code}") unless response.is_a?(Net::HTTPSuccess)
    end

    def wait_until_processed(id, name)
      60.times do
        attributes = get("/v1/appAssetLibraryImages/#{id}")["data"]["attributes"]
        return id if attributes["state"] == "PREPARE_FOR_SUBMISSION"

        UI.user_error!("App Store Connect refused #{name}: #{attributes['stateDetails']}") if attributes["state"] == "FAILED"
        sleep(3)
      end
      UI.user_error!("App Store Connect is still processing #{name}: run the lane again")
    end

    def create_placement(type, image_id, localisation_id)
      request("POST", "/v1/appAssetLibraryPlacements", { data: {
        type: "appAssetLibraryPlacements",
        attributes: { placementType: type, placementGroup: "DEFAULT_PROFILE" },
        relationships: {
          image: { data: { type: "appAssetLibraryImages", id: image_id } },
          appStoreVersionLocalization: { data: { type: "appStoreVersionLocalizations", id: localisation_id } },
        },
      } })
    end
  end
end
