package com.zennbu.voxellauncher

actual suspend fun installManagedJavaRuntime(javaMajorVersion: Int): JavaRuntimeInfo {
    error("A desktop Temurin JRE cannot run as an Android game runtime. Android requires a compatible ART/launcher runtime and Android-native Minecraft libraries; this installer is intentionally disabled.")
}
