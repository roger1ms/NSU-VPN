package com.example.nsu_vpn.model



/** Принимает полную ссылку нашего приложения или скопированный секретный код. */
fun parseJoinToken(link: String): String? {
    val token = link.trim().removePrefix("nsuvpn://join/")
    return token.takeIf { Regex("[A-Za-z0-9_-]{43}").matches(it) }
}
