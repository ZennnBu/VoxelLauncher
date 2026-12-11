package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

actual suspend fun platformExecuteForgeInstaller(
    javaExecutable: String,
    installerPath: String,
    targetGameDirectory: String,
    logPath: String
): String = withContext(Dispatchers.IO) {
    val java = File(javaExecutable).canonicalFile
    val installer = File(installerPath).canonicalFile
    val gameDirectory = File(targetGameDirectory).canonicalFile
    require(java.isFile && java.canExecute()) { "Java executable is unavailable." }
    require(installer.isFile) { "Forge installer JAR is missing." }
    require(gameDirectory.isDirectory) { "Forge target game directory is missing." }
    File(logPath).canonicalFile.parentFile?.mkdirs()
    val process = ProcessBuilder(java.absolutePath, "-jar", installer.absolutePath, "--installClient", gameDirectory.absolutePath)
        .redirectErrorStream(true)
        .redirectOutput(File(logPath).canonicalFile)
        .start()
    val finished = process.waitFor(15, TimeUnit.MINUTES)
    if (!finished) {
        process.destroyForcibly()
        error("Forge installer timed out. See $logPath")
    }
    check(process.exitValue() == 0) { "Forge installer exited with code ${process.exitValue()}. See $logPath" }
    "Forge installer completed successfully. Log: $logPath"
}
