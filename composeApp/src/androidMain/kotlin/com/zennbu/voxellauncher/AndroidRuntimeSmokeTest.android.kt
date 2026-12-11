package com.zennbu.voxellauncher

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

data class AndroidRuntimeSmokeTestResult(
    val passed: Boolean,
    val detectedJavaMajor: Int?,
    val output: String,
    val detail: String
)

/**
 * Executes only the staged runtime's harmless version probe. A passing probe
 * is necessary but not sufficient for Minecraft launch; native LWJGL and
 * renderer checks are still required.
 */
suspend fun validateAndroidRuntimeStartup(
    runtimeDirectory: File,
    expectedJavaMajor: Int
): AndroidRuntimeSmokeTestResult = withContext(Dispatchers.IO) {
    val root = runtimeDirectory.canonicalFile
    val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
    val runtimesRoot = File(appRoot, "runtimes").canonicalFile
    require(root.parentFile == runtimesRoot && root.name == expectedJavaMajor.toString()) {
        "Runtime must be the expected Java version inside the launcher's private runtimes directory."
    }
    val layout = inspectAndroidRuntimeLayout(root)
    if (!layout.complete) {
        clearAndroidRuntimeValidation(root)
        return@withContext AndroidRuntimeSmokeTestResult(false, null, "", layout.detail)
    }
    val probeOutput = File(root, ".java-version-probe.txt")
    probeOutput.delete()
    val process = try {
        ProcessBuilder(layout.javaExecutable.absolutePath, "-version")
            .directory(root)
            .redirectErrorStream(true)
            .redirectOutput(probeOutput)
            .apply {
                val nativeDirs = listOf(
                    File(root, "lib"),
                    File(root, "lib/server"),
                    File(root, "lib/aarch64"),
                    File(root, "lib/aarch64/server")
                ).filter { it.isDirectory }
                environment()["LD_LIBRARY_PATH"] = nativeDirs.joinToString(File.pathSeparator) { it.absolutePath }
            }
            .start()
    } catch (error: Throwable) {
        clearAndroidRuntimeValidation(root)
        return@withContext AndroidRuntimeSmokeTestResult(
            false, null, "", "Could not start Android JVM: ${error.message ?: "process error"}"
        )
    }

    val finished = process.waitFor(25, TimeUnit.SECONDS)
    if (!finished) {
        process.destroyForcibly()
        process.waitFor(5, TimeUnit.SECONDS)
        clearAndroidRuntimeValidation(root)
        return@withContext AndroidRuntimeSmokeTestResult(false, null, "", "Java version probe timed out.")
    }
    val output = runCatching {
        probeOutput.inputStream().bufferedReader().use { it.readText().take(16_384) }
    }.getOrDefault("")
    probeOutput.delete()
    val version = Regex("""version "([^"]+)"""").find(output)?.groupValues?.getOrNull(1)
    val major = version?.removePrefix("1.")?.substringBefore('.')?.toIntOrNull()
        ?: version?.substringBefore('.')?.toIntOrNull()
    val passed = process.exitValue() == 0 && major == expectedJavaMajor
    if (passed) markAndroidRuntimeValidated(layout, expectedJavaMajor)
    else clearAndroidRuntimeValidation(root)
    AndroidRuntimeSmokeTestResult(
        passed, major, output,
        if (passed) "Android JVM startup probe passed for Java $major. Validation is saved on this device."
        else "Android JVM startup probe failed or reported an unexpected Java version."
    )
}
