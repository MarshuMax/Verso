package app.versoreader.shared.core

/** What a dictionary lookup shows, matching the core's lookup states. */
enum class LookupState { Found, NotFound, NoDictionaries, Disabled, Searching, Indexing, Error }

/** Why a lookup failed before or while reading dictionaries. */
sealed interface LookupError {
    data class QueryTooLong(val maxChars: Int) : LookupError
    data object ReadFailed : LookupError
}

/**
 * A lookup result. Progressive replies arrive with the same [requestId]
 * until [complete]; showing another match's definition answers with the same
 * [requestId] too.
 */
data class LookupResult(
    val requestId: Long,
    /** The query after trimming and joining whitespace. */
    val query: String,
    val state: LookupState,
    val complete: Boolean,
    /** The dictionary whose index is being built, if any. */
    val preparing: LookupPreparing?,
    /** The selected dictionary's definition, when one was found. */
    val dictionary: LookupDictionary?,
    /** Every dictionary that matched, in lookup order. */
    val matches: List<LookupMatch>,
    val error: LookupError?,
)

data class LookupPreparing(val dictionaryId: String, val dictionaryName: String)

/** The definition from the selected dictionary. */
data class LookupDictionary(
    val id: String,
    val name: String,
    /** Present when the definition is for base forms or compound parts. */
    val baseForms: LookupBaseForms?,
    val entries: List<LookupEntry>,
)

/** How the query was inflected to find the definition. */
data class LookupBaseForms(val query: String, val count: Int, val parts: Boolean)

data class LookupEntry(val headword: String, val blocks: List<LookupBlock>)

enum class LookupBlockKind { Text, Heading, Gap, Rule, NoticeNoText, NoticeOmitted }

/** A definition block; span offsets are UTF-16 code units into [text]. */
data class LookupBlock(
    val kind: LookupBlockKind,
    /** Indentation depth for nested senses. */
    val depth: Int,
    val text: String,
    val spans: List<LookupSpan>,
)

data class LookupSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean,
    val italic: Boolean,
    val muted: Boolean,
    val phonetic: Boolean,
    val link: Boolean,
)

/** A dictionary that matched the lookup. */
data class LookupMatch(
    val dictionaryId: String,
    val dictionaryName: String,
    val query: String,
    val headwords: List<String>,
)
