package com.zennbu.voxellauncher

actual suspend fun platformStartMinecraft(
    javaExecutable: String,
    arguments: List<String>,
    workingDirectory: String
): String {
    error("Android Java runtime and game process integration are not available yet.")
}
