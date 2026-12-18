package app.versoreader.shared.test

import app.versoreader.shared.core.Sharing

class FakeSharing : Sharing {
    val copied = mutableListOf<String>()
    val shared = mutableListOf<String>()

    override fun copyText(text: String) {
        copied += text
    }

    override fun shareText(text: String) {
        shared += text
    }
}
