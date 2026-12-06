package dev.whsp.ui

import android.icu.text.PluralRules
import android.icu.util.ULocale
import android.os.LocaleList
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.whsp.ui.resources.Res
import dev.whsp.ui.resources.sign_in
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies every translated composeResources/values-<lang>/strings.xml against the base British English values/strings.xml
 * (key parity, format specifiers, CLDR plural quantities, typography/escaping) and checks Compose Multiplatform resource
 * resolution under Robolectric.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TranslationParityTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `base english strings and plurals follow the project conventions`() {
        val baseFile = File(resourcesDir, "values/strings.xml")
        assertTrue(baseFile.isFile, "Missing base strings file: ${baseFile.path}")
        val base = parseStringsXml(baseFile)

        assertTrue(base.strings.isNotEmpty(), "Expected non-empty base strings")
        assertTrue(base.plurals.isNotEmpty(), "Expected non-empty base plurals")

        val englishPluralKeys = PluralRules.forLocale(ULocale.forLocale(Locale.UK)).keywords
        base.plurals.forEach { (name, items) ->
            assertEquals(englishPluralKeys, items.keys, "Base plural $name quantities do not match en-GB CLDR rules")
        }

        base.strings.filterKeys { !it.startsWith(SAMPLE_PREFIX) }.forEach { (name, text) ->
            assertTypography(localeName = "values", key = name, text = text, allowStraightDoubleQuotes = '"' in text)
            assertFormatArgumentsValid(localeName = "values", key = name, text = text)
        }
        base.plurals.filterKeys { !it.startsWith(SAMPLE_PREFIX) }.forEach { (name, items) ->
            items.forEach { (quantity, text) ->
                assertTypography(localeName = "values", key = "$name[$quantity]", text = text, allowStraightDoubleQuotes = '"' in text)
                assertFormatArgumentsValid(localeName = "values", key = "$name[$quantity]", text = text)
            }
        }
    }

    @Test
    fun `every translation has the exact keys and excludes sample entries`() {
        val base = loadBaseResources()
        forEachTranslation { folder ->
            val translated = parseStringsXml(folder.stringsFile)
            val leakedSamples = (translated.strings.keys + translated.plurals.keys).filter { it.startsWith(SAMPLE_PREFIX) }
            assertEquals(emptyList(), leakedSamples, "${folder.name} must not translate sample_* debug catalogue entries")

            val missingStrings = base.strings.keys - translated.strings.keys
            val extraStrings = translated.strings.keys - base.strings.keys
            assertEquals(emptySet(), missingStrings, "${folder.name} is missing <string> entries")
            assertEquals(emptySet(), extraStrings, "${folder.name} has unknown <string> entries")

            val missingPlurals = base.plurals.keys - translated.plurals.keys
            val extraPlurals = translated.plurals.keys - base.plurals.keys
            assertEquals(emptySet(), missingPlurals, "${folder.name} is missing <plurals> entries")
            assertEquals(emptySet(), extraPlurals, "${folder.name} has unknown <plurals> entries")

            translated.strings.forEach { (name, text) ->
                if (base.strings.getValue(name).isNotBlank()) {
                    assertTrue(text.isNotBlank(), "${folder.name} has blank <string name=\"$name\">")
                }
            }
        }
    }

    @Test
    fun `every translation keeps the exact numbered format arguments`() {
        val base = loadBaseResources()
        forEachTranslation { folder ->
            val translated = parseStringsXml(folder.stringsFile)
            base.strings.forEach { (name, english) ->
                val text = translated.strings.getValue(name)
                assertFormatArgumentsValid(folder.name, name, text)
                assertEquals(
                    numberedFormatArguments(english),
                    numberedFormatArguments(text),
                    "${folder.name} <string name=\"$name\"> changed format arguments",
                )
            }
            base.plurals.forEach { (name, englishItems) ->
                val expectedArgs = numberedFormatArguments(englishItems.getValue("other"))
                translated.plurals.getValue(name).forEach { (quantity, text) ->
                    assertFormatArgumentsValid(folder.name, "$name[$quantity]", text)
                    assertEquals(
                        expectedArgs,
                        numberedFormatArguments(text),
                        "${folder.name} <plurals name=\"$name\"><item quantity=\"$quantity\"> changed format arguments",
                    )
                }
            }
        }
    }

    @Test
    fun `every translation defines all cldr plural quantities for its locale`() {
        val base = loadBaseResources()
        forEachTranslation { folder ->
            val translated = parseStringsXml(folder.stringsFile)
            val requiredQuantities = PluralRules.forLocale(ULocale.forLocale(folder.locale)).keywords
            base.plurals.keys.forEach { name ->
                val actualQuantities = translated.plurals.getValue(name).keys
                assertEquals(
                    requiredQuantities,
                    actualQuantities,
                    "${folder.name} <plurals name=\"$name\"> must define CLDR quantities for ${folder.locale.toLanguageTag()}",
                )
            }
        }
    }

    @Test
    fun `every translation keeps the english typography and escaping`() {
        val base = loadBaseResources()
        forEachTranslation { folder ->
            val translated = parseStringsXml(folder.stringsFile)
            base.strings.forEach { (name, english) ->
                assertTypography(
                    localeName = folder.name,
                    key = name,
                    text = translated.strings.getValue(name),
                    allowStraightDoubleQuotes = '"' in english,
                )
            }
            base.plurals.forEach { (name, englishItems) ->
                val allowQuotes = englishItems.values.any { '"' in it }
                translated.plurals.getValue(name).forEach { (quantity, text) ->
                    assertTypography(
                        localeName = folder.name,
                        key = "$name[$quantity]",
                        text = text,
                        allowStraightDoubleQuotes = allowQuotes,
                    )
                }
            }
        }
    }

    @Test
    fun `android and ios system language declarations match compose resources`() {
        val expected = setOf(BASE_LOCALE_TAG) + translationFolders().map { it.locale.toLanguageTag() }
        assertEquals(expected, parseAndroidLocalesConfig(androidLocalesConfigFile))
        assertEquals(expected, parseIosBundleLocalizations(iosInfoPlistFile))
        assertEquals(expected, parseIosBundleLocalizations(iosNotificationsInfoPlistFile))
    }

    @Test
    fun `ios native push strings and stringsdict cover every declared locale`() {
        val locales = parseIosBundleLocalizations(iosInfoPlistFile)
        locales.forEach { iosLocale ->
            val appStringsFile = File(iosAppDir, "$iosLocale.lproj/Localizable.strings")
            val appStrings = parseAppleStrings(appStringsFile)
            val placeholder = appStrings["push_placeholder"]
            assertTrue(!placeholder.isNullOrBlank(), "${appStringsFile.path} must define non-blank push_placeholder")

            val extStringsFile = File(iosNotificationsDir, "$iosLocale.lproj/Localizable.strings")
            val extStrings = parseAppleStrings(extStringsFile)
            val expired = extStrings["push_expired"]
            assertTrue(!expired.isNullOrBlank(), "${extStringsFile.path} must define non-blank push_expired")

            val stringsdictFile = File(iosNotificationsDir, "$iosLocale.lproj/Localizable.stringsdict")
            val pluralItems = parseIosPushMoreStringsdict(stringsdictFile)
            val requiredQuantities = PluralRules.forLocale(ULocale.forLanguageTag(iosLocale)).keywords
            assertEquals(
                requiredQuantities,
                pluralItems.keys,
                "${stringsdictFile.path} push_more must cover CLDR plural quantities for $iosLocale",
            )
            pluralItems.forEach { (quantity, template) ->
                assertTrue(template.isNotBlank(), "${stringsdictFile.path} push_more[$quantity] must not be blank")
                assertTrue("%d" in template || "%1\$d" in template, "${stringsdictFile.path} push_more[$quantity] must format %d")
            }
        }
    }

    @Test
    @Config(qualifiers = "en-rGB")
    fun `english resolves sign in from the default string resources`() = runTest {
        val expected = loadBaseResources().strings.getValue("sign_in")
        assertEquals(expected, resolvedComposeStringSignIn())
        assertEquals(expected, getString(Res.string.sign_in))
    }

    @Test
    fun `every present translation folder resolves through compose resources`() = runTest {
        val previousLocale = Locale.getDefault()
        val previousLocaleList = LocaleList.getDefault()
        try {
            val baseSignIn = loadBaseResources().strings.getValue("sign_in")
            val folders = translationFolders()
            folders.forEach { folder ->
                val expected = parseStringsXml(folder.stringsFile).strings.getValue("sign_in")
                assertResolvedSignIn(folder.qualifier, folder.locale, expected, "${folder.name} via exact qualifier")
            }

            // Regional and script fallback checks for whichever translations are present.
            val byName = folders.associateBy { it.name }
            byName["values-de"]?.let { de ->
                val expected = parseStringsXml(de.stringsFile).strings.getValue("sign_in")
                assertResolvedSignIn("de-rAT", Locale.forLanguageTag("de-AT"), expected, "de-AT falls back to values-de")
            }
            byName["values-pt"]?.let { pt ->
                val expected = parseStringsXml(pt.stringsFile).strings.getValue("sign_in")
                assertResolvedSignIn("pt-rBR", Locale.forLanguageTag("pt-BR"), expected, "pt-BR falls back to values-pt")
                assertResolvedSignIn("pt-rPT", Locale.forLanguageTag("pt-PT"), expected, "pt-PT falls back to values-pt")
            }
            byName["values-zh-rCN"]?.let { zhCn ->
                val expected = parseStringsXml(zhCn.stringsFile).strings.getValue("sign_in")
                assertResolvedSignIn("zh-rCN", Locale.SIMPLIFIED_CHINESE, expected, "zh-CN resolves to values-zh-rCN")
                assertResolvedSignIn("zh-rTW", Locale.TRADITIONAL_CHINESE, baseSignIn, "zh-TW falls back to English")
            }
            byName["values-b+zh+Hans"]?.let { zhHans ->
                val expected = parseStringsXml(zhHans.stringsFile).strings.getValue("sign_in")
                assertResolvedSignIn("b+zh+Hans+CN", Locale.forLanguageTag("zh-Hans-CN"), expected, "zh-Hans-CN resolves to values-b+zh+Hans")
                assertResolvedSignIn("b+zh+Hans+SG", Locale.forLanguageTag("zh-Hans-SG"), expected, "zh-Hans-SG resolves to values-b+zh+Hans")
                assertResolvedSignIn("b+zh+Hant+TW", Locale.forLanguageTag("zh-Hant-TW"), baseSignIn, "zh-Hant-TW falls back to English")
            }
        } finally {
            LocaleList.setDefault(previousLocaleList)
            Locale.setDefault(previousLocale)
        }
    }

    private suspend fun assertResolvedSignIn(qualifier: String, locale: Locale, expected: String, label: String) {
        RuntimeEnvironment.setQualifiers(qualifier)
        Locale.setDefault(locale)
        LocaleList.setDefault(LocaleList(locale))
        assertEquals(expected, resolvedComposeStringSignIn(), "stringResource failed for $label")
        assertEquals(expected, getString(Res.string.sign_in), "getString failed for $label")
    }

    private fun resolvedComposeStringSignIn(): String {
        var resolved: String? = null
        compose.setContent {
            resolved = stringResource(Res.string.sign_in)
        }
        compose.waitForIdle()
        return requireNotNull(resolved)
    }

    private companion object {
        const val SAMPLE_PREFIX = "sample_"
        const val BASE_LOCALE_TAG = "en-GB"
        val resourcesDir = File("src/commonMain/composeResources")
        val androidLocalesConfigFile = File("../androidApp/src/main/res/xml/locales_config.xml")
        val iosAppDir = File("../iosApp/Whsp")
        val iosNotificationsDir = File("../iosApp/WhspNotifications")
        val iosInfoPlistFile = File(iosAppDir, "Info.plist")
        val iosNotificationsInfoPlistFile = File(iosNotificationsDir, "Info.plist")
        val appleStringEntryRegex = Regex(""""((?:\\.|[^"\\])+)"\s*=\s*"((?:\\.|[^"\\])+)"\s*;""")
        val cldrPluralQuantities = setOf("zero", "one", "two", "few", "many", "other")

        val numberedFormatRegex = Regex("""%\d+\$[ds]""")
        val unnumberedOrInvalidFormatRegex = Regex("""(?<!%)%(?!\d+\$[ds])(?:\d+\$)?[a-zA-Z]""")
        val langRegionRegex = Regex("""^([a-z]{2,3})-r([A-Z]{2}|[0-9]{3})$""")
        val langOnlyRegex = Regex("""^[a-z]{2,3}$""")

        data class ParsedResources(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

        data class TranslationFolder(val dir: File, val name: String, val qualifier: String, val locale: Locale, val stringsFile: File)

        fun loadBaseResources(): ParsedResources {
            val base = parseStringsXml(File(resourcesDir, "values/strings.xml"))
            return ParsedResources(
                strings = base.strings.filterKeys { !it.startsWith(SAMPLE_PREFIX) },
                plurals = base.plurals.filterKeys { !it.startsWith(SAMPLE_PREFIX) },
            )
        }

        fun translationFolders(): List<TranslationFolder> {
            assertTrue(resourcesDir.isDirectory, "Missing composeResources folder: ${resourcesDir.path}")
            return resourcesDir.listFiles()
                .orEmpty()
                .filter { it.isDirectory && it.name.startsWith("values-") }
                .sortedBy { it.name }
                .map { dir ->
                    val stringsFile = File(dir, "strings.xml")
                    assertTrue(stringsFile.isFile, "${dir.name} is missing strings.xml")
                    val qualifier = dir.name.removePrefix("values-")
                    TranslationFolder(
                        dir = dir,
                        name = dir.name,
                        qualifier = qualifier,
                        locale = parseQualifierLocale(dir.name, qualifier),
                        stringsFile = stringsFile,
                    )
                }
        }

        fun forEachTranslation(block: (TranslationFolder) -> Unit) {
            translationFolders().forEach(block)
        }

        fun parseQualifierLocale(folderName: String, qualifier: String): Locale {
            val bcpPrefix = "b+"
            val tag =
                when {
                    qualifier.startsWith(bcpPrefix) -> qualifier.removePrefix(bcpPrefix).replace('+', '-')
                    langRegionRegex.matches(qualifier) -> {
                        val match = requireNotNull(langRegionRegex.matchEntire(qualifier))
                        "${match.groupValues[1]}-${match.groupValues[2]}"
                    }
                    langOnlyRegex.matches(qualifier) -> qualifier
                    else -> error("Unsupported Compose Multiplatform locale qualifier in $folderName")
                }
            val locale = Locale.forLanguageTag(tag)
            assertTrue(locale.language.isNotEmpty(), "Could not resolve Locale from $folderName (tag '$tag')")
            return locale
        }

        fun parseStringsXml(file: File): ParsedResources {
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            document.documentElement.normalize()
            val strings = linkedMapOf<String, String>()
            val plurals = linkedMapOf<String, Map<String, String>>()
            val children = document.documentElement.childNodes
            for (index in 0 until children.length) {
                val node = children.item(index)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val element = node as Element
                when (element.tagName) {
                    "string" -> {
                        val name = element.getAttribute("name")
                        assertTrue(name.isNotEmpty(), "${file.path} has <string> without a name")
                        assertFalse(name in strings, "${file.path} has duplicate <string name=\"$name\">")
                        strings[name] = element.textContent
                    }
                    "plurals" -> {
                        val name = element.getAttribute("name")
                        assertTrue(name.isNotEmpty(), "${file.path} has <plurals> without a name")
                        assertFalse(name in plurals, "${file.path} has duplicate <plurals name=\"$name\">")
                        val items = linkedMapOf<String, String>()
                        val itemNodes = element.childNodes
                        for (itemIndex in 0 until itemNodes.length) {
                            val itemNode = itemNodes.item(itemIndex)
                            if (itemNode.nodeType != Node.ELEMENT_NODE) continue
                            val itemElement = itemNode as Element
                            assertEquals("item", itemElement.tagName, "${file.path} <plurals name=\"$name\"> has unexpected <${itemElement.tagName}>")
                            val quantity = itemElement.getAttribute("quantity")
                            assertTrue(quantity.isNotEmpty(), "${file.path} <plurals name=\"$name\"> has <item> without quantity")
                            assertFalse(quantity in items, "${file.path} <plurals name=\"$name\"> has duplicate quantity '$quantity'")
                            items[quantity] = itemElement.textContent
                        }
                        plurals[name] = items
                    }
                }
            }
            return ParsedResources(strings, plurals)
        }

        fun parseAndroidLocalesConfig(file: File): Set<String> {
            assertTrue(file.isFile, "Missing Android locale config: ${file.path}")
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            document.documentElement.normalize()
            assertEquals("locale-config", document.documentElement.tagName, "${file.path} root must be <locale-config>")
            val locales = mutableListOf<String>()
            val children = document.documentElement.childNodes
            for (index in 0 until children.length) {
                val node = children.item(index)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val element = node as Element
                assertEquals("locale", element.tagName, "${file.path} has unexpected <${element.tagName}>")
                val name = element.getAttribute("android:name").trim()
                assertTrue(name.isNotEmpty(), "${file.path} has <locale> without android:name")
                locales += name
            }
            assertEquals(locales.size, locales.toSet().size, "${file.path} has duplicate <locale> entries: $locales")
            return locales.toSet()
        }

        fun parsePlistTopDict(file: File): List<Element> {
            assertTrue(file.isFile, "Missing plist file: ${file.path}")
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
            }
            val document = factory.newDocumentBuilder().parse(file)
            document.documentElement.normalize()
            val dict =
                childElements(document.documentElement)
                    .firstOrNull { it.tagName == "dict" }
                    ?: error("${file.path} is missing top-level <dict>")
            return childElements(dict)
        }

        fun childElements(parent: Element): List<Element> = (0 until parent.childNodes.length)
            .asSequence()
            .map { parent.childNodes.item(it) }
            .filter { it.nodeType == Node.ELEMENT_NODE }
            .map { it as Element }
            .toList()

        fun plistDictEntries(elements: List<Element>, filePath: String): Map<String, Element> {
            assertEquals(0, elements.size % 2, "$filePath <dict> must have key/value pairs")
            val entries = linkedMapOf<String, Element>()
            var index = 0
            while (index < elements.size) {
                val keyElement = elements[index]
                assertEquals("key", keyElement.tagName, "$filePath expected <key>, got <${keyElement.tagName}>")
                entries[keyElement.textContent.trim()] = elements[index + 1]
                index += 2
            }
            return entries
        }

        fun parseIosBundleLocalizations(file: File): Set<String> {
            val entries = plistDictEntries(parsePlistTopDict(file), file.path)
            val array = entries["CFBundleLocalizations"] ?: error("${file.path} is missing CFBundleLocalizations")
            assertEquals("array", array.tagName, "${file.path} CFBundleLocalizations must be an <array>")
            val locales =
                childElements(array).map { element ->
                    assertEquals("string", element.tagName, "${file.path} CFBundleLocalizations has unexpected <${element.tagName}>")
                    val value = element.textContent.trim()
                    assertTrue(value.isNotEmpty(), "${file.path} CFBundleLocalizations has empty <string>")
                    value
                }
            assertEquals(locales.size, locales.toSet().size, "${file.path} CFBundleLocalizations has duplicate entries: $locales")
            return locales.toSet()
        }

        fun parseAppleStrings(file: File): Map<String, String> {
            assertTrue(file.isFile, "Missing Apple strings file: ${file.path}")
            val content = file.readText()
            val result = linkedMapOf<String, String>()
            appleStringEntryRegex.findAll(content).forEach { match ->
                val key = match.groupValues[1]
                val value = match.groupValues[2]
                assertFalse(key in result, "${file.path} has duplicate key '$key'")
                result[key] = value
            }
            return result
        }

        fun parseIosPushMoreStringsdict(file: File): Map<String, String> {
            val topEntries = plistDictEntries(parsePlistTopDict(file), file.path)
            val pushMore = topEntries["push_more"] ?: error("${file.path} is missing push_more")
            assertEquals("dict", pushMore.tagName, "${file.path} push_more must be a <dict>")
            val pushMoreEntries = plistDictEntries(childElements(pushMore), file.path)
            val formatKey = pushMoreEntries["NSStringLocalizedFormatKey"] ?: error("${file.path} push_more missing NSStringLocalizedFormatKey")
            assertEquals("%#@messages@", formatKey.textContent.trim(), "${file.path} push_more NSStringLocalizedFormatKey must be %#@messages@")
            val messages = pushMoreEntries["messages"] ?: error("${file.path} push_more missing messages")
            assertEquals("dict", messages.tagName, "${file.path} push_more.messages must be a <dict>")
            val messageEntries = plistDictEntries(childElements(messages), file.path)
            assertEquals(
                "NSStringPluralRuleType",
                messageEntries["NSStringFormatSpecTypeKey"]?.textContent?.trim(),
                "${file.path} push_more.messages must have NSStringPluralRuleType",
            )
            assertEquals(
                "d",
                messageEntries["NSStringFormatValueTypeKey"]?.textContent?.trim(),
                "${file.path} push_more.messages must format integer 'd'",
            )
            return messageEntries
                .filterKeys { it in cldrPluralQuantities }
                .mapValues { (_, element) ->
                    assertEquals("string", element.tagName, "${file.path} plural value must be <string>")
                    element.textContent
                }
        }

        fun numberedFormatArguments(text: String): Set<String> = numberedFormatRegex.findAll(text).map { it.value }.toSet()

        fun assertFormatArgumentsValid(localeName: String, key: String, text: String) {
            val invalid = unnumberedOrInvalidFormatRegex.findAll(text).map { it.value }.toList()
            assertEquals(
                emptyList(),
                invalid,
                "$localeName [$key] must use numbered format specifiers (%1\$s, %1\$d), found: $invalid",
            )
        }

        fun assertTypography(localeName: String, key: String, text: String, allowStraightDoubleQuotes: Boolean) {
            assertFalse("..." in text, "$localeName [$key] must use typographic ellipsis '…' instead of '...'")
            assertFalse("\\'" in text, "$localeName [$key] must use curly apostrophe '’' instead of \"\\'\"")
            assertFalse("\\\"" in text, "$localeName [$key] must not use escaped straight quote \"\\\"\"")
            assertFalse("'" in text, "$localeName [$key] must use curly apostrophe '’' instead of straight \"'\"")
            if (!allowStraightDoubleQuotes) {
                assertFalse("\"" in text, "$localeName [$key] must use typographic quotes instead of straight '\"'")
            }
        }
    }
}
