package com.zennbu.voxellauncher

import java.io.File

actual fun detectJavaRuntime(): JavaRuntimeInfo {
    val managedPath = File(defaultMinecraftDirectory(), "managed-java-path.txt")
        .takeIf { it.isFile }?.readText()?.trim()
    val executable = managedPath?.takeIf { it.isNotBlank() }
        ?: File(System.getProperty("java.home"), "bin/java").absolutePath
    val javaFile = File(executable)
    if (!javaFile.isFile) {
        return JavaRuntimeInfo(false, null, null, null, "Managed/system Java executable not found")
    }
    val output = runCatching {
        val process = ProcessBuilder(executable, "-version").redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0)
        text
    }.getOrNull()
    val version = Regex("""version \"([^\"]+)\"""").find(output.orEmpty())?.groupValues?.get(1)
        ?: System.getProperty("java.version")
    val major = version?.let { value ->
        val normalized = value.removePrefix("1.")
        normalized.takeWhile { it.isDigit() }.toIntOrNull()
    }
    val available = version != null && major != null
    return JavaRuntimeInfo(
        available = available,
        version = version,
        majorVersion = major,
        executable = executable.takeIf { available },
        detail = if (managedPath != null) "Managed Temurin runtime detected" else "System desktop Java runtime detected"
    )
}

actual fun defaultMinecraftDirectory(): String =
    File(System.getProperty("user.home"), ".voxel-launcher").absolutePath
