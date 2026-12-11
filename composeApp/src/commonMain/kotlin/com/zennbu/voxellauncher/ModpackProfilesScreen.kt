package com.zennbu.voxellauncher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private data class ProfileEntry(
    val id: String,
    val name: String,
    val gameVersion: String,
    val loaders: List<String>,
    val installedFiles: Int,
    val baseGameInstalled: Boolean,
    val directory: String
)

private val profileIdPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")

@Composable
fun ModpackProfilesScreen(modifier: Modifier = Modifier) {
    val root = "${defaultMinecraftDirectory()}/profiles"
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<ProfileEntry>>(emptyList()) }
    var active by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf("") }
    var renameValue by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Loading imported profiles…") }
    var error by remember { mutableStateOf<String?>(null) }
    var invalidCount by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    suspend fun refreshProfiles() {
        busy = true
        error = null
        try {
            platformCreateDirectory(root)
            val storedActive = runCatching {
                platformReadTextFile("$root/active-profile.txt").trim()
            }.getOrDefault("")
            var rejected = 0
            val loaded = platformListDirectories(root).mapNotNull { id ->
                if (!profileIdPattern.matches(id) || id.startsWith(".staging-")) {
                    rejected++
                    return@mapNotNull null
                }
                val path = "$root/$id"
                val meta = runCatching {
                    Json.parseToJsonElement(platformReadTextFile("$path/.voxel-profile.json")).jsonObject
                }.getOrNull()
                if (meta == null) {
                    rejected++
                    return@mapNotNull null
                }
                val declaredId = meta["profileId"]?.jsonPrimitive?.contentOrNull
                val gameVersion = meta["gameVersion"]?.jsonPrimitive?.contentOrNull
                val name = meta["name"]?.jsonPrimitive?.contentOrNull
                if ((declaredId != null && declaredId != id) || gameVersion.isNullOrBlank()) {
                    rejected++
                    return@mapNotNull null
                }
                ProfileEntry(
                    id = id,
                    name = name?.takeIf { it.isNotBlank() } ?: id,
                    gameVersion = gameVersion,
                    loaders = meta["loaders"]?.jsonArray?.mapNotNull {
                        runCatching { it.jsonPrimitive.contentOrNull }.getOrNull()
                    }.orEmpty(),
                    installedFiles = (meta["installedFiles"]?.jsonPrimitive?.intOrNull ?: 0).coerceAtLeast(0),
                    baseGameInstalled = meta["baseGameInstalled"]?.jsonPrimitive?.booleanOrNull == true,
                    directory = path
                )
            }.sortedBy { it.name.lowercase() }
            val validActive = storedActive.takeIf { selected -> loaded.any { it.id == selected } }.orEmpty()
            if (validActive != storedActive) {
                platformWriteTextFile("$root/active-profile.txt", validActive)
            }
            profiles = loaded
            active = validActive
            invalidCount = rejected
            status = "${loaded.size} valid profile(s) • sorted by name"
        } catch (e: Exception) {
            error = e.message ?: "Could not load profiles."
            status = "Profile scan failed."
        } finally {
            busy = false
        }
    }

    LaunchedEffect(Unit) { refreshProfiles() }

    Column(
        modifier.fillMaxSize().background(Color(0xFF141414), RoundedCornerShape(18.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Text("MODPACK PROFILES", color = Color(0xFFD5A84F), fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text("Separate imported instances • Minecraft Java", color = Color(0xFF96918A), fontSize = 10.sp)
            }
            Button(enabled = !busy, onClick = { scope.launch { refreshProfiles() } }) { Text("REFRESH") }
        }
        Text(status, color = Color(0xFFB7A47D), fontSize = 10.sp)
        if (invalidCount > 0) {
            Text("$invalidCount incomplete or invalid profile folder(s) were safely ignored.", color = Color(0xFFE0B17C), fontSize = 9.sp)
        }
        error?.let { Text(it, color = Color(0xFFE09A83), fontSize = 10.sp) }
        if (profiles.isEmpty() && !busy) {
            Text("No imported profiles yet. Install a Modrinth .mrpack from Modpacks.", color = Color(0xFF96918A), fontSize = 11.sp)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(profiles, key = { it.id }) { p ->
                var loaderCheckText by remember(p.id) { mutableStateOf("Loader compatibility not checked") }
                var checkingLoader by remember(p.id) { mutableStateOf(false) }
                var baseInstallStatus by remember(p.id) { mutableStateOf(if (p.baseGameInstalled) "Base Minecraft files installed" else "Base Minecraft files not installed") }
                Column(
                    Modifier.fillMaxWidth().background(Color(0xFF1B1A18), RoundedCornerShape(10.dp)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = Color(0xFFF4F1EA), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "${p.gameVersion} • ${p.loaders.joinToString().ifBlank { "Vanilla" }} • ${p.installedFiles} files",
                                color = Color(0xFF96918A), fontSize = 9.sp
                            )
                            Text(p.id, color = Color(0xFF77716A), fontSize = 8.sp)
                            Text("Isolated folders: mods • resourcepacks • saves • config", color = Color(0xFF77716A), fontSize = 8.sp)
                        }
                        Text(
                            if (active == p.id) "ACTIVE" else "PROFILE",
                            color = if (active == p.id) Color(0xFFD5A84F) else Color(0xFF96918A),
                            fontSize = 9.sp
                        )
                    }
                    Text(loaderCheckText, color = if (loaderCheckText.startsWith("Compatible")) Color(0xFFD5A84F) else Color(0xFF96918A), fontSize = 8.sp)
                    Text(baseInstallStatus, color = if (p.baseGameInstalled) Color(0xFFD5A84F) else Color(0xFF96918A), fontSize = 8.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Button(enabled = !busy && !checkingLoader, onClick = {
                            scope.launch {
                                checkingLoader = true
                                baseInstallStatus = "Fetching official Minecraft ${p.gameVersion} manifest…"
                                try {
                                    val version = fetchMinecraftVersions().firstOrNull { it.id == p.gameVersion }
                                        ?: error("Minecraft ${p.gameVersion} is not present in the official Mojang manifest.")
                                    val platform = detectLauncherPlatform()
                                    val plan = createMinecraftInstallPlan(
                                        version, platform.targetOs, platform.architecture,
                                        includeNativeLibraries = !platform.isAndroid
                                    )
                                    val existingInvalid = verifyMinecraftInstallation(plan, defaultMinecraftDirectory())
                                    if (existingInvalid.isEmpty()) {
                                        baseInstallStatus = "Existing base game is already valid; linking it to this profile…"
                                    } else {
                                        baseInstallStatus = "Downloading ${plan.plannedFileCount} base game files…"
                                        downloadMinecraftInstallPlan(plan, defaultMinecraftDirectory()) { progress ->
                                            baseInstallStatus = "Downloading ${progress.currentFile} • ${(progress.fraction * 100).toInt()}%"
                                        }
                                    }
                                    baseInstallStatus = "Verifying Minecraft files…"
                                    val invalid = verifyMinecraftInstallation(plan, defaultMinecraftDirectory())
                                    check(invalid.isEmpty()) { "Base game verification failed for ${invalid.size} file(s)." }
                                    val metadataPath = "${p.directory}/.voxel-profile.json"
                                    val metadata = Json.parseToJsonElement(platformReadTextFile(metadataPath)).jsonObject.toMutableMap()
                                    metadata["baseGameInstalled"] = JsonPrimitive(true)
                                    metadata["baseGameVersion"] = JsonPrimitive(plan.versionId)
                                    metadata["baseGameDirectory"] = JsonPrimitive(defaultMinecraftDirectory())
                                    platformWriteTextFile(metadataPath, JsonObject(metadata).toString())
                                    baseInstallStatus = "Base Minecraft ${plan.versionId} downloaded • supplied hashes checked."
                                    refreshProfiles()
                                } catch (e: Exception) {
                                    baseInstallStatus = "Base game install failed • ${e.message ?: "unknown error"}"
                                } finally { checkingLoader = false }
                            }
                        }) { Text(if (checkingLoader) "INSTALLING BASE…" else if (p.baseGameInstalled) "REPAIR BASE GAME" else "INSTALL BASE GAME") }
                        Button(enabled = !busy && !checkingLoader, onClick = {
                            scope.launch {
                                checkingLoader = true
                                loaderCheckText = "Checking official loader metadata…"
                                try {
                                    val checks = checkProfileLoaderCompatibility(p.gameVersion, p.loaders)
                                    val failed = checks.filterNot { it.compatible }
                                    loaderCheckText = if (failed.isEmpty()) "Compatible • " + checks.joinToString { it.detail }
                                        else "Not compatible • " + failed.joinToString { it.detail }
                                } catch (e: Exception) {
                                    loaderCheckText = "Check failed • ${e.message ?: "metadata unavailable"}"
                                } finally { checkingLoader = false }
                            }
                        }) { Text(if (checkingLoader) "CHECKING…" else "CHECK LOADER") }
                        val hasFabric = p.loaders.any { it.startsWith("fabric:", true) || it.startsWith("fabric-loader:", true) }
                        val hasForge = p.loaders.any { it.startsWith("forge:", true) }
                        Button(enabled = !busy && !checkingLoader && hasFabric, onClick = {
                            scope.launch {
                                checkingLoader = true
                                loaderCheckText = "Installing official Fabric profile and libraries…"
                                try {
                                    val result = installFabricIntoProfile(p.id, root) { loaderCheckText = it }
                                    loaderCheckText = "Fabric installed • ${result.installedLibraries} libraries • launch metadata integrated (runtime test pending)"
                                } catch (e: Exception) {
                                    loaderCheckText = "Fabric install failed • ${e.message ?: "unknown error"}"
                                } finally { checkingLoader = false; refreshProfiles() }
                            }
                        }) { Text("INSTALL FABRIC") }
                        Button(enabled = !busy && !checkingLoader && hasForge, onClick = {
                            scope.launch {
                                checkingLoader = true
                                loaderCheckText = "Preparing official Forge installer…"
                                try {
                                    downloadForgeInstallerForProfile(p.id, root) { loaderCheckText = it }
                                    loaderCheckText = "Forge installer downloaded • execution still pending"
                                } catch (e: Exception) {
                                    loaderCheckText = "Forge download failed • ${e.message ?: "unknown error"}"
                                } finally { checkingLoader = false; refreshProfiles() }
                            }
                        }) { Text("DOWNLOAD FORGE") }
                        val forgeJava = detectJavaRuntime().executable
                        Button(enabled = !busy && !checkingLoader && hasForge && forgeJava != null, onClick = {
                            scope.launch {
                                checkingLoader = true
                                loaderCheckText = "Running official Forge installer in this profile…"
                                try {
                                    val result = executeForgeInstallerForProfile(p.id, root, forgeJava!!)
                                    loaderCheckText = "Forge profile generated • launch metadata integrated (runtime test pending)"
                                } catch (e: Exception) {
                                    loaderCheckText = "Forge install failed • ${e.message ?: "unknown error"}"
                                } finally { checkingLoader = false; refreshProfiles() }
                            }
                        }) { Text("RUN FORGE INSTALLER") }
                        Button(enabled = !busy && !checkingLoader, onClick = {
                            scope.launch {
                                checkingLoader = true
                                loaderCheckText = "Re-checking loader metadata…"
                                try {
                                    val checks = reverifyProfileLoaderInstall(p.id, root)
                                    loaderCheckText = if (checks.all { it.compatible }) "Re-verified • compatible"
                                        else "Re-verified • incompatible: " + checks.filterNot { it.compatible }.joinToString { it.detail }
                                } catch (e: Exception) {
                                    loaderCheckText = "Re-verification failed • ${e.message ?: "unknown error"}"
                                } finally { checkingLoader = false; refreshProfiles() }
                            }
                        }) { Text("RE-VERIFY") }
                        Button(enabled = !busy && active != p.id, onClick = {
                            scope.launch {
                                busy = true
                                error = null
                                try {
                                    platformWriteTextFile("$root/active-profile.txt", p.id)
                                    active = p.id
                                    status = "Selected ${p.name}. Desktop PLAY will use this profile when its Minecraft version matches."
                                } catch (e: Exception) {
                                    error = e.message ?: "Could not select profile."
                                } finally { busy = false }
                            }
                        }) { Text("SET ACTIVE") }
                        Button(enabled = !busy, onClick = {
                            renameTarget = p.id
                            renameValue = p.id
                            deleteTarget = ""
                        }) { Text("RENAME ID") }
                        Button(enabled = !busy, onClick = {
                            deleteTarget = if (deleteTarget == p.id) "" else p.id
                            renameTarget = ""
                        }) { Text(if (deleteTarget == p.id) "CANCEL" else "DELETE") }
                    }
                    if (renameTarget == p.id) {
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            OutlinedTextField(
                                value = renameValue,
                                onValueChange = { renameValue = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("New profile ID") }
                            )
                            Button(
                                enabled = !busy && profileIdPattern.matches(renameValue) && renameValue != p.id,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        error = null
                                        try {
                                            val destination = "$root/$renameValue"
                                            check(!platformDirectoryExists(destination)) { "That profile ID already exists." }
                                            platformRenameDirectory(p.directory, destination)
                                            val metadataPath = "$destination/.voxel-profile.json"
                                            val metadata = Json.parseToJsonElement(platformReadTextFile(metadataPath)).jsonObject.toMutableMap()
                                            metadata["profileId"] = JsonPrimitive(renameValue)
                                            platformWriteTextFile(metadataPath, JsonObject(metadata).toString())
                                            if (active == p.id) {
                                                platformWriteTextFile("$root/active-profile.txt", renameValue)
                                                active = renameValue
                                            }
                                            renameTarget = ""
                                            status = "Profile ID renamed successfully."
                                            refreshProfiles()
                                        } catch (e: Exception) {
                                            error = e.message ?: "Could not rename profile."
                                        } finally { busy = false }
                                    }
                                }
                            ) { Text("SAVE") }
                        }
                        Text("Use 1–64 letters, numbers, dots, underscores or hyphens.", color = Color(0xFF96918A), fontSize = 8.sp)
                    }
                    if (deleteTarget == p.id) {
                        Text("Delete '${p.name}' and all files inside this profile? This cannot be undone.", color = Color(0xFFE0B17C), fontSize = 9.sp)
                        Button(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                error = null
                                try {
                                    platformDeleteDirectory(p.directory)
                                    if (active == p.id) {
                                        platformWriteTextFile("$root/active-profile.txt", "")
                                        active = ""
                                    }
                                    deleteTarget = ""
                                    status = "Removed ${p.name}."
                                    refreshProfiles()
                                } catch (e: Exception) {
                                    error = e.message ?: "Could not delete profile."
                                } finally { busy = false }
                            }
                        }) { Text("CONFIRM DELETE") }
                    }
                }
            }
        }
        Text(
            "Active selection is saved locally and used by desktop PLAY. A profile must match the selected Minecraft version and have its declared loader installed. Android game launching is not available.",
            color = Color(0xFF96918A), fontSize = 9.sp
        )
    }
}
