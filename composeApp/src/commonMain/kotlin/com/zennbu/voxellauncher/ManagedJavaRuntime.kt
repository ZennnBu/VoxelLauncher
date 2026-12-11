package com.zennbu.voxellauncher

/** Installs a managed runtime where the platform can execute desktop JVM binaries. */
expect suspend fun installManagedJavaRuntime(javaMajorVersion: Int): JavaRuntimeInfo
