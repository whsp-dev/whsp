package dev.whsp.data

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LicencesTest {
    @Test
    fun `a library takes its licence's shared text and its own notice from the index`() {
        val libraries = parseLicences(LIST, INDEX).associateBy { it.id }
        val unstyled = libraries.getValue("com.composables:compose-unstyled")
        assertEquals(listOf(Licence("MIT", "https://opensource.org/license/mit")), unstyled.licences)
        assertEquals("compose-unstyled-LICENSE.txt", unstyled.notice)
        val stdlib = libraries.getValue("org.jetbrains.kotlin:kotlin-stdlib")
        assertEquals(listOf(Licence("Apache License 2.0", null, "Apache-2.0.txt")), stdlib.licences)
        assertEquals("kotlin-NOTICE.txt", stdlib.notice)
    }

    @Test
    fun `a licence the index only links has no text`() {
        val library = parseLicences(LIST, INDEX).single { it.id == "com.google.android.gms:play-services-base" }
        assertEquals(listOf(Licence("Android Software Development Kit License", "https://developer.android.com/studio/terms.html")), library.licences)
        assertEquals(null, library.notice)
    }

    @Test
    fun `what the app carries is listed beside the libraries by name`() {
        val libraries = parseLicences(LIST, INDEX)
        assertEquals(listOf("Compose Unstyled", "Inter", "org.jetbrains.kotlin:kotlin-stdlib", "play-services-base"), libraries.map { it.name })
        assertEquals(ThirdPartyLibrary("inter", "Inter", "", listOf(Licence("SIL Open Font License 1.1")), "inter-OFL.txt"), libraries[1])
    }

    @Test
    fun `whsp's own licence is the index's own entry and stays out of the third-party list`() = runTest {
        val licences = Licences({ LIST }) { name -> mapOf("index.json" to INDEX).getValue(name) }
        val own = ThirdPartyLibrary(OWN_LICENCE, "whsp", "", listOf(Licence("PolyForm Strict License 1.0.0")), "whsp-LICENSE.txt")
        assertEquals(own, licences.own())
        assertEquals(own, licences.library(OWN_LICENCE))
        assertEquals("Inter", licences.library("inter").name)
        assertTrue(licences.libraries().none { it.id == OWN_LICENCE })
    }

    @Test
    fun `a paragraph's lines are joined and blank lines still part paragraphs`() {
        val text = "Permission is hereby granted,  free of charge,\n  to any person\n\n\nThe above copyright notice\nshall be included.\n"
        assertEquals("Permission is hereby granted, free of charge, to any person\n\nThe above copyright notice shall be included.", reflowLicence(text))
    }

    @Test
    fun `headings list items banners and copyright lines keep lines of their own`() {
        val text =
            """
            PREAMBLE
            The goals of the licence
            are these.
            Kotlin Compiler
            Copyright 2010 JetBrains
            met:
                * Redistributions of source code must retain
            the above notice.
               (a) You must give
                   a copy; and
            1) Neither the Font Software
            ==  NOTICE file  ==
            ==  for Kotlin  ==
            """.trimIndent()
        val expected =
            """
            PREAMBLE
            The goals of the licence are these. Kotlin Compiler
            Copyright 2010 JetBrains met:
            * Redistributions of source code must retain the above notice.
            (a) You must give a copy; and
            1) Neither the Font Software
            == NOTICE file ==
            == for Kotlin ==
            """.trimIndent()
        assertEquals(expected, reflowLicence(text))
    }

    @Test
    fun `every text the app ships reads and keeps its words`() = runTest {
        val folder = File("src/commonMain/composeResources/files/licences")
        val licences = Licences({ LIST }) { name -> folder.resolve(name).readText() }
        val names = folder.list().orEmpty().filter { it.endsWith(".txt") }
        assertTrue(names.isNotEmpty())
        names.forEach { name ->
            val words = folder.resolve(name).readText().split(Regex("\\s+")).filter { it.isNotEmpty() }
            assertEquals(words, licences.text(name).split(Regex("\\s+")), name)
        }
        val apache = licences.text("Apache-2.0.txt")
        assertTrue("\n1. Definitions.\n" in apache)
        assertTrue("\n(a) You must give any other recipients of the Work or Derivative Works a copy of this License; and\n" in apache)
    }

    private companion object {
        // AboutLibraries' format, as the build writes it, cut down.
        val LIST =
            """
            {
              "libraries": [
                {"uniqueId": "org.jetbrains.kotlin:kotlin-stdlib", "artifactVersion": "2.3.0", "licenses": ["Apache-2.0"]},
                {"uniqueId": "com.composables:compose-unstyled", "name": "Compose Unstyled", "artifactVersion": "1.49.1", "licenses": ["MIT"]},
                {"uniqueId": "com.google.android.gms:play-services-base", "name": "play-services-base", "licenses": ["ASDKL"]}
              ],
              "licenses": {
                "Apache-2.0": {"name": "Apache License 2.0"},
                "MIT": {"name": "MIT", "url": "https://opensource.org/license/mit"},
                "ASDKL": {"name": "Android Software Development Kit License", "url": "https://developer.android.com/studio/terms.html"}
              }
            }
            """.trimIndent()

        val INDEX =
            """
            {
              "own": {"name": "whsp", "licences": ["PolyForm Strict License 1.0.0"], "notice": "whsp-LICENSE.txt"},
              "texts": {"Apache-2.0": "Apache-2.0.txt"},
              "linked": ["ASDKL"],
              "notices": {
                "com.composables:compose-unstyled": "compose-unstyled-LICENSE.txt",
                "org.jetbrains.kotlin:kotlin-stdlib": "kotlin-NOTICE.txt"
              },
              "bundled": [{"id": "inter", "name": "Inter", "licences": ["SIL Open Font License 1.1"], "notice": "inter-OFL.txt"}]
            }
            """.trimIndent()
    }
}
