package com.zennbu.voxellauncher

/** Platform-private persistence for non-secret launcher preferences. */
expect suspend fun platformReadLauncherPreferences(): String?
expect suspend fun platformWriteLauncherPreferences(contents: String)
