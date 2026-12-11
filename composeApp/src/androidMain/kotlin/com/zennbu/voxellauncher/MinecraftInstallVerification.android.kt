package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

actual suspend fun platformVerifyFile(
    path: String,
    expectedSha1: String?,
    expectedSize: Long?
): Boolean = withContext(Dispatchers.IO) {
    val root = launcherFilesRoot().canonicalFile
    val file = File(root, path.removePrefix("/")).canonicalFile
    if (!file.path.startsWith(root.path + File.separator) || !file.isFile) return@withContext false
    if (expectedSize != null && file.length() != expectedSize) return@withContext false
    if (!expectedSha1.isNullOrBlank()) {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expectedSha1, ignoreCase = true)) return@withContext false
    }
    true
}
