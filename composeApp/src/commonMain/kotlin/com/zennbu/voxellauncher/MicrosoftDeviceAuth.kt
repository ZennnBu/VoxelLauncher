package com.zennbu.voxellauncher

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*

data class MicrosoftDeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
    val message: String
)

data class MicrosoftTokenResult(
    val accessToken: String,
    val refreshToken: String?,
    val expiresInSeconds: Long,
    val tokenType: String
)

private val microsoftAuthJson = Json { ignoreUnknownKeys = true }
private const val MICROSOFT_CONSUMERS_AUTH =
    "https://login.microsoftonline.com/consumers/oauth2/v2.0"

private fun JsonObject.requiredString(key: String): String =
    this[key]?.jsonPrimitive?.contentOrNull ?: error("Microsoft response missing $key")

/**
 * Starts Microsoft's official device-code flow.
 * Supply an OAuth application Client ID registered by the launcher developer.
 * Never put a client secret in this public client application.
 */
suspend fun requestMicrosoftDeviceCode(clientId: String): MicrosoftDeviceCode {
    require(clientId.isNotBlank()) { "Configure the Microsoft OAuth Client ID first." }
    val http = HttpClient(CIO)
    return try {
        val response = http.submitForm(
            url = "$MICROSOFT_CONSUMERS_AUTH/devicecode",
            formParameters = Parameters.build {
                append("client_id", clientId)
                append("scope", "XboxLive.signin offline_access")
            }
        )
        val root = microsoftAuthJson.parseToJsonElement(response.bodyAsText()).jsonObject
        if (response.status.value !in 200..299) {
            error(root["error_description"]?.jsonPrimitive?.contentOrNull ?: "Microsoft device-code request failed.")
        }
        MicrosoftDeviceCode(
            deviceCode = root.requiredString("device_code"),
            userCode = root.requiredString("user_code"),
            verificationUri = root["verification_uri"]?.jsonPrimitive?.contentOrNull
                ?: "https://microsoft.com/devicelogin",
            expiresInSeconds = root["expires_in"]?.jsonPrimitive?.longOrNull ?: 900L,
            intervalSeconds = root["interval"]?.jsonPrimitive?.longOrNull ?: 5L,
            message = root["message"]?.jsonPrimitive?.contentOrNull ?: "Open the verification page and enter the displayed code."
        )
    } finally {
        http.close()
    }
}

/**
 * Polls Microsoft's token endpoint until approval, expiry, or cancellation.
 * The returned Microsoft access token is NOT yet a Minecraft session.
 */
suspend fun pollMicrosoftDeviceCode(
    clientId: String,
    deviceCode: MicrosoftDeviceCode,
    onWaiting: (String) -> Unit = {}
): MicrosoftTokenResult {
    require(clientId.isNotBlank()) { "Configure the Microsoft OAuth Client ID first." }
    val http = HttpClient(CIO)
    val startedAt = kotlin.time.TimeSource.Monotonic.markNow()
    var interval = deviceCode.intervalSeconds.coerceAtLeast(1L)
    return try {
        while (startedAt.elapsedNow().inWholeSeconds < deviceCode.expiresInSeconds) {
            delay(interval * 1000L)
            val response = http.submitForm(
                url = "$MICROSOFT_CONSUMERS_AUTH/token",
                formParameters = Parameters.build {
                    append("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
                    append("client_id", clientId)
                    append("device_code", deviceCode.deviceCode)
                }
            )
            val root = microsoftAuthJson.parseToJsonElement(response.bodyAsText()).jsonObject
            if (response.status.value in 200..299) {
                return MicrosoftTokenResult(
                    accessToken = root.requiredString("access_token"),
                    refreshToken = root["refresh_token"]?.jsonPrimitive?.contentOrNull,
                    expiresInSeconds = root["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L,
                    tokenType = root["token_type"]?.jsonPrimitive?.contentOrNull ?: "Bearer"
                )
            }
            when (root["error"]?.jsonPrimitive?.contentOrNull) {
                "authorization_pending" -> onWaiting("Waiting for Microsoft account approval…")
                "slow_down" -> {
                    interval += 5L
                    onWaiting("Microsoft requested slower polling…")
                }
                "authorization_declined" -> error("Microsoft sign-in was declined.")
                "expired_token" -> error("The Microsoft device code expired. Start sign-in again.")
                else -> error(root["error_description"]?.jsonPrimitive?.contentOrNull ?: "Microsoft sign-in failed.")
            }
        }
        error("The Microsoft device code expired. Start sign-in again.")
    } finally {
        http.close()
    }
}


/** Refreshes Microsoft OAuth credentials without storing secrets in source or preferences. */
suspend fun refreshMicrosoftAccessToken(clientId: String, refreshToken: String): MicrosoftTokenResult {
    require(clientId.isNotBlank()) { "Configure the Microsoft OAuth Client ID first." }
    require(refreshToken.isNotBlank()) { "Microsoft refresh token is missing." }
    val http = HttpClient(CIO)
    return try {
        val response = http.submitForm(
            url = "$MICROSOFT_CONSUMERS_AUTH/token",
            formParameters = Parameters.build {
                append("client_id", clientId)
                append("grant_type", "refresh_token")
                append("refresh_token", refreshToken)
                append("scope", "XboxLive.signin offline_access")
            }
        )
        val body = microsoftAuthJson.parseToJsonElement(response.bodyAsText()).jsonObject
        if (response.status.value !in 200..299) {
            error(body["error_description"]?.jsonPrimitive?.contentOrNull ?: "Microsoft token refresh failed.")
        }
        MicrosoftTokenResult(
            accessToken = body.requiredString("access_token"),
            refreshToken = body["refresh_token"]?.jsonPrimitive?.contentOrNull ?: refreshToken,
            expiresInSeconds = body["expires_in"]?.jsonPrimitive?.longOrNull ?: 3600L,
            tokenType = body["token_type"]?.jsonPrimitive?.contentOrNull ?: "Bearer"
        )
    } finally {
        http.close()
    }
}
