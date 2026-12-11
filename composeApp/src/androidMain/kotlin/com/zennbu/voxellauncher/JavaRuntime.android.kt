package com.zennbu.voxellauncher

import java.io.File

actual fun detectJavaRuntime(): JavaRuntimeInfo {
    val root = VoxelLauncherApplication.context.filesDir
    val candidates = File(root, "runtimes").listFiles()?.filter { it.isDirectory }.orEmpty()
    val valid = candidates.firstOrNull { directory ->
        inspectAndroidRuntimeLayout(directory).complete
    }
    if (valid != null) {
        val release = runCatching { File(valid, "release").readText() }.getOrDefault("")
        val version = Regex("""JAVA_VERSION="([^"]+)"""").find(release)?.groupValues?.getOrNull(1)
        val major = version?.removePrefix("1.")?.substringBefore('.')?.toIntOrNull()
            ?: version?.substringBefore('.')?.toIntOrNull()
        return JavaRuntimeInfo(
            available = false,
            version = version,
            majorVersion = major,
            executable = File(valid, "bin/java").absolutePath,
            detail = "Runtime files detected, but Android linker/JVM startup validation is not implemented; launch remains disabled."
        )
    }
    return JavaRuntimeInfo(
        available = false,
        version = null,
        majorVersion = null,
        executable = null,
        detail = "No staged Android-compatible JVM runtime found. Desktop JRE archives are not accepted."
    )
}

actual fun defaultMinecraftDirectory(): String =
    File(VoxelLauncherApplication.context.filesDir, "minecraft").absolutePath
