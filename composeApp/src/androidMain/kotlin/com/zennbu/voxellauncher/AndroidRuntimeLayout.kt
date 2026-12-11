package com.zennbu.voxellauncher

import java.io.File
import java.security.MessageDigest

data class AndroidRuntimeLayout(
    val root: File,
    val javaExecutable: File,
    val jvmLibrary: File,
    val releaseFile: File,
    val complete: Boolean,
    val detail: String
)

private const val RUNTIME_VALIDATION_FILE = ".voxel-runtime-validation"

internal fun inspectAndroidRuntimeLayout(root: File): AndroidRuntimeLayout {
    val java = File(root, "bin/java")
    val jvmCandidates = listOf(
        File(root, "lib/server/libjvm.so"),
        File(root, "lib/aarch64/server/libjvm.so"),
        File(root, "lib/aarch64/libjvm.so")
    )
    val jvm = jvmCandidates.firstOrNull { it.isFile } ?: jvmCandidates.first()
    val release = File(root, "release")
    val missing = buildList {
        if (!java.isFile) add("bin/java")
        if (!jvm.isFile) add("ARM64-compatible libjvm.so")
        if (!release.isFile) add("release metadata")
    }
    return AndroidRuntimeLayout(
        root = root,
        javaExecutable = java,
        jvmLibrary = jvm,
        releaseFile = release,
        complete = missing.isEmpty(),
        detail = if (missing.isEmpty()) "Runtime file layout is present; Android linker and JVM startup compatibility still require validation."
            else "Runtime incomplete; missing: ${missing.joinToString()}."
    )
}

internal fun androidRuntimeMajor(layout: AndroidRuntimeLayout): Int? {
    if (!layout.complete) return null
    val release = runCatching { layout.releaseFile.readText() }.getOrNull() ?: return null
    val version = Regex("""JAVA_VERSION="([^"]+)"""").find(release)?.groupValues?.getOrNull(1)
        ?: return null
    return version.removePrefix("1.").substringBefore('.').toIntOrNull()
}

private fun releaseDigest(file: File): String =
    MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

/** Persist only a successful local -version probe, tied to the exact runtime files. */
internal fun markAndroidRuntimeValidated(layout: AndroidRuntimeLayout, javaMajor: Int) {
    require(layout.complete && layout.javaExecutable.canExecute())
    require(androidRuntimeMajor(layout) == javaMajor)
    val marker = File(layout.root, RUNTIME_VALIDATION_FILE)
    val temporary = File(layout.root, "$RUNTIME_VALIDATION_FILE.tmp")
    val content = listOf(
        "format=1",
        "javaMajor=$javaMajor",
        "javaLength=${layout.javaExecutable.length()}",
        "javaModified=${layout.javaExecutable.lastModified()}",
        "releaseSha256=${releaseDigest(layout.releaseFile)}"
    ).joinToString("\n", postfix = "\n")
    temporary.writeText(content)
    marker.delete()
    check(temporary.renameTo(marker)) { "Could not save Android runtime validation status." }
}

internal fun clearAndroidRuntimeValidation(root: File) {
    File(root, RUNTIME_VALIDATION_FILE).delete()
    File(root, "$RUNTIME_VALIDATION_FILE.tmp").delete()
}

/** A marker is valid only while the executable and release metadata still match. */
internal fun isAndroidRuntimeValidated(layout: AndroidRuntimeLayout, requiredMajor: Int? = null): Boolean {
    if (!layout.complete || !layout.javaExecutable.canExecute()) return false
    val major = androidRuntimeMajor(layout) ?: return false
    if (requiredMajor != null && major != requiredMajor) return false
    val values = runCatching {
        File(layout.root, RUNTIME_VALIDATION_FILE).readLines()
            .mapNotNull { line ->
                val pair = line.split("=", limit = 2)
                if (pair.size == 2) pair[0] to pair[1] else null
            }.toMap()
    }.getOrNull() ?: return false
    return values["format"] == "1" &&
        values["javaMajor"]?.toIntOrNull() == major &&
        values["javaLength"]?.toLongOrNull() == layout.javaExecutable.length() &&
        values["javaModified"]?.toLongOrNull() == layout.javaExecutable.lastModified() &&
        values["releaseSha256"] == runCatching { releaseDigest(layout.releaseFile) }.getOrNull()
}

/**
 * Only checks a locally staged Android runtime. It deliberately does not treat
 * a desktop Linux JRE as Android-compatible and never executes an unknown binary.
 */
internal fun findStagedAndroidRuntime(root: File, requiredMajor: Int?): AndroidRuntimeLayout? {
    val runtimes = File(root, "runtimes")
    if (!runtimes.isDirectory) return null
    val candidates = runtimes.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name } ?: return null
    val selected = if (requiredMajor == null) candidates.firstOrNull()
        else candidates.firstOrNull { it.name == requiredMajor.toString() }
    return selected?.let(::inspectAndroidRuntimeLayout)
}
