package com.zennbu.voxellauncher

/** Store only OAuth refresh credentials here; never write tokens to launcher preferences or logs. */
expect suspend fun platformStoreAccountSecret(accountKey: String, secret: String)
expect suspend fun platformReadAccountSecret(accountKey: String): String?
expect suspend fun platformDeleteAccountSecret(accountKey: String)

/** Persist the rotating Microsoft refresh token under a non-identifying local account key. */
suspend fun saveMicrosoftRefreshToken(accountKey: String, token: MicrosoftTokenResult) {
    val refresh = token.refreshToken ?: error("Microsoft did not issue a refresh token.")
    platformStoreAccountSecret(accountKey, refresh)
}

/** Refreshes Microsoft credentials from the OS-protected vault and rotates the stored token. */
suspend fun refreshStoredMicrosoftToken(clientId: String, accountKey: String): MicrosoftTokenResult {
    val refresh = platformReadAccountSecret(accountKey) ?: error("No saved Microsoft account was found.")
    val result = refreshMicrosoftAccessToken(clientId, refresh)
    saveMicrosoftRefreshToken(accountKey, result)
    return result
}


/** Completes Xbox/XSTS/Minecraft entitlement checks, then saves the rotating Microsoft refresh token. */
suspend fun completeMicrosoftSignInAndStore(
    microsoftToken: MicrosoftTokenResult,
    accountKey: String
): MinecraftAccountSession {
    val session = exchangeMicrosoftTokenForMinecraftSession(
        microsoftAccessToken = microsoftToken.accessToken,
        microsoftRefreshToken = microsoftToken.refreshToken
    )
    saveMicrosoftRefreshToken(accountKey, microsoftToken)
    return session
}

/** Rebuilds a verified Minecraft Java session from the OS-protected Microsoft refresh token. */
suspend fun refreshStoredMinecraftSession(
    clientId: String,
    accountKey: String
): MinecraftAccountSession {
    val refreshed = refreshStoredMicrosoftToken(clientId, accountKey)
    return exchangeMicrosoftTokenForMinecraftSession(
        microsoftAccessToken = refreshed.accessToken,
        microsoftRefreshToken = refreshed.refreshToken
    )
}
