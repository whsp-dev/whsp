package dev.whsp.data

import dev.whsp.core.NotificationPayload

// Searching messages happens here, on the phone, over what's been opened: the text and the tags are inside the encryption, so the
// server can't (docs/MOBILE.md, decision 10). As the web's search.ts: a query is words, every one of which a message must have,
// anywhere in its title, body or tags, case and accents aside; a word starting with `#` must be one of its tags.

/** The words of [query]; none for a blank one. */
fun searchTerms(query: String): List<String> = fold(query).split(Regex(WHITESPACE)).filter { it.isNotEmpty() && it != TAG }

/** Whether [payload] has every one of [terms]. */
fun matchesSearch(payload: NotificationPayload, terms: List<String>): Boolean {
    if (terms.isEmpty()) return true
    val tags = payload.tags.map(::fold)
    val text = (listOf(payload.title.orEmpty(), payload.body) + tags).joinToString("\n") { fold(it) }
    return terms.all { term -> if (term.startsWith(TAG)) term.drop(1) in tags else term in text }
}

/** Lower case without accents: `Café` finds `cafe`, and Turkish dotted or dotless `i` matches `i`. */
internal fun fold(text: String): String = decompose(text)
    .filter { it.category != CharCategory.NON_SPACING_MARK }
    .lowercase()
    .replace(DOTLESS_I, LATIN_I)

/** [text] in Unicode's canonical decomposition (NFD), so an accent is a mark of its own. */
internal expect fun decompose(text: String): String

private const val DOTLESS_I = '\u0131'
private const val LATIN_I = 'i'
private const val TAG = "#"
private const val WHITESPACE = "\\s+"
