package dev.whsp.data

/** Posts the phone's notifications for messages a push brought (docs/MOBILE.md, A6), and takes them down once they're done with. */
interface Notifier {
    /** Shows [message] from the topic called [topicName], on its priority's channel; nothing while notifications are off. */
    suspend fun show(message: OpenedMessage, topicName: String)

    /** Takes down what's shown for [ids]: read or deleted, here or elsewhere. */
    fun cancel(ids: Collection<String>)
}
