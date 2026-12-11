package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AndroidJvmProcessResult(
    val exitCode: Int,
    val output: String
)

/**
 * Process execution is hard-gated by the runtime smoke-test flag and native
 * dependency report. This bridge is not called by PLAY until those checks pass.
 */
suspend fun executeAndroidJvmProcess(
    request: AndroidJvmLaunchRequest,
    onOutput: (String) -> Unit = {}
): AndroidJvmProcessResult = withContext(Dispatchers.IO) {
    val gate = validateAndroidJvmLaunchRequest(request)
    check(gate.allowed) { gate.blockers.joinToString(" ") }

    val java = File(request.javaExecutable).canonicalFile
    val work = File(request.workingDirectory).canonicalFile
    val libraries = File(request.libraryDirectory).canonicalFile
    val natives = File(request.nativesDirectory).canonicalFile
    check(java.isFile && java.canExecute()) { "Validated Java executable is not executable." }
    check(work.isDirectory) { "Minecraft working directory does not exist." }
    check(libraries.isDirectory && natives.isDirectory) { "Native or library directory is missing." }

    val command = buildList {
        add(java.absolutePath)
        addAll(request.jvmArguments)
        add("-Djava.library.path=${natives.absolutePath}")
        add("-cp")
        add(request.jvmArguments.firstOrNull { it.startsWith("-Djava.class.path=") }
            ?.substringAfter("=") ?: "")
        add(request.mainClass)
        addAll(request.gameArguments)
    }.filter { it.isNotEmpty() }

    val process = ProcessBuilder(command)
        .directory(work)
        .redirectErrorStream(true)
        .apply {
            environment()["LD_LIBRARY_PATH"] = listOf(natives.absolutePath, libraries.absolutePath)
                .joinToString(File.pathSeparator)
        }
        .start()

    val output = StringBuilder()
    process.inputStream.bufferedReader().useLines { lines ->
        lines.forEach { line ->
            if (output.length < 256_000) output.appendLine(line)
            onOutput(line)
        }
    }
    AndroidJvmProcessResult(process.waitFor(), output.toString())
}
