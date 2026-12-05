package dev.whsp.ui.signup

import kotlin.test.Test
import kotlin.test.assertEquals

class HumanCheckPageTest {
    @Test
    fun `the human check page takes the theme showing`() {
        val url = "https://whsp.example.com/human-check?sitekey=site-key"
        assertEquals("$url&theme=dark", humanCheckPage(url, dark = true))
        assertEquals("$url&theme=light", humanCheckPage(url, dark = false))
    }
}
