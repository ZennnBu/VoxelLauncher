package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

actual suspend fun platformStartMinecraft(
    javaExecutable: String,
    arguments: List<String>,
    workingDirectory: String
): String = withContext(Dispatchers.IO) {
    val java = File(javaExecutable).canonicalFile
    require(java.isFile) { "Java executable does not exist: $java" }
    val directory = File(workingDirectory).canonicalFile
    require(directory.isDirectory) { "Minecraft game directory is missing: $directory" }
    val process = ProcessBuilder(listOf(java.absolutePath) + arguments)
        .directory(directory)
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.appendTo(File(directory, "latest.log")))
        .start()
    "Minecraft process started (PID ${process.pid()}). Log: ${File(directory, "latest.log").absolutePath}"
}
