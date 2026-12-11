package com.zennbu.voxellauncher

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val ANDROID_KEY_ALIAS = "voxel.account.aes.v1"
private const val ACCOUNT_PREFS = "voxel_secure_accounts"

private fun accountKey(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(ANDROID_KEY_ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(KeyGenParameterSpec.Builder(
        ANDROID_KEY_ALIAS,
        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true)
        .build())
    return generator.generateKey()
}

private fun safePreferenceKey(value: String): String {
    require(value.matches(Regex("[A-Za-z0-9._-]{1,100}"))) { "Invalid account key." }
    return "secret.$value"
}

actual suspend fun platformStoreAccountSecret(accountKey: String, secret: String) = withContext(Dispatchers.IO) {
    require(secret.isNotBlank()) { "Cannot store an empty credential." }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, accountKey())
    val encrypted = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
    val payload = cipher.iv + encrypted
    check(VoxelLauncherApplication.context.getSharedPreferences(ACCOUNT_PREFS, 0)
        .edit().putString(safePreferenceKey(accountKey), Base64.encodeToString(payload, Base64.NO_WRAP)).commit()) {
        "Could not save encrypted account credentials."
    }
}

actual suspend fun platformReadAccountSecret(accountKey: String): String? = withContext(Dispatchers.IO) {
    val encoded = VoxelLauncherApplication.context.getSharedPreferences(ACCOUNT_PREFS, 0)
        .getString(safePreferenceKey(accountKey), null) ?: return@withContext null
    val payload = Base64.decode(encoded, Base64.NO_WRAP)
    require(payload.size > 12) { "Stored account credential is corrupted." }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, accountKey(), GCMParameterSpec(128, payload.copyOfRange(0, 12)))
    cipher.doFinal(payload.copyOfRange(12, payload.size)).toString(Charsets.UTF_8)
}

actual suspend fun platformDeleteAccountSecret(accountKey: String) = withContext(Dispatchers.IO) {
    check(VoxelLauncherApplication.context.getSharedPreferences(ACCOUNT_PREFS, 0)
        .edit().remove(safePreferenceKey(accountKey)).commit()) { "Could not remove account credential." }
}
