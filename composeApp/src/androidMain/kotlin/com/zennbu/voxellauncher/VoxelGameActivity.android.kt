package com.zennbu.voxellauncher

import android.content.pm.ActivityInfo
import android.os.Bundle
import org.libsdl.app.SDLActivity
import java.io.File

/**
 * SDL3 3.4.16 Android game-host activity.
 *
 * SDL3 is loaded from the SHA-256 verified private runtime package; the SDL
 * native entry point and Voxel Vulkan bridge are bundled with the APK.
 */
class VoxelGameActivity : SDLActivity() {
    private fun runtimeNativeDirectory(): File =
        File(filesDir, "lwjgl-runtime/3.4.3/native/arm64-v8a")

    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        super.onCreate(savedInstanceState)
    }

    override fun getLibraries(): Array<String> = arrayOf("SDL3", "main")

    override fun loadLibraries() {
        val directory = runtimeNativeDirectory()
        val cxx = File(directory, "libc++_shared.so")
        val oboe = File(directory, "liboboe.so")
        val sdl = File(directory, "libSDL3.so")
        check(sdl.isFile) {
            "Install the verified LWJGL / SDL3 runtime before opening the game host."
        }
        if (cxx.isFile) System.load(cxx.absolutePath)
        if (oboe.isFile) System.load(oboe.absolutePath)
        System.load(sdl.absolutePath)
        System.loadLibrary("tessera_bridge")
        System.loadLibrary("main")
    }

    override fun getArguments(): Array<String> =
        arrayOf(File(runtimeNativeDirectory(), "libSDL3.so").absolutePath)
}
