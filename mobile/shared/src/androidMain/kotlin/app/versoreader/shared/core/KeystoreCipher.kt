package app.versoreader.shared.core

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import uniffi.verso_mobile.SecretCipher

/**
 * Seals the secrets file with an AES-GCM key that never leaves the Android Keystore. The Keystore
 * is slow, and Rust calls this only from its worker threads. The key isn't in any backup, so a
 * file from another phone or an earlier install can't be opened.
 */
class KeystoreCipher(private val alias: String = "verso-secrets") : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray? = attempt("encrypting") {
        try {
            seal(key() ?: newKey(), plain)
        } catch (e: InvalidKeyException) {
            replaceKey(e, plain)
        } catch (e: UnrecoverableKeyException) {
            replaceKey(e, plain)
        }
    }

    override fun decrypt(sealed: ByteArray): ByteArray? = attempt("decrypting") {
        val key = key()
        if (key == null || sealed.size <= IV_BYTES) {
            VersoLog.w("KeystoreCipher", if (key == null) "the key is gone" else "the file is too short")
            null
        } else {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
        }
    }

    /** What the old key sealed can't be read with it any more either, so nothing is lost. */
    private fun replaceKey(why: Exception, plain: ByteArray): ByteArray {
        VersoLog.w("KeystoreCipher", "replacing an unusable key: ${why.javaClass.simpleName}")
        return seal(newKey(), plain)
    }

    /** The Keystore picks a fresh IV each time; it goes in front of the sealed bytes. */
    private fun seal(key: SecretKey, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        check(iv.size == IV_BYTES) { "unexpected IV size" }
        return iv + cipher.doFinal(plain)
    }

    private fun key(): SecretKey? =
        KeyStore.getInstance(KEYSTORE).apply { load(null) }.getKey(alias, null) as SecretKey?

    private fun newKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    /** Vendor Keystores throw all sorts, and an exception must not cross into Rust. */
    private fun attempt(what: String, block: () -> ByteArray?): ByteArray? = try {
        block()
    } catch (e: Exception) {
        VersoLog.w("KeystoreCipher", "$what failed: ${e.javaClass.simpleName}")
        null
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_BITS = 256
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
