package app.versoreader.shared.core

/** Copies and shares plain text and files through the platform. */
interface Sharing {
    fun copyText(text: String)
    fun shareText(text: String)

    /** Shares the file at [path] as a readable attachment with the receiver only. */
    fun shareFile(path: String)
}
