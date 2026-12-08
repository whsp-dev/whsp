import Foundation
import UserNotifications
import WhspPush

/// The Notification Service Extension (docs/IOS.md §2.4): the system hands it each push before showing it, with the placeholder
/// the server sent ("New message"). The push's encrypted body is opened on this phone by the Kotlin code the app shares
/// (WhspPush, mobile/push), and the placeholder becomes the message: its topic's name, its text, and how many more came with it.
/// Whenever that can't be done (signed out, no connection for a message too long to carry, a push that isn't ours) or takes too
/// long, the placeholder is delivered as it came. When the server won't give the message to a version this old, one "Update whsp"
/// notification shows in its place, replacing the last (design/force-update.md).
final class NotificationService: UNNotificationServiceExtension {
    private let delivery = Delivery()
    private let handler = NotificationService.makeHandler()

    override func didReceive(
        _ request: UNNotificationRequest,
        withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        let delivery = delivery
        delivery.begin(placeholder: request.content, handler: contentHandler)
        guard let handler, let blob = request.content.userInfo[NoticeInfo.shared.BLOB] as? String else {
            delivery.finish(with: nil)
            return
        }
        handler.handle(
            blob: blob,
            completion: { notice in
                guard let notice else {
                    delivery.finish(with: nil)
                    return
                }
                delivery.read(notice)
                // What's showing already decides what this one replaces.
                UNUserNotificationCenter.current().getDeliveredNotifications { shown in delivery.finish(shown: shown) }
            },
            updateRequired: {
                UNUserNotificationCenter.current().getDeliveredNotifications { shown in delivery.finishUpdate(shown: shown) }
            }
        )
    }

    override func serviceExtensionTimeWillExpire() {
        handler?.cancel()
        delivery.finish(with: nil)
    }

    /// The Kotlin side, for the server the build names (Info.plist, as the app's); nil if it names none, and every push then
    /// keeps its placeholder. It tells the server it's the app's version, which the extension shares, or the one a Debug build
    /// claims (WhspClaimedVersion, as the app's).
    private static func makeHandler() -> PushHandler? {
        guard let server = Bundle.main.infoDictionary?["WhspServer"] as? String, !server.isEmpty else { return nil }
        let claimed = Bundle.main.infoDictionary?["WhspClaimedVersion"] as? String ?? ""
        let version = claimed.isEmpty ? Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.0.0" : claimed
        #if DEBUG
            let debug = true
        #else
            let debug = false
        #endif
        return PushHandler(server: server, version: version, debug: debug)
    }

    /// The notification for `notice`, made from the placeholder so it keeps what the server set (the interruption level and the
    /// sound, by the message's priority), given the notifications `shown` already.
    fileprivate static func content(
        for notice: PushNotice,
        replacing placeholder: UNNotificationContent,
        shown: [UNNotification]
    ) -> UNNotificationContent? {
        guard let content = placeholder.mutableCopy() as? UNMutableNotificationContent else { return nil }
        let now = Int64(Date().timeIntervalSince1970 * 1000)
        // Notifications don't come down by themselves when their message expires, and the app may not run for days: each push
        // takes down the ones that have run out since.
        let expired = shown.filter { ($0.request.content.userInfo[NoticeInfo.shared.EXPIRES_AT_MS] as? Int64 ?? .max) <= now }
        // The same message twice (a push sent again, or the newest fetched for two pushes): the earlier one goes, so one shows.
        let earlier = shown.filter { $0.request.content.userInfo[NoticeInfo.shared.MESSAGE_ID] as? String == notice.messageId }
        let stale = (expired + earlier).map(\.request.identifier)
        if !stale.isEmpty { UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: stale) }

