package com.zennbu.voxellauncher

expect suspend fun platformExecuteForgeInstaller(
    javaExecutable: String,
    installerPath: String,
    targetGameDirectory: String,
    logPath: String
): String
