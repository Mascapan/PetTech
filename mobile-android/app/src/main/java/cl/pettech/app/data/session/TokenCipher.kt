package cl.pettech.app.data.session

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifra la sesión local con AES-256/GCM usando una clave del Android Keystore
 * (la clave no sale del almacén seguro del dispositivo). OWASP MASVS-STORAGE.
 *
 * Se implementa directamente sobre la API de la plataforma porque
 * androidx.security:security-crypto (EncryptedSharedPreferences) fue deprecada (ver DEC-012).
 */
class TokenCipher(private val keyAlias: String = "pettech_session_key") {

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    fun encrypt(plainText: String): String =
        Base64.encodeToString(encryptBytes(plainText.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)

    /** Devuelve null si el dato está dañado o la clave cambió (p. ej., datos restaurados). */
    fun decrypt(encoded: String): String? = runCatching {
        decryptBytes(Base64.decode(encoded, Base64.NO_WRAP))?.let { String(it, Charsets.UTF_8) }
    }.getOrNull()

    /** Cifra bytes: el resultado es IV (12 bytes) + texto cifrado con etiqueta GCM. */
    fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    /** Devuelve null si el dato está dañado, fue alterado o la clave cambió. */
    fun decryptBytes(data: ByteArray): ByteArray? = runCatching {
        val iv = data.copyOfRange(0, IV_LENGTH)
        val payload = data.copyOfRange(IV_LENGTH, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
        cipher.doFinal(payload)
    }.getOrNull()

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_LENGTH_BITS = 128
    }
}
