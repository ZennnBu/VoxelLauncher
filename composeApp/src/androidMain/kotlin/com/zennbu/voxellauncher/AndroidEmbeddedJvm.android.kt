package com.zennbu.voxellauncher

import java.io.File

/**
 * Experimental in-process Android JVM entry point.
 *
 * This deliberately remains separate from PLAY until the selected runtime's
 * libjvm, Android class-loader hooks, LWJGL Android natives and GLFW backend
 * have all passed device validation.
 */
data class AndroidEmbeddedJvmLaunchRequest(
    val jvmLibraryPath: String,
    val jvmArguments: List<String>,
    val classpath: String,
    val mainClass: String,
    val gameArguments: List<String>,
    val workingDirectory: String,
    val nativeLibraryDirectory: String
)

object AndroidEmbeddedJvm {
    init {
        System.loadLibrary("tessera_bridge")
    }

    @JvmStatic
    private external fun nativeStart(
        jvmLibraryPath: String,
        jvmArguments: Array<String>,
        classpath: String,
        mainClass: String,
        gameArguments: Array<String>,
        workingDirectory: String,
        nativeLibraryDirectory: String
    ): Boolean

    @JvmStatic
    private external fun nativeRequestStop()

    @JvmStatic
    private external fun nativeStatus(): String

    /**
     * Starts JNI_CreateJavaVM on a dedicated native thread.
     * Paths are restricted to VoxelLauncher's app-private storage.
     */
    fun start(request: AndroidEmbeddedJvmLaunchRequest): Boolean {
        val appRoot = VoxelLauncherApplication.context.filesDir.canonicalFile
        val runtimeRoot = File(appRoot, "runtimes").canonicalFile
        val jvm = File(request.jvmLibraryPath).canonicalFile
        val work = File(request.workingDirectory).canonicalFile
        val natives = File(request.nativeLibraryDirectory).canonicalFile

        require(jvm.path.startsWith(runtimeRoot.path + File.separator) && jvm.isFile) {
            "libjvm must exist inside the managed Android runtime directory."
        }
        require(work.path.startsWith(appRoot.path + File.separator) && work.isDirectory) {
            "Minecraft working directory must be inside launcher storage."
        }
        require(natives.path.startsWith(appRoot.path + File.separator) && natives.isDirectory) {
            "Native library directory must be inside launcher storage."
        }
        require(request.classpath.isNotBlank()) { "Minecraft classpath is empty." }
        require(request.mainClass.isNotBlank()) { "Minecraft main class is empty." }
        require(request.jvmArguments.none { it.contains('\u0000') } &&
            request.gameArguments.none { it.contains('\u0000') }) {
            "Launch arguments contain an invalid null character."
        }

        return nativeStart(
            jvm.absolutePath,
            request.jvmArguments.toTypedArray(),
            request.classpath,
            request.mainClass,
            request.gameArguments.toTypedArray(),
            work.absolutePath,
            natives.absolutePath
        )
    }

    /** Requests interruption of the Java main thread; it does not force-kill the VM. */
    fun requestStop() = nativeRequestStop()

    fun status(): String = nativeStatus()
}
