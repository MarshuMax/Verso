package app.versoreader.shared.core

/** Which DeepL plan a key is for. [Unknown] when the saved keys couldn't be read for now: there may be one. */
enum class DeepLTier { Free, Pro, Unknown }

/** The saved DeepL key as the UI may know it: only its plan, null without a key. */
data class SavedDeepLKey(val tier: DeepLTier?)

/** What became of a typed DeepL key. Anything but [Saved] leaves the old key in place. */
enum class DeepLKeyResult { Saved, Empty, TooLong, Invalid, Failed }
