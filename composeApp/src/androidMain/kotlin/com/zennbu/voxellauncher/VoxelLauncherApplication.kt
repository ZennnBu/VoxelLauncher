package com.zennbu.voxellauncher

import android.app.Application
import android.content.Context

class VoxelLauncherApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        context = applicationContext
        installVoxelCrashReporter(applicationContext)
    }

    companion object {
        lateinit var context: Context
            private set
    }
}
