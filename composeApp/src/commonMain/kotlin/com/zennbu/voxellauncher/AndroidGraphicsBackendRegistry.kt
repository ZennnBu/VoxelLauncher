package com.zennbu.voxellauncher

/**
 * Runtime state for a renderer. "Installed" is deliberately separate from
 * "loadable": a backend becomes selectable only after its verified libraries
 * are present and the Android loader has loaded every declared library.
 */
data class AndroidGraphicsBackendState(
    val kind: AndroidGraphicsPackageKind,
    val displayName: String,
    val manifest: AndroidGraphicsPackageManifest?,
    val installedDirectory: String?,
    val loadedLibraries: Set<String>,
    val loadFailures: List<String>
) {
    val ready: Boolean
        get() {
            val packageManifest = manifest ?: return false
            val directory = installedDirectory ?: return false
            if (directory.isBlank() || loadFailures.isNotEmpty() || packageManifest.libraries.isEmpty()) return false
            return packageManifest.libraries.all { it.fileName in loadedLibraries }
        }
}

data class AndroidGraphicsSelection(
    val selected: AndroidGraphicsPackageKind?,
    val accepted: Boolean,
    val reason: String
)

fun selectAndroidGraphicsBackend(
    requested: AndroidGraphicsPackageKind,
    states: List<AndroidGraphicsBackendState>
): AndroidGraphicsSelection {
    val state = states.firstOrNull { it.kind == requested }
        ?: return AndroidGraphicsSelection(null, false, "Renderer package is not installed.")
    if (!state.ready) {
        return AndroidGraphicsSelection(
            null, false,
            if (state.loadFailures.isNotEmpty()) state.loadFailures.joinToString()
            else "Renderer is not ready: install and load all verified native libraries first."
        )
    }
    return AndroidGraphicsSelection(requested, true, "${state.displayName} native libraries are loaded.")
}

fun availableAndroidGraphicsBackends(states: List<AndroidGraphicsBackendState>): Set<AndroidGraphicsPackageKind> =
    states.filter { it.ready }.map { it.kind }.toSet()
