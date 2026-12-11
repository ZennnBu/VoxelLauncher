package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.json.*

data class MinecraftAccountSession(
    val username: String,
    val uuid: String,
    val accessToken: String,
    val refreshToken: String?,
    val expiresInSeconds: Long,
    val userHash: String
)

private val accountExchangeJson = Json { ignoreUnknownKeys = true }

private suspend fun io.ktor.client.statement.HttpResponse.requireJsonSuccess(stage: String): JsonObject {
    val body = bodyAsText()
    val parsed = runCatching { accountExchangeJson.parseToJsonElement(body).jsonObject }.getOrNull()
    if (status.value !in 200..299) {
        val message = parsed?.get("errorMessage")?.jsonPrimitive?.contentOrNull
            ?: parsed?.get("error_description")?.jsonPrimitive?.contentOrNull
            ?: parsed?.get("error")?.jsonPrimitive?.contentOrNull
            ?: "HTTP ${status.value}"
        error("$stage failed: $message")
    }
    return parsed ?: error("$stage returned invalid JSON.")
}

/**
 * Completes Microsoft's official Xbox Live -> XSTS -> Minecraft Services flow.
 * A successful token exchange is not sufficient by itself: ownership and a
 * Minecraft Java profile are verified before returning a launch session.
 */
suspend fun exchangeMicrosoftTokenForMinecraftSession(
    microsoftAccessToken: String,
    microsoftRefreshToken: String? = null
): MinecraftAccountSession {
    require(microsoftAccessToken.isNotBlank()) { "Microsoft access token is missing." }
    val http = HttpClient(CIO)
    try {
        val xblResponse = http.post("https://user.auth.xboxlive.com/user/authenticate") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("Properties", buildJsonObject {
                    put("AuthMethod", "RPS")
                    put("SiteName", "user.auth.xboxlive.com")
                    put("RpsTicket", "d=$microsoftAccessToken")
                })
                put("RelyingParty", "http://auth.xboxlive.com")
                put("TokenType", "JWT")
            }.toString())
        }.requireJsonSuccess("Xbox Live authentication")
        val xblToken = xblResponse["Token"]?.jsonPrimitive?.contentOrNull
            ?: error("Xbox Live did not return a user token.")
        val xui = xblResponse["DisplayClaims"]?.jsonObject?.get("xui")?.jsonArray
            ?.firstOrNull()?.jsonObject ?: error("Xbox Live user identity is missing.")
        val userHash = xui["uhs"]?.jsonPrimitive?.contentOrNull
            ?: error("Xbox Live user hash is missing.")

        val xstsResponse = http.post("https://xsts.auth.xboxlive.com/xsts/authorize") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject {
                put("Properties", buildJsonObject {
                    put("SandboxId", "RETAIL")
                    put("UserTokens", buildJsonArray { add(JsonPrimitive(xblToken)) })
                })
                put("RelyingParty", "rp://api.minecraftservices.com/")
                put("TokenType", "JWT")
            }.toString())
        }.requireJsonSuccess("Xbox security token authorization")
        val xstsToken = xstsResponse["Token"]?.jsonPrimitive?.contentOrNull
            ?: error("Xbox security token was not returned.")
        val identityToken = "XBL3.0 x=$userHash;$xstsToken"

        val minecraftResponse = http.post("https://api.minecraftservices.com/authentication/login_with_xbox") {
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("identityToken", identityToken) }.toString())
        }.requireJsonSuccess("Minecraft Services login")
        val minecraftToken = minecraftResponse["access_token"]?.jsonPrimitive?.contentOrNull
            ?: error("Minecraft Services did not return an access token.")
        val expires = minecraftResponse["expires_in"]?.jsonPrimitive?.longOrNull ?: 0L
        require(expires > 0L) { "Minecraft Services returned an invalid token lifetime." }

        val entitlementResponse = http.get("https://api.minecraftservices.com/entitlements/mcstore") {
            header("Authorization", "Bearer $minecraftToken")
        }.requireJsonSuccess("Minecraft Java ownership verification")
        val ownsJava = entitlementResponse["items"]?.jsonArray.orEmpty().any { item ->
            val name = item.jsonObject["name"]?.jsonPrimitive?.contentOrNull
            name == "game_minecraft" || name == "product_minecraft"
        }
        require(ownsJava) {
            "This Microsoft account has no Minecraft Java entitlement. Purchase/ownership is required to play."
        }

        val profileResponse = http.get("https://api.minecraftservices.com/minecraft/profile") {
            header("Authorization", "Bearer $minecraftToken")
        }.requireJsonSuccess("Minecraft profile lookup")
        val username = profileResponse["name"]?.jsonPrimitive?.contentOrNull
            ?: error("Minecraft Java profile name is missing.")
        val uuid = profileResponse["id"]?.jsonPrimitive?.contentOrNull
            ?: error("Minecraft Java profile UUID is missing.")
        require(uuid.matches(Regex("[0-9a-fA-F]{32}"))) { "Minecraft profile UUID is invalid." }

        return MinecraftAccountSession(
            username = username,
            uuid = uuid,
            accessToken = minecraftToken,
            refreshToken = microsoftRefreshToken,
            expiresInSeconds = expires,
            userHash = userHash
        )
    } finally {
        http.close()
    }
}
