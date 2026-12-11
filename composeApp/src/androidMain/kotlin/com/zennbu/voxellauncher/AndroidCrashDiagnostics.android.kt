package com.zennbu.voxellauncher

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun crashReportFile(context: Context) = File(context.filesDir, "diagnostics/last-crash.txt")

fun installVoxelCrashReporter(context: Context) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching {
            val report = crashReportFile(context)
            report.parentFile?.mkdirs()
            val trace = StringWriter().also { writer -> error.printStackTrace(PrintWriter(writer)) }.toString()
            report.writeText(
                "VoxelLauncher crash report\n" +
                    "Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())}\n" +
                    "Thread: ${thread.name}\n" +
                    "Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
                    "Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n\n" +
                    trace
            )
        }
        if (previous != null) previous.uncaughtException(thread, error)
        else {
            android.os.Process.killProcess(android.os.Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }
}

@Composable
fun AndroidCrashDiagnosticsPanel(modifier: Modifier = Modifier) {
    var report by remember { mutableStateOf<String?>(null) }
    var refreshed by remember { mutableIntStateOf(0) }
    LaunchedEffect(refreshed) {
        report = runCatching { crashReportFile(VoxelLauncherApplication.context).takeIf { it.isFile }?.readText() }.getOrNull()
    }
    Column(
        modifier.fillMaxSize().background(Color(0xFF141414), RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF29251E), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("CRASH DIAGNOSTICS", color = Color(0xFFD5A84F), fontSize = 15.sp)
        Text("The latest uncaught app crash is saved locally on this device. No report is uploaded automatically.",
            color = Color(0xFF96918A), fontSize = 10.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { refreshed++ }) { Text("REFRESH REPORT") }
            Button(onClick = {
                runCatching { crashReportFile(VoxelLauncherApplication.context).delete() }
                report = null
            }) { Text("CLEAR REPORT") }
        }
        if (report.isNullOrBlank()) {
            Text("No saved crash report yet.", color = Color(0xFFF4F1EA), fontSize = 11.sp)
        } else {
            Text(report!!.takeLast(12000), color = Color(0xFFE0D8C9), fontSize = 9.sp)
        }
    }
}
