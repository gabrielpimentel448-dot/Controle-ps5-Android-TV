package com.gamepad.universal

import android.content.Intent
import android.net.Uri

data class ParsedPairUri(val hostPort: String, val tvNumber: String, val code: String)

object DeepLinkPairHelper {
    fun parse(intent: Intent?): ParsedPairUri? {
        val uri: Uri = intent?.data ?: return null
        if (!uri.scheme.equals("ps5pair", ignoreCase = true)) return null
        val ip = uri.getQueryParameter("ip")?.trim().orEmpty()
        if (ip.isEmpty()) return null
        val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 5000
        val tv = uri.getQueryParameter("tv")?.ifBlank { "TV-40" } ?: "TV-40"
        val code = uri.getQueryParameter("code")?.filter { it.isDigit() }.orEmpty()
        if (code.length != 6) return null
        return ParsedPairUri("$ip:$port", tv, code)
    }
}
