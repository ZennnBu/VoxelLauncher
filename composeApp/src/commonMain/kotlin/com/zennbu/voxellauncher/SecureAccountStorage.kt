package com.zennbu.voxellauncher

/** Store only OAuth refresh credentials here; never write tokens to launcher preferences or logs. */
expect suspend fun platformStoreAccountSecret(accountKey: String, secret: String)
expect suspend fun platformReadAccountSecret(accountKey: String): String?
expect suspend fun platformDeleteAccountSecret(accountKey: String)
