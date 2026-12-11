import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

    val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
    val runtimeRoot = File(appRoot, "runtimes").canonicalFile
    val java = File(request.javaExecutable).canonicalFile
    val work = File(request.workingDirectory).canonicalFile
    val libraries = File(request.libraryDirectory).canonicalFile
    val natives = File(request.nativesDirectory).canonicalFile
    check(java.path.startsWith(runtimeRoot.path + File.separator)) { "Java executable is outside the managed runtime directory." }
    check(work.path.startsWith(appRoot.path + File.separator)) { "Game directory is outside launcher storage." }
    check(libraries.path.startsWith(appRoot.path + File.separator) && natives.path.startsWith(appRoot.path + File.separator)) {
        "Native or library path is outside launcher storage."
    }
    check(java.isFile && java.canExecute()) { "Validated Java executable is not executable." }
    check(work.isDirectory) { "Minecraft working directory does not exist." }
    check(libraries.isDirectory && natives.isDirectory) { "Native or library directory is missing." }

    val command = buildList {
        add(java.absolutePath)
        addAll(request.jvmArguments)
        add("-Djava.library.path=${natives.absolutePath}")
        add("-cp")
        add(request.classpath)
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
    try {
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                currentCoroutineContext().ensureActive()
                if (output.length < 256_000) output.appendLine(line)
                onOutput(line)
            }
        }
        AndroidJvmProcessResult(process.waitFor(), output.toString())
    } catch (cancelled: CancellationException) {
        process.destroy()
        if (process.isAlive) process.destroyForcibly()
        throw cancelled
    } catch (error: Throwable) {
        process.destroyForcibly()
        throw error
    }
}
