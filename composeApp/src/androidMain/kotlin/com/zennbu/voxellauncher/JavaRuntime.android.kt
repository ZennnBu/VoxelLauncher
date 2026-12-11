package com.zennbu.voxellauncher

actual fun detectJavaRuntime(): JavaRuntimeInfo = JavaRuntimeInfo(
    available = false,
    version = null,
    majorVersion = null,
    executable = null,
    detail = "Android Java runtime is not installed yet"
)

actual fun defaultMinecraftDirectory(): String = "minecraft"
