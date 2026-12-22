package com.hongguo.account.protocol

enum class AccountCredentialSource { WEBSITE, APP }

internal val APP_DEVICE_COOKIE_NAMES = listOf("install_id", "ttreq", "store-region", "store-region-src")

internal object AccountCredentialsParser {
    fun parseHeader(value: String) = AccountCredentials(value)
}
