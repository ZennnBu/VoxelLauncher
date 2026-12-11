package com.zennbu.voxellauncher

enum class AndroidGraphicsBackend {
    SYSTEM_OPENGL,
    GL4ES,
    LTW,
    ZINK,
    TURNIP,
    FREEDRENO
}

data class GraphicsBackendAssessment(
    val backend: AndroidGraphicsBackend,
    val selectable: Boolean,
    val integrated: Boolean,
    val detail: String
)

/**
 * Capability gating only. A detected GPU or Vulkan feature does not mean a
 * third-party translation layer is present in the APK.
 */
fun assessAndroidGraphicsBackends(
    diagnostics: LauncherDeviceDiagnostics
): List<GraphicsBackendAssessment> {
    if (!diagnostics.isAndroid) return AndroidGraphicsBackend.entries.map {
        GraphicsBackendAssessment(it, false, false, "Android-only backend.")
    }
    return listOf(
        GraphicsBackendAssessment(
            AndroidGraphicsBackend.SYSTEM_OPENGL,
            diagnostics.openGlVersion != "Unavailable",
            true,
            if (diagnostics.openGlVersion == "Unavailable") "OpenGL context could not be created."
            else "System OpenGL detected: ${diagnostics.openGlVersion}."
        ),
        GraphicsBackendAssessment(AndroidGraphicsBackend.GL4ES, false, false, "GL4ES native library and EGL bridge are not packaged."),
        GraphicsBackendAssessment(AndroidGraphicsBackend.LTW, false, false, "LTW native library and integration are not packaged."),
        GraphicsBackendAssessment(AndroidGraphicsBackend.ZINK, false, false, "Zink and a compatible Vulkan driver stack are not packaged."),
        GraphicsBackendAssessment(
            AndroidGraphicsBackend.TURNIP, false, false,
            if (diagnostics.vulkanAvailable) "Vulkan hardware detected, but Turnip is not packaged and device support is not validated."
            else "Vulkan hardware not detected; Turnip is not available."
        ),
        GraphicsBackendAssessment(AndroidGraphicsBackend.FREEDRENO, false, false, "Freedreno native driver integration is not packaged.")
    )
}
