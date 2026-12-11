package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private enum class ManagedContent(val folder: String, val extension: String, val title: String) {
    MODS("mods", ".jar", "MODS"),
    RESOURCE_PACKS("resourcepacks", ".zip", "RESOURCE PACKS")
}

@Composable
fun InstalledContentScreen() {
    var category by remember { mutableStateOf(ManagedContent.MODS) }
    var entries by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Installed content will appear here.") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    var activeProfileId by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val baseDirectory = remember(activeProfileId) {
        if (activeProfileId.matches(Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")))
            "${defaultMinecraftDirectory()}/profiles/$activeProfileId"
        else defaultMinecraftDirectory()
    }
    val directory = remember(category, baseDirectory) { "$baseDirectory/${category.folder}" }

    LaunchedEffect(Unit) {
        activeProfileId = runCatching {
            platformReadTextFile("${defaultMinecraftDirectory()}/profiles/active-profile.txt").trim()
        }.getOrDefault("")
    }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            try {
                entries = platformListFiles(directory).filter {
                    it.endsWith(category.extension, true) || it.endsWith(category.extension + ".disabled", true)
                }.sortedBy { it.lowercase() }
                message = "${entries.size} installed item(s) • ${category.folder}/"
            } catch (e: Exception) {
                error = e.message ?: "Could not read installed content."
            } finally { loading = false }
        }
    }
    LaunchedEffect(category, activeProfileId) { refresh() }

    Column(Modifier.fillMaxSize().background(Color(0xFF141414), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("INSTALLED CONTENT", color = Color(0xFFD5A84F), fontSize = 18.sp)
        Text(
            if (activeProfileId.isBlank()) "Global instance • ${category.folder}/"
            else "Active profile: $activeProfileId • ${category.folder}/",
            color = Color(0xFF96918A), fontSize = 10.sp
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ManagedContent.entries.forEach { item ->
                Button(onClick = { category = item }) { Text(item.title) }
            }
            Spacer(Modifier.weight(1f))
            Button(enabled = !loading, onClick = { refresh() }) { Text("REFRESH") }
        }
        Text(message, color = Color(0xFF96918A), fontSize = 10.sp)
        error?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
        if (pendingDelete != null) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF30271B), RoundedCornerShape(8.dp)).padding(10.dp)) {
                Text("Remove ${pendingDelete} permanently?", color = Color.White, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val name = pendingDelete ?: return@Button
                        scope.launch {
                            try {
                                platformDeleteFile("${directory}/${name}")
                                message = "Removed: $name"
                                pendingDelete = null
                                refresh()
                            } catch (e: Exception) { error = e.message ?: "Remove failed." }
                        }
                    }) { Text("CONFIRM REMOVE") }
                    Button(onClick = { pendingDelete = null }) { Text("CANCEL") }
                }
            }
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(entries, key = { it }) { name ->
                val disabled = name.endsWith(".disabled", true)
                val activeName = if (disabled) name.removeSuffix(".disabled") else name
                Row(Modifier.fillMaxWidth().background(Color(0xFF1B1A18), RoundedCornerShape(9.dp)).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(activeName, color = Color(0xFFF4F1EA), fontSize = 11.sp)
                        Text(if (disabled) "DISABLED" else "ENABLED", color = if (disabled) Color(0xFF96918A) else Color(0xFFD5A84F), fontSize = 9.sp)
                    }
                    Button(enabled = !loading, onClick = {
                        scope.launch {
                            try {
                                val target = if (disabled) name.removeSuffix(".disabled") else "$name.disabled"
                                platformRenameFile("${directory}/${name}", "${directory}/${target}")
                                message = if (disabled) "Enabled: $activeName" else "Disabled: $activeName"
                                refresh()
                            } catch (e: Exception) { error = e.message ?: "Could not change item state." }
                        }
                    }) { Text(if (disabled) "ENABLE" else "DISABLE") }
                    Button(onClick = { pendingDelete = name }) { Text("REMOVE") }
                }
            }
        }
        if (!loading && entries.isEmpty()) Text("No installed ${category.title.lowercase()} found.", color = Color(0xFF96918A), fontSize = 11.sp)
        Text("Disable renames the file to .disabled. Remove permanently deletes the selected file.", color = Color(0xFF96918A), fontSize = 9.sp)
    }
}
