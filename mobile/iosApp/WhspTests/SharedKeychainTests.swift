import Security
import WhspShared
import XCTest

/// What the app keeps in the Keychain for its Notification Service Extension (docs/IOS.md §2.2), read back the way the extension
/// reads it (mobile/push's `KeychainItem`, in the App Group both belong to): the session and this install's push keys. Inside
/// the app, against the real Keychain; that the extension's own process reads them is seen on a simulator (docs/IOS.md §1).
@MainActor
final class SharedKeychainTests: XCTestCase {
    private let service = "dev.whsp.test.shared.\(UUID().uuidString)"
    private lazy var shared = KeychainItem(service: service, group: KeychainItem.companion.APP_GROUP)

    override func tearDown() async throws {
        shared.delete()
        SecItemDelete(anyGroup() as CFDictionary)
    }

    func testTheSessionTheAppWritesIsWhatTheExtensionReads() async throws {
        try await KeychainSecretStore(service: service).write(secret: bytes([1, 2, 3]))
        let read = try XCTUnwrap(shared.read())
        XCTAssertEqual((0..<read.size).map { read.get(index: $0) }, [1, 2, 3])
        XCTAssertEqual(try groups(), [KeychainItem.companion.APP_GROUP])
    }

    func testPushKeysAreMadeOnceAndReadAsTheExtensionReadsThem() async throws {
        let store = PushKeyStore(item: shared)
        let made = try await store.keys()
        let again = try await store.keys()
        XCTAssertEqual(made.registered, again.registered)
        let read = KeptKt.decodePushKeys(kept: try XCTUnwrap(shared.read()))
        XCTAssertEqual(read.registered, made.registered)
        XCTAssertEqual(read.privateKey.size, 32)
        store.forget()
        let new = try await store.keys()
        XCTAssertNotEqual(new.registered, made.registered)
    }

    func testASessionKeptBeforeTheGroupMovesIntoIt() throws {
        // As a build before the extension wrote it: no access group named, so the app's own default.
        var old = anyGroup()
        old[kSecValueData as String] = Data([4, 5])
        old[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        XCTAssertEqual(SecItemAdd(old as CFDictionary, nil), errSecSuccess)
        let before = try groups()
        try XCTSkipIf(before == [KeychainItem.companion.APP_GROUP], "this build's default access group is the App Group itself")
        XCTAssertNil(shared.read())

        XCTAssertTrue(shared.adopt())
        let read = try XCTUnwrap(shared.read())
        XCTAssertEqual((0..<read.size).map { read.get(index: $0) }, [4, 5])
        XCTAssertEqual(try groups(), [KeychainItem.companion.APP_GROUP])
        // Nothing left to move.
        XCTAssertFalse(shared.adopt())
    }

    /// The test's item in whichever access group it is: a query that names none.
    private func anyGroup() -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: "session"]
    }

    /// The access groups that hold the test's item.
    private func groups() throws -> [String] {
        var query = anyGroup()
        query[kSecReturnAttributes as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitAll
        var result: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return [] }
        XCTAssertEqual(status, errSecSuccess)
        let items = try XCTUnwrap(result as? [[String: Any]])
        return items.compactMap { $0[kSecAttrAccessGroup as String] as? String }
    }
}
