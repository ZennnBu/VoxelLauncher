package com.zennbu.voxellauncher

import kotlinx.serialization.json.*

data class ImportedModpackProfile(val name:String,val gameVersion:String,val loaders:List<String>,val directory:String,val installedFiles:Int)
expect suspend fun platformReadTextFile(path:String):String
expect suspend fun platformCopyDirectory(sourcePath:String,destinationPath:String)
expect suspend fun platformVerifyFileHash(path:String,algorithm:String,expectedHash:String):Boolean
expect suspend fun platformCreateDirectory(path:String)

private val mrpackJson=Json { ignoreUnknownKeys=true }
private fun safePackRelativePath(path:String):String {
    val normalized=path.replace('\\','/')
    require(normalized.isNotBlank() && !normalized.startsWith("/") && !normalized.contains(":") &&
        normalized.split('/').none { it==".." || it.isBlank() }) { "Unsafe path in Modrinth modpack: $path" }
    return normalized
}

/** Imports an official .mrpack into an isolated launcher profile. */
suspend fun importModrinthModpack(
    archivePath:String,profileId:String,profilesRoot:String,onProgress:(String)->Unit={}
):ImportedModpackProfile {
    require(profileId.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid profile name." }
    val staging="$profilesRoot/.staging-$profileId"
    val profile="$profilesRoot/$profileId"
    platformExtractZip(archivePath,staging)
    val manifest=mrpackJson.parseToJsonElement(platformReadTextFile("$staging/modrinth.index.json")).jsonObject
    require(manifest["formatVersion"]?.jsonPrimitive?.intOrNull==1) { "Unsupported Modrinth modpack format." }
    val name=manifest["name"]?.jsonPrimitive?.contentOrNull ?: profileId
    val dependencies=manifest["dependencies"]?.jsonObject ?: error("Modpack dependencies are missing.")
    val gameVersion=dependencies["minecraft"]?.jsonPrimitive?.contentOrNull ?: error("Minecraft version is missing.")
    val loaders=dependencies.filterKeys { it!="minecraft" }.mapNotNull { (key,value) ->
        value.jsonPrimitive.contentOrNull?.let { "$key:$it" }
    }
    platformCreateDirectory(profile)\n    val files=manifest["files"]?.jsonArray.orEmpty()
    var installed=0
    for ((index,item) in files.withIndex()) {
        val obj=item.jsonObject
        val path=safePackRelativePath(obj["path"]?.jsonPrimitive?.contentOrNull ?: error("File path missing."))
        val clientEnv=obj["env"]?.jsonObject?.get("client")?.jsonPrimitive?.contentOrNull
        if(clientEnv=="unsupported") continue
        val sha512=obj["hashes"]?.jsonObject?.get("sha512")?.jsonPrimitive?.contentOrNull
        val url=obj["downloads"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull
            ?: error("No download URL for $path")
        val size=obj["fileSize"]?.jsonPrimitive?.longOrNull
        onProgress("Downloading ${index+1}/${files.size}: $path")
        platformDownloadFile(url,"$profile/$path",null,size) { }
        if(!sha512.isNullOrBlank()) check(platformVerifyFileHash("$profile/$path","SHA-512",sha512)) {
            "SHA-512 verification failed for $path"
        }
        installed++
    }
    val overrides=safePackRelativePath(manifest["overrides"]?.jsonPrimitive?.contentOrNull ?: "overrides")
    platformCopyDirectory("$staging/$overrides",profile)
    onProgress("Applying overrides…")
    return ImportedModpackProfile(name,gameVersion,loaders,profile,installed)
}
