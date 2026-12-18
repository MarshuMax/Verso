package app.versoreader.shared.core

/** Copies and shares plain text through the platform. */
interface Sharing {
    fun copyText(text: String)
    fun shareText(text: String)
}
