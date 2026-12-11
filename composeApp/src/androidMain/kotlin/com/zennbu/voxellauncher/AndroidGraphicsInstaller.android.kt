package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AndroidGraphicsInstallResult(
    val directory: String,
    val installedLibraries: List<String>,
    val totalBytes: Long
)

/**
 * Installs individual ABI-specific .so files after exact size and SHA-256 checks.
 * This does not build drivers or guarantee that a loaded renderer can render.
 */
suspend fun installAndroidGraphicsPackage(
    manifest: AndroidGraphicsPackageManifest,
    deviceAbi: String,
    apiLevel: Int,
    onProgress: (Long, Long) -> Unit = { _, _ -> }
): AndroidGraphicsInstallResult = withContext(Dispatchers.IO) {
    val validation = validateGraphicsPackageManifest(manifest, deviceAbi, apiLevel)
    require(validation.accepted) { validation.reasons.joinToString(" ") }
    require(manifest.libraries.all { it.fileName.matches(Regex("lib[A-Za-z0-9_.+-]+\\.so")) }) {
        "Graphics package contains an invalid library filename."
    }

    val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
    val graphicsRoot = File(appRoot, "graphics").canonicalFile
    check(graphicsRoot.path.startsWith(appRoot.path + File.separator))
    graphicsRoot.mkdirs()
    val safeVersion = manifest.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
    val packageName = manifest.kind.name.lowercase() + "-$safeVersion"
    val staging = File(graphicsRoot, ".$packageName.staging")
    val target = File(graphicsRoot, packageName)
    val backup = File(graphicsRoot, ".$packageName.backup")
    staging.deleteRecursively()
    staging.mkdirs()

    val total = manifest.libraries.sumOf { it.sizeBytes }
    var completed = 0L
    try {
        manifest.libraries.forEach { library ->
            currentCoroutineContext().ensureActive()
            val destination = File(staging, library.fileName).canonicalFile
            check(destination.parentFile == staging.canonicalFile) { "Native library escaped staging directory." }
            val connection = (URL(library.sourceUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 90_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VoxelLauncher/0.1.0")
            }
            try {
                connection.connect()
                check(connection.url.protocol.equals("https", true)) { "Native download redirected away from HTTPS." }
                check(connection.responseCode in 200..299) { "Native download failed: HTTP ${connection.responseCode}" }
                val digest = MessageDigest.getInstance("SHA-256")
                var received = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(destination).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            received += count
                            check(received <= library.sizeBytes) { "${library.fileName}: download exceeded expected size." }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            onProgress(completed + received, total)
                        }
                        output.fd.sync()
                    }
                }
                check(received == library.sizeBytes) { "${library.fileName}: exact size mismatch." }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                check(actual.equals(library.sha256, true)) { "${library.fileName}: SHA-256 mismatch." }
                completed += received
                destination.setReadable(true, true)
                destination.setExecutable(true, true)
            } finally {
                connection.disconnect()
            }
        }
        backup.deleteRecursively()
        if (target.exists()) check(target.renameTo(backup)) { "Could not preserve previous graphics package." }
        if (!staging.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            error("Could not publish graphics package.")
        }
        backup.deleteRecursively()
        AndroidGraphicsInstallResult(target.absolutePath, manifest.libraries.map { it.fileName }, total)
    } catch (failure: Throwable) {
        staging.deleteRecursively()
        throw failure
    }
}
