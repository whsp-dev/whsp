import WhspShared
import XCTest

/// The Keychain store (mobile/shared, iosMain) against the real Keychain, inside the app: each test in a service of its own,
/// deleted after it.
@MainActor
final class KeychainSecretStoreTests: XCTestCase {
    private let service = "dev.whsp.test.\(UUID().uuidString)"
    private let pushService = "dev.whsp.test.push.\(UUID().uuidString)"
    private lazy var store = KeychainSecretStore(service: service)

    override func tearDown() async throws {
        try await store.clear()
    }

    func testNothingIsReadBeforeAnythingIsWritten() async throws {
        let read = try await store.read()
        XCTAssertNil(read)
    }

    func testWhatIsWrittenIsReadBack() async throws {
        try await store.write(secret: bytes([1, 2, 3]))
        let stored = try await read()
        XCTAssertEqual(stored, [1, 2, 3])
    }

    func testASecondWriteReplacesTheFirstWhole() async throws {
        try await store.write(secret: bytes((0..<64).map { Int8($0) }))
        try await store.write(secret: bytes([9]))
        let stored = try await read()
        XCTAssertEqual(stored, [9])
    }

    func testAnEmptySecretIsKeptAsEmpty() async throws {
        try await store.write(secret: bytes([]))
        let stored = try await read()
        XCTAssertEqual(stored, [])
    }

    func testClearDeletesTheItemAndClearingNothingIsFine() async throws {
        try await store.write(secret: bytes([1]))
        try await store.clear()
        let read = try await store.read()
        XCTAssertNil(read)
        try await store.clear()
    }

    func testTheFirstLaunchAfterAnInstallForgetsWhatAnEarlierInstallLeft() async throws {
        let suite = "dev.whsp.test.defaults.\(service)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { UserDefaults.standard.removePersistentDomain(forName: suite) }
        let pushKeys = KeychainItem(service: pushService, group: KeychainItem.companion.APP_GROUP)
        defer { pushKeys.delete() }
        try await store.write(secret: bytes([7]))
        pushKeys.write(secret: bytes([6]))
        KeychainSecretStore.companion.prepare(defaults: defaults, service: service, pushKeys: pushService)
        let forgotten = try await store.read()
        XCTAssertNil(forgotten)
        XCTAssertNil(pushKeys.read())
        try await store.write(secret: bytes([8]))
        pushKeys.write(secret: bytes([5]))
        KeychainSecretStore.companion.prepare(defaults: defaults, service: service, pushKeys: pushService)
        let stored = try await read()
        XCTAssertEqual(stored, [8])
        XCTAssertNotNil(pushKeys.read())
    }

    private func read() async throws -> [Int8]? {
        guard let read = try await store.read() else { return nil }
        return (0..<read.size).map { read.get(index: $0) }
    }
}

/// A Kotlin byte array of `values`, as the Kotlin stores take one.
func bytes(_ values: [Int8]) -> KotlinByteArray {
    let array = KotlinByteArray(size: Int32(values.count))
    for (index, value) in values.enumerated() {
        array.set(index: Int32(index), value: value)
    }
    return array
}
