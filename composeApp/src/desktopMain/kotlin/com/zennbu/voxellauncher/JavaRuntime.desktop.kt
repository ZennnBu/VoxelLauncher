package com.zennbu.voxellauncher

import java.io.File

actual fun detectJavaRuntime(): JavaRuntimeInfo {
    val version = System.getProperty("java.version")
    val major = version?.let { value ->
        val normalized = value.removePrefix("1.")
        normalized.takeWhile { it.isDigit() }.toIntOrNull()
    }
    val executable = File(System.getProperty("java.home"), "bin/java").absolutePath
    val available = version != null && File(executable).exists()
    return JavaRuntimeInfo(
        available = available,
        version = version,
        majorVersion = major,
        executable = executable.takeIf { available },
        detail = if (available) "Desktop Java runtime detected" else "Java runtime not detected"
    )
}

actual fun defaultMinecraftDirectory(): String =
    File(System.getProperty("user.home"), ".voxel-launcher").absolutePath
