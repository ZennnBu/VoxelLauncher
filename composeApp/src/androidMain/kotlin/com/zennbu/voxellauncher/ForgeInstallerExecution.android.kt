package com.zennbu.voxellauncher

actual suspend fun platformExecuteForgeInstaller(
    javaExecutable: String,
    installerPath: String,
    targetGameDirectory: String,
    logPath: String
): String {
    error("Forge installer execution is desktop-only until a supported Android Java runtime and native environment are available.")
}
