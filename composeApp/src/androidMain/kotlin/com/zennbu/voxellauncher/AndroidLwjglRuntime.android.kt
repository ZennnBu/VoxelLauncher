package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * ARM64 Android LWJGL/SDL3/OpenAL/Vulkan runtime.
 * Upstream: https://github.com/Aotium/BuildNatives4Android
 * Release: runtime-3.4.3-android-20261125-r5
 * Upstream package license: GPL-3.0-or-later. Component licenses are in
 * the extracted licenses/ directory.
 *
 * This archive does not include the launcher-side SDL Activity host or
 * libtessera_bridge.so. Installing it alone does NOT enable Minecraft launch.
 */
data class AndroidLwjglRuntimePackage(
    val version: String,
    val abi: String,
    val archiveUrl: String,
    val archiveSha256: String,
    val archiveSizeBytes: Long,
    val upstreamLicense: String
)

data class AndroidLwjglRuntimeInstallResult(
    val installedDirectory: String,
    val version: String,
    val bytesDownloaded: Long
)

fun verifiedAndroidLwjglRuntimePackage(): AndroidLwjglRuntimePackage =
    AndroidLwjglRuntimePackage(
        version = "3.4.3",
        abi = "arm64-v8a",
        archiveUrl = "https://github.com/Aotium/BuildNatives4Android/releases/download/runtime-3.4.3-android-20261125-r5/tessera-runtime-3.4.3-arm64-v8a.zip",
        archiveSha256 = "12e39c61a123f0b262fb550806af42247ba939d635a599ddd2279ee3bcc1139f",
        archiveSizeBytes = 20_198_450L,
        upstreamLicense = "GPL-3.0-or-later"
    )

private val requiredLwjglRuntimeFiles = listOf(
    "lwjgl/3.4.3/lwjgl.jar",
    "lwjgl/3.4.3/lwjgl-glfw.jar",
    "lwjgl/3.4.3/lwjgl-sdl.jar",
    "lwjgl/3.4.3/lwjgl-openal.jar",
    "lwjgl/3.4.3/lwjgl-vulkan.jar",
    "lwjgl/3.4.3/lwjgl-vma.jar",
    "lwjgl/3.4.3/lwjgl-opengl.jar",
    "lwjgl/3.4.3/natives/arm64-v8a/liblwjgl.so",
    "native/arm64-v8a/libSDL3.so",
    "native/arm64-v8a/libopenal.so",
    "native/arm64-v8a/liboboe.so",
    "native/arm64-v8a/libshaderc.so",
    "native/arm64-v8a/libspirv-cross.so",
    "native/arm64-v8a/libjemalloc.so",
    "native/arm64-v8a/libc++_shared.so",
    "jna/5.17.0/libjnidispatch.so",
    "manifest.json",
    "SHA256SUMS"
)

suspend fun installAndroidLwjglRuntime(
    runtime: AndroidLwjglRuntimePackage,
    deviceAbi: String,
    onProgress: (Long, Long) -> Unit = { _, _ -> }
): AndroidLwjglRuntimeInstallResult = withContext(Dispatchers.IO) {
    require(normalizeAndroidAbi(deviceAbi) == runtime.abi) {
        "This LWJGL runtime currently supports ARM64 Android only."
    }
    require(runtime.version == "3.4.3")
    require(runtime.archiveUrl.startsWith("https://"))
    require(runtime.archiveSha256.matches(Regex("^[a-fA-F0-9]{64}$")))
    require(runtime.archiveSizeBytes > 0L)

    val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
    val root = File(appRoot, "lwjgl-runtime").canonicalFile
    check(root.path.startsWith(appRoot.path + File.separator))
    root.mkdirs()
    val staging = File(root, ".staging-${runtime.version}")
    val archive = File(root, ".runtime-${runtime.version}.zip.part")
    val target = File(root, runtime.version)
    val backup = File(root, ".backup-${runtime.version}")
    staging.deleteRecursively()
    archive.delete()

    val connection = (URL(runtime.archiveUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20_000
        readTimeout = 90_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "VoxelLauncher/0.1.0")
    }
    try {
        connection.connect()
        check(connection.url.protocol.equals("https", ignoreCase = true)) {
            "LWJGL runtime download redirected away from HTTPS."
        }
        check(connection.responseCode in 200..299) {
            "LWJGL runtime download failed: HTTP ${connection.responseCode}"
        }
        var received = 0L
        connection.inputStream.use { input ->
            FileOutputStream(archive).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    received += count
                    check(received <= runtime.archiveSizeBytes) {
                        "LWJGL runtime archive exceeds its pinned size."
                    }
                    output.write(buffer, 0, count)
                    onProgress(received, runtime.archiveSizeBytes)
                }
                output.fd.sync()
            }
        }
        check(received == runtime.archiveSizeBytes) { "LWJGL runtime archive size mismatch." }
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        check(actualHash.equals(runtime.archiveSha256, ignoreCase = true)) {
            "LWJGL runtime SHA-256 verification failed."
        }

        staging.mkdirs()
        ZipFile(archive).use { zip ->
            val entries = zip.entries
            var expanded = 0L
            var count = 0
            while (entries.hasMoreElements()) {
                currentCoroutineContext().ensureActive()
                val entry = entries.nextElement()
                count++
                check(count <= 20_000) { "LWJGL archive contains too many entries." }
                check(!entry.isUnixSymlink) { "LWJGL archive contains a symbolic link." }
                val rawName = entry.name.replace('\\', '/').removePrefix("./")
                val name = if (entry.isDirectory) rawName.trimEnd('/') else rawName
                require(name.isNotBlank() && !name.startsWith("/") &&
                    name.split('/').none { it == ".." || it.isBlank() }) {
                    "Unsafe LWJGL archive entry."
                }
                val output = File(staging, name).canonicalFile
                check(output.path.startsWith(staging.canonicalPath + File.separator)) {
                    "LWJGL archive path escaped staging storage."
                }
                if (entry.isDirectory) {
                    output.mkdirs()
                } else {
                    check(entry.size >= 0L) { "LWJGL archive entry has an unknown size." }
                    expanded += entry.size
                    check(expanded <= 750_000_000L) {
                        "LWJGL archive expands beyond the 750 MB safety limit."
                    }
                    output.parentFile?.mkdirs()
                    check(output.createNewFile()) { "Duplicate LWJGL archive path: $name" }
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(output).use { destination ->
                            input.copyTo(destination)
                            destination.fd.sync()
                        }
                    }
                }
            }
        }

        val missing = requiredLwjglRuntimeFiles.filterNot { File(staging, it).isFile }
        check(missing.isEmpty()) { "LWJGL runtime is incomplete: ${missing.joinToString()}" }
        check(File(staging, "licenses").isDirectory) {
            "LWJGL runtime license directory is missing."
        }

        backup.deleteRecursively()
        if (target.exists()) check(target.renameTo(backup)) {
            "Could not preserve the previous LWJGL runtime."
        }
        if (!staging.renameTo(target)) {
            if (backup.exists()) backup.renameTo(target)
            error("Could not publish the LWJGL runtime.")
        }
        backup.deleteRecursively()
        AndroidLwjglRuntimeInstallResult(target.absolutePath, runtime.version, received)
    } catch (error: Throwable) {
        staging.deleteRecursively()
        if (backup.exists() && !target.exists()) {
            check(backup.renameTo(target)) {
                "LWJGL runtime install failed and the previous version could not be restored."
            }
        }
        throw error
    } finally {
        archive.delete()
        connection.disconnect()
    }
}
