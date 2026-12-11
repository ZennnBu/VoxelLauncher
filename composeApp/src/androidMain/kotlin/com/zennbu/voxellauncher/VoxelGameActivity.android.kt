package com.zennbu.voxellauncher

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

/**
 * Full-screen Android host for the pinned GLFW Android backend.
 * The game surface is supplied by AndroidGameSurface; it is not the old SDL
 * smoke-test activity. Minecraft process startup remains separately gated
 * until a compatible Android JVM/runtime is available.
 */
class VoxelGameActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        super.onCreate(savedInstanceState)
        setContent {
            AndroidGameSurface(
                modifier = Modifier.fillMaxSize(),
                onSurfaceCreated = { },
                onSurfaceChanged = { _, _, _ -> },
                onSurfaceDestroyed = { }
            )
        }
    }
}
