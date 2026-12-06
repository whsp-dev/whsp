// Every licence About lists has its text in the app, offline (docs/MOBILE.md, About). Applied by mobile/androidApp and mobile/shared
// to the AboutLibraries tasks that write each app's list: Android's res/raw/aboutlibraries.json (prepareLibraryDefinitions<Variant>)
// and iOS's files/aboutlibraries.json (exportLibraryDefinitionsIosArm64). Once the list is written, every licence of every library
// in it must be covered by files/licences/index.json in mobile/shared's Compose resources, the way the app reads it
// (dev.whsp.data.parseLicences): by a text every library under it shares ("texts", Apache-2.0's), by the library's own notice
// ("notices", by its Maven id), or by a link ("linked", Google's own SDK licence). MIT, BSD and ISC texts carry each library's
// copyright, so a library under one needs its own notice, never a shared text. Anything else fails the build: add the library's
// LICENSE file (from its repository or its jar) to files/licences, and the library to index.json.
//
// whsp's own licence is the repository's LICENSE. The app carries a checked-in copy, the file index.json's "own" names, rather
// than one the build copies in: the unit tests and Android's resources read files/licences as it is in the source tree. So the
// same tasks fail when the copy differs from LICENSE by a byte; copy LICENSE over it again.

val licenceTexts: File = rootDir.resolve("mobile/shared/src/commonMain/composeResources/files/licences")
val ownLicence: File = rootDir.resolve("LICENSE")
val listTasks = setOf("prepareLibraryDefinitionsDebug", "prepareLibraryDefinitionsRelease", "exportLibraryDefinitionsIosArm64")
val ownCopyright = setOf("MIT", "BSD-2-Clause", "BSD-3-Clause", "ISC", "0BSD")

tasks.matching { it.name in listTasks }.configureEach {
    val dir = licenceTexts
    val perLibrary = ownCopyright
    val licence = ownLicence
    inputs.dir(dir).withPropertyName("licenceTexts").withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(licence).withPropertyName("ownLicence").withPathSensitivity(PathSensitivity.NONE)
    doLast {
        val slurper = groovy.json.JsonSlurper()

        @Suppress("UNCHECKED_CAST")
        val index = slurper.parse(dir.resolve("index.json")) as Map<String, Any?>

        @Suppress("UNCHECKED_CAST")
        fun <T> field(name: String, empty: T): T = (index[name] ?: empty) as T
        val texts = field<Map<String, String>>("texts", emptyMap())
        val linked = field<List<String>>("linked", emptyList()).toSet()
        val notices = field<Map<String, String>>("notices", emptyMap())
        val bundled = field<List<Map<String, Any?>>>("bundled", emptyList())
        val own = field<Map<String, Any?>>("own", emptyMap())["notice"] as String?
        val files = texts.values + notices.values + bundled.map { it["notice"] as String } + listOfNotNull(own)
        val problems = mutableListOf<String>()
        files.distinct().filterNot { dir.resolve(it).isFile }.forEach { problems += "index.json names $it, which isn't in files/licences" }
        when {
            own == null -> problems += "index.json has no own licence (\"own\", with the copy of LICENSE as its notice)"
            dir.resolve(own).isFile && !dir.resolve(own).readBytes().contentEquals(licence.readBytes()) ->
                problems += "files/licences/$own differs from LICENSE: copy LICENSE over it"
        }
        texts.keys.filter { it in perLibrary }.forEach { problems += "$it carries each library's copyright: give each library a notice, not a shared text" }

        val lists = outputs.files.files.flatMap { output ->
            if (output.isDirectory) output.walk().filter { it.name == "aboutlibraries.json" }.toList() else listOf(output).filter { it.name.endsWith(".json") }
        }
        check(lists.isNotEmpty()) { "$name wrote no aboutlibraries.json to check (mobile/licences.gradle.kts)" }
        lists.forEach { list ->
            @Suppress("UNCHECKED_CAST")
            val libraries = (slurper.parse(list) as Map<String, Any?>)["libraries"] as List<Map<String, Any?>>
            libraries.forEach { library ->
                val id = library["uniqueId"] as String

                @Suppress("UNCHECKED_CAST")
                val licences = library["licenses"] as List<String>? ?: emptyList()
                if (licences.isEmpty()) problems += "$id lists no licence"
                licences.filterNot { it in texts || it in linked || id in notices }.forEach { problems += "$id ($it) has no text" }
            }
        }
        check(problems.isEmpty()) {
            "Licence texts missing from the app or out of date (mobile/licences.gradle.kts says how to add them):\n" + problems.joinToString("\n") { "  $it" }
        }
    }
}
