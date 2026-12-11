package com.zennbu.voxellauncher

import java.io.File

data class AndroidRuntimeLayout(
    val root: File,
    val javaExecutable: File,
    val jvmLibrary: File,
    val releaseFile: File,
    val complete: Boolean,
    val detail: String
)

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
