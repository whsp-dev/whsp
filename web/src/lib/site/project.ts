// Where the project lives and its licence, as the site names them (LICENSE at the repository's root, README.md's Licence).
export const REPO = 'https://github.com/whsp-dev/whsp';
export const LICENCE_URL = `${REPO}/blob/main/LICENSE`;
/** The licence's name, a proper name the site never translates. */
export const LICENCE = 'PolyForm Strict';

/** whsp's version (gradle.properties, whsp.version, baked in at build time): the release the install steps download. */
export const VERSION: string = __WHSP_VERSION__;
/** The release files: the CLI's archives, the Android APK and SHA256SUMS. */
export const RELEASES = `${REPO}/releases`;
export const RELEASE_FILES = `${RELEASES}/download/v${VERSION}`;
/** The Homebrew formula, in the tap whsp-dev/homebrew-whsp. */
export const BREW_INSTALL = 'brew install whsp-dev/whsp/whsp';
/** The apt and dnf repositories (whsp-dev/packages, deb-rpm), signed with the key at `whsp.asc`. */
export const PKG = 'https://pkg.whsp.dev';
/** Debian and Ubuntu: the key, the source and the package. */
export const APT_INSTALL = `sudo install -d -m 0755 /etc/apt/keyrings
curl -fsSL ${PKG}/whsp.asc | sudo tee /etc/apt/keyrings/whsp.asc > /dev/null
echo "deb [signed-by=/etc/apt/keyrings/whsp.asc] ${PKG}/deb stable main" | sudo tee /etc/apt/sources.list.d/whsp.list
sudo apt update && sudo apt install whsp-cli`;
/** Fedora: the repository file names the key, and dnf asks to trust it on the first install. */
export const DNF_INSTALL = `sudo curl -fsSL -o /etc/yum.repos.d/whsp.repo ${PKG}/whsp.repo
sudo dnf install whsp-cli`;
/** Arch Linux: the AUR's packages, the release binary and the one built from source. */
export const AUR = 'https://aur.archlinux.org/packages/whsp-cli-bin';
export const AUR_BINARY = 'whsp-cli-bin';
export const AUR_SOURCE = 'whsp-cli';
/** The Android app on Google Play. */
export const PLAY_STORE = 'https://play.google.com/store/apps/details?id=dev.whsp.app';
/** The iPhone and iPad app on the App Store. */
export const APP_STORE = 'https://apps.apple.com/app/id6843646378';