        content.title = notice.title
        content.subtitle = notice.subtitle ?? ""
        var lines = [notice.body ?? String(localized: "push_expired")]
        if notice.count > 1 {
            lines.append(String.localizedStringWithFormat(String(localized: "push_more"), Int(notice.count) - 1))
        }
        content.body = lines.joined(separator: "\n")
        // One thread per topic, so a topic's notifications gather.
        content.threadIdentifier = notice.topicId
        // What a tap opens and what the app takes down (NotificationTaps, IosNotifier); the encrypted body has done its work.
        var info = placeholder.userInfo
        info[NoticeInfo.shared.BLOB] = nil
        info[NoticeInfo.shared.MESSAGE_ID] = notice.messageId
        info[NoticeInfo.shared.TOPIC_ID] = notice.topicId
        info[NoticeInfo.shared.EXPIRES_AT_MS] = notice.expiresAtMs?.int64Value
        content.userInfo = info
        return notice.unwanted || !earlier.isEmpty ? unwanted(content) : content
    }

    /// "Update whsp to read new messages.", in place of a message the server won't give a version this old: the one before it
    /// comes down, so one shows however many pushes come, and only the first makes a sound. A tap opens the app, which shows
    /// Update whsp.
    fileprivate static func update(replacing placeholder: UNNotificationContent, shown: [UNNotification]) -> UNNotificationContent? {
        guard let content = placeholder.mutableCopy() as? UNMutableNotificationContent else { return nil }
        let earlier = shown.filter { $0.request.content.userInfo[NoticeInfo.shared.UPDATE] as? Bool == true }
        if !earlier.isEmpty {
            UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: earlier.map(\.request.identifier))
        }
        content.title = String(localized: "push_update_title")
        content.subtitle = ""
        content.body = String(localized: "push_update")
        content.threadIdentifier = NoticeInfo.shared.UPDATE
        var info = placeholder.userInfo
        info[NoticeInfo.shared.BLOB] = nil
        info[NoticeInfo.shared.UPDATE] = true
        content.userInfo = info
        return earlier.isEmpty ? content : unwanted(content)
    }

    /// What shows for a push nobody should be told about: a message that had expired when it arrived, one in a topic muted since
    /// this phone last registered, or one already shown. An extension can't drop a notification without the
    /// `com.apple.developer.usernotifications.filtering` entitlement, so the least that can show does: the same notification
    /// with no sound and no interruption (and, for an expired message, none of its text). Once Apple grants the entitlement,
    /// return `UNNotificationContent()` here instead, and nothing shows.
    private static func unwanted(_ content: UNMutableNotificationContent) -> UNNotificationContent {
        content.sound = nil
        content.interruptionLevel = .passive
        return content
    }
}

/// One push's way out: the content handler is called exactly once, with what the extension made or else the placeholder,
/// whichever of the Kotlin side and the system's time limit gets there first (they come on different threads, as do the
/// system's answers, so what they share is kept here, behind a lock).
private final class Delivery: @unchecked Sendable {
    private let lock = NSLock()
    private var placeholder: UNNotificationContent?
    private var handler: ((UNNotificationContent) -> Void)?
    private var notice: PushNotice?

    func begin(placeholder: UNNotificationContent, handler: @escaping (UNNotificationContent) -> Void) {
        lock.withLock {
            self.placeholder = placeholder
            self.handler = handler
            self.notice = nil
        }
    }

    /// What the push turned out to say, until `finish(shown:)` makes its notification.
    func read(_ notice: PushNotice) {
        lock.withLock { self.notice = notice }
    }

    /// Delivers the notification for what was read, given the notifications `shown` already.
    func finish(shown: [UNNotification]) {
        let (placeholder, notice) = lock.withLock { (self.placeholder, self.notice) }
        guard let placeholder, let notice else {
            finish(with: nil)
            return
        }
        finish(with: NotificationService.content(for: notice, replacing: placeholder, shown: shown))
    }

    /// Delivers "Update whsp" in place of the message, made from the placeholder, given the notifications `shown` already. The
    /// placeholder is read here, under the lock, so no closure captures the request, which isn't Sendable.
    func finishUpdate(shown: [UNNotification]) {
        guard let placeholder = lock.withLock({ self.placeholder }) else {
            finish(with: nil)
            return
        }
        finish(with: NotificationService.update(replacing: placeholder, shown: shown))
    }

    /// Delivers `content`, or the placeholder as it came when there is none; only the first call does anything.
    func finish(with content: UNNotificationContent?) {
        let (placeholder, handler) = lock.withLock {
            defer { self.handler = nil }
            return (self.placeholder, self.handler)
        }
        guard let handler, let shown = content ?? placeholder else { return }
        handler(shown)
    }
}
