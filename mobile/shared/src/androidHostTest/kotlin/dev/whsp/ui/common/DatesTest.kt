package dev.whsp.ui.common

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.ZoneOffset
import java.util.Locale
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatesTest {
    @Test
    fun `a us phone set to 24 hours writes the time without a day period`() {
        assertEquals("14:05", time(hour24 = true, Locale.US))
    }

    @Test
    fun `a british phone set to 12 hours writes the time with a day period`() {
        assertEquals("2:05 pm", time(hour24 = false, Locale.UK))
    }

    @Test
    fun `each locale keeps its own clock when the phone follows it`() {
        assertEquals("2:05 PM", time(hour24 = false, Locale.US))
        assertEquals("14:05", time(hour24 = true, Locale.UK))
    }

    @Test
    fun `the date and time keep the locale's date with the phone's clock`() {
        assertEquals("6 Dec 2026, 2:05 pm", dateTime(hour24 = false, Locale.UK))
        assertEquals("Dec 6, 2026, 14:05", dateTime(hour24 = true, Locale.US))
    }

    private fun time(hour24: Boolean, locale: Locale) = plain(formatTime(AFTERNOON, hour24, locale, ZoneOffset.UTC))

    private fun dateTime(hour24: Boolean, locale: Locale) = plain(formatDateTime(AFTERNOON, hour24, locale, ZoneOffset.UTC))

    /** With every space a plain one: which space comes before the day period is the platform's CLDR's choice, not ours. */
    private fun plain(text: String) = text.replace(Regex("[\\u00A0\\u202F]"), " ")

    private companion object {
        /** 2026-12-06 14:05 UTC. */
        const val AFTERNOON = 1_796_565_900_000L
    }
}
