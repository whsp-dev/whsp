package dev.whsp.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

/** A JSON whole number, as written: digits with an optional minus. */
internal val WHOLE_NUMBER = Regex("-?[0-9]+")

/** [digits] (a [WHOLE_NUMBER]) as an `Int`, one past either end read as that end. */
internal fun saturatedInt(digits: String): Int = digits.toIntOrNull() ?: if (digits.startsWith('-')) Int.MIN_VALUE else Int.MAX_VALUE

/**
 * `ttl_seconds` in a [PublishEnvelope]: a whole number, one too large for an `Int` read as the largest, so a lifetime longer than the
 * server keeps is shortened like any other long one (docs/PROTOCOL.md, Errors, `bad_ttl`) rather than failing to decode. Anything
 * that isn't a whole number still fails.
 */
internal object TtlSecondsSerializer : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("dev.whsp.core.TtlSeconds", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)

    override fun deserialize(decoder: Decoder): Int {
        if (decoder !is JsonDecoder) return decoder.decodeInt()
        val number = (decoder.decodeJsonElement() as? JsonPrimitive)?.takeIf { !it.isString }?.content
        if (number == null || !WHOLE_NUMBER.matches(number)) throw SerializationException("ttl_seconds is not a whole number")
        return saturatedInt(number)
    }
}
