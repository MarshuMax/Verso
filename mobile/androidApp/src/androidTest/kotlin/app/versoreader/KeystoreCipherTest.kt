package app.versoreader

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.versoreader.shared.core.AndroidVersoCore
import app.versoreader.shared.core.DeepLKeyResult
import app.versoreader.shared.core.DeepLTier
import app.versoreader.shared.core.KeystoreCipher
import app.versoreader.shared.core.SavedDeepLKey
import java.io.File
import java.security.KeyStore
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The real Keystore seals the secrets, and losing its key only signs the app out. */
@RunWith(AndroidJUnit4::class)
class KeystoreCipherTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val root = File(context.cacheDir, "keystore-test-${System.nanoTime()}")

    // Never the app's own key.
    private val alias = "verso-secrets-test"
    private val cipher = KeystoreCipher(alias)

    @After
    fun cleanUp() {
        loseKey()
        root.deleteRecursively()
    }

    private fun loseKey() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)

    @Test
    fun sealedBytesOpenOnlyWithTheirKey() {
        val plain = "secret-key".toByteArray()
        val first = checkNotNull(cipher.encrypt(plain))
        val second = checkNotNull(cipher.encrypt(plain))
        assertArrayEquals(plain, cipher.decrypt(first))
        assertArrayEquals(plain, cipher.decrypt(second))
        assertFalse("every write is sealed anew", first.contentEquals(second))
        assertFalse(String(first, Charsets.ISO_8859_1).contains("secret-key"))

        val changed = first.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertNull(cipher.decrypt(changed))
        assertNull(cipher.decrypt(ByteArray(3)))

        loseKey()
        assertNull("the key is gone", cipher.decrypt(first))
        assertNotNull("a new key takes over", cipher.encrypt(plain))
        assertNull("the new key can't open old bytes", cipher.decrypt(first))
    }

    @Test
    fun aDeepLKeySurvivesARestartAndALostKeyReadsAsNone() {
        withCore { core ->
            assertEquals(DeepLKeyResult.Invalid, core.setDeepLKey("two words"))
            assertEquals(DeepLKeyResult.Saved, core.setDeepLKey("test-key:fx"))
            assertEquals(SavedDeepLKey(DeepLTier.Free), core.deepLKey.value)
        }
        withCore { core -> assertEquals(SavedDeepLKey(DeepLTier.Free), core.savedKey()) }
        loseKey()
        withCore { core ->
            assertEquals(SavedDeepLKey(null), core.savedKey())
            assertEquals(DeepLKeyResult.Saved, core.setDeepLKey("test-key"))
            assertEquals(SavedDeepLKey(DeepLTier.Pro), core.deepLKey.value)
        }
    }

    private suspend fun AndroidVersoCore.savedKey() = deepLKey.filterNotNull().first()

    private fun withCore(block: suspend (AndroidVersoCore) -> Unit) {
        val core = AndroidVersoCore(
            filesDir = File(root, "files").absolutePath,
            cacheDir = File(root, "cache").absolutePath,
            assets = context.assets,
            engineMarker = "keystore-test",
            secretsDir = File(root, "no_backup").absolutePath,
            secretCipher = cipher,
        )
        try {
            runBlocking { withTimeout(15_000) { block(core) } }
        } finally {
            core.close()
        }
    }
}
