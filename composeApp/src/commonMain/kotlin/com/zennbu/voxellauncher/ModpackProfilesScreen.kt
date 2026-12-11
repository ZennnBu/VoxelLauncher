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

private data class ProfileEntry(val id:String,val name:String,val gameVersion:String,val loaders:List<String>,val installedFiles:Int,val directory:String)

@Composable
fun ModpackProfilesScreen(modifier:Modifier=Modifier) {
    val root="${defaultMinecraftDirectory()}/profiles"
    val scope= rememberCoroutineScope()
    var profiles by remember { mutableStateOf<List<ProfileEntry>>(emptyList()) }
    var active by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf("") }
    var renameValue by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Loading imported profiles…") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            busy=true; error=null
            try {
                platformCreateDirectory(root)
                active=runCatching { platformReadTextFile("$root/active-profile.txt").trim() }.getOrDefault("")
                profiles=platformListDirectories(root).mapNotNull { id ->
                    val path="$root/$id"
                    val meta=runCatching { Json.parseToJsonElement(platformReadTextFile("$path/.voxel-profile.json")).jsonObject }.getOrNull() ?: return@mapNotNull null
                    ProfileEntry(id,meta["name"]?.jsonPrimitive?.contentOrNull ?: id,
                        meta["gameVersion"]?.jsonPrimitive?.contentOrNull ?: "Unknown",
                        meta["loaders"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                        meta["installedFiles"]?.jsonPrimitive?.intOrNull ?: 0,path)
                }
                status="${profiles.size} imported profile(s) found."
            } catch(e:Exception) { error=e.message ?: "Could not load profiles."; status="Profile scan failed." }
            finally { busy=false }
        }
    }
    LaunchedEffect(Unit) { refresh() }
    Column(modifier.fillMaxSize().background(Color(0xFF141414),RoundedCornerShape(18.dp)).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Column { Text("MODPACK PROFILES",color=Color(0xFFD5A84F),fontSize=18.sp,fontWeight=FontWeight.Black); Text("Separate imported instances • Minecraft Java",color=Color(0xFF96918A),fontSize=10.sp) }
            Button(enabled=!busy,onClick={refresh()}) { Text("REFRESH") }
        }
        Text(status,color=Color(0xFFB7A47D),fontSize=10.sp)
        error?.let { Text(it,color=Color(0xFFE09A83),fontSize=10.sp) }
        if(profiles.isEmpty() && !busy) Text("No imported profiles yet. Install a Modrinth .mrpack from Modpacks.",color=Color(0xFF96918A),fontSize=11.sp)
        LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(profiles,key={it.id}) { p ->
                Column(Modifier.fillMaxWidth().background(Color(0xFF1B1A18),RoundedCornerShape(10.dp)).padding(12.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name,color=Color(0xFFF4F1EA),fontSize=13.sp,fontWeight=FontWeight.Bold)
                            Text("${p.gameVersion} • ${p.loaders.joinToString().ifBlank { "Vanilla" }} • ${p.installedFiles} files",color=Color(0xFF96918A),fontSize=9.sp)
                            Text(p.id,color=Color(0xFF77716A),fontSize=8.sp)
                        }
                        Text(if(active==p.id) "ACTIVE" else "PROFILE",color=if(active==p.id) Color(0xFFD5A84F) else Color(0xFF96918A),fontSize=9.sp)
                    }
                    Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        Button(enabled=!busy && active!=p.id,onClick={
                            scope.launch { busy=true; runCatching { platformWriteTextFile("$root/active-profile.txt",p.id); active=p.id; status="Selected ${p.name}. Launch integration is pending." }.onFailure { error=it.message }; busy=false }
                        }) { Text("SET ACTIVE") }
                        Button(enabled=!busy,onClick={renameTarget=p.id;renameValue=p.id}) { Text("RENAME") }
                        Button(enabled=!busy,onClick={
                            scope.launch {
                                busy=true
                                runCatching {
                                    platformDeleteDirectory(p.directory)
                                    if(active==p.id) { active=""; platformWriteTextFile("$root/active-profile.txt","") }
                                    status="Removed ${p.name}."
                                    refresh()
                                }.onFailure { error=it.message }
                                busy=false
                            }
                        }) { Text("DELETE") }
                    }
                    if(renameTarget==p.id) Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(value=renameValue,onValueChange={renameValue=it},modifier=Modifier.weight(1f),singleLine=true,label={Text("New profile ID")})
                        Button(enabled=!busy && renameValue.matches(Regex("[A-Za-z0-9._-]+")) && renameValue!=p.id,onClick={
                            scope.launch {
                                busy=true
                                runCatching {
                                    val dest="$root/$renameValue"
                                    check(!platformDirectoryExists(dest)) { "That profile ID already exists." }
                                    platformRenameDirectory(p.directory,dest)
                                    val obj=Json.parseToJsonElement(platformReadTextFile("$dest/.voxel-profile.json")).jsonObject.toMutableMap()
                                    obj["profileId"]=JsonPrimitive(renameValue)
                                    platformWriteTextFile("$dest/.voxel-profile.json",JsonObject(obj).toString())
                                    if(active==p.id) { active=renameValue; platformWriteTextFile("$root/active-profile.txt",renameValue) }
                                    renameTarget=""
                                    status="Profile renamed."
                                    refresh()
                                }.onFailure { error=it.message }
                                busy=false
                            }
                        }) { Text("SAVE") }
                    }
                }
            }
        }
        Text("Active profile selection is saved locally. Imported-profile launching still needs loader and account/runtime integration.",color=Color(0xFF96918A),fontSize=9.sp)
    }
}
