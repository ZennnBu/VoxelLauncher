package com.zennbu.voxellauncher

import java.io.File

data class AndroidOpenAlProbeResult(
    val readyForContextTest: Boolean,
    val loadedLibraries: List<String>,
    val failures: List<String>,
    val note: String
)

/**
 * Loads OpenAL shared objects only from a verified app-private package folder.
 * A successful dlopen is not an OpenAL device/context test; that still needs
 * an Android-aware LWJGL/OpenAL JNI implementation and real device playback.
 */
fun probeAndroidOpenAlLibraries(nativeDirectory: File): AndroidOpenAlProbeResult {
    val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
    val root = nativeDirectory.canonicalFile
    require(root.path.startsWith(appRoot.path + File.separator)) {
        "OpenAL libraries must be inside launcher-private storage."
    }
    val required = listOf("libopenal.so", "liblwjgl_openal.so")
    val loaded = mutableListOf<String>()
    val failures = mutableListOf<String>()
    required.forEach { name ->
        val library = File(root, name).canonicalFile
        if (!library.path.startsWith(root.path + File.separator) || !library.isFile) {
            failures += "$name is missing."
        } else {
            try {
                System.load(library.absolutePath)
                loaded += name
            } catch (error: UnsatisfiedLinkError) {
                failures += "$name failed to load: ${error.message ?: "linker error"}"
            } catch (error: SecurityException) {
                failures += "$name was blocked by Android."
            }
        }
    }
    return AndroidOpenAlProbeResult(
        readyForContextTest = failures.isEmpty(),
        loadedLibraries = loaded,
        failures = failures,
        note = "Library loading alone does not prove that an OpenAL device, context or audio playback works."
    )
}
