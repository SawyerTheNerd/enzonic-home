package com.enzonic.home.account

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val STORE = "AndroidKeyStore"
private const val ALIAS = "enzonic_home_account"
private const val MODE = "AES/GCM/NoPadding"
private const val IV_BYTES = 12

/** AES/GCM with a key that never leaves this phone. Opening throws when that key is lost; sealing makes a new one. */
fun keystoreSealer() = Sealer(
    seal = { text ->
        try {
            encrypt(text)
        } catch (e: Exception) {
            // A key the phone can no longer use would refuse every sign-in from now on. Only done when sealing: what
            // the old key sealed is about to be replaced.
            forgetKey()
            encrypt(text)
        }
    },
    open = { sealed ->
        val bytes = Base64.getDecoder().decode(sealed)
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES)) }
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    },
)

private fun encrypt(text: String): String {
    val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key()) }
    return Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()))
}

@Synchronized
private fun forgetKey() {
    KeyStore.getInstance(STORE).apply { load(null) }.deleteEntry(ALIAS)
}

@Synchronized
private fun key(): SecretKey {
    val store = KeyStore.getInstance(STORE).apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
    generator.init(
        KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build(),
    )
    return generator.generateKey()
}
