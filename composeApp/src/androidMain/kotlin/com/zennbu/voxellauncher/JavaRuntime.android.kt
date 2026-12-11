package com.zennbu.voxellauncher

import java.io.File

actual fun detectJavaRuntime(): JavaRuntimeInfo {
    val root = VoxelLauncherApplication.context.filesDir
    val runtimesRoot = File(root, "runtimes")
    val candidates = runtimesRoot.listFiles()?.filter { it.isDirectory }.orEmpty()
    val valid = candidates
        .map(::inspectAndroidRuntimeLayout)
        .filter { isAndroidRuntimeValidated(it) }
        .maxByOrNull { androidRuntimeMajor(it) ?: 0 }

    if (valid != null) {
        val release = runCatching { valid.releaseFile.readText() }.getOrDefault("")
        val version = Regex("""JAVA_VERSION="([^"]+)"""").find(release)?.groupValues?.getOrNull(1)
        val major = androidRuntimeMajor(valid)
        return JavaRuntimeInfo(
            available = true,
            version = version,
            majorVersion = major,
            executable = valid.javaExecutable.absolutePath,
            detail = "Android JVM Java $major passed its saved startup probe. Minecraft still requires compatible Android game natives."
        )
    }
    return JavaRuntimeInfo(
        available = false,
        version = null,
        majorVersion = null,
        executable = null,
        detail = "No Android JVM has passed its startup probe on this device. Install a runtime and run its validation test."
    )
}

actual fun defaultMinecraftDirectory(): String =
    File(VoxelLauncherApplication.context.filesDir, "minecraft").absolutePath
