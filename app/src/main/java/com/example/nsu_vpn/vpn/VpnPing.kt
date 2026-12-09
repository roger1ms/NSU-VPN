package com.example.nsu_vpn.vpn

import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

sealed interface PingResult {
    data object Running : PingResult
    data class Reply(val milliseconds: Int) : PingResult
    data object NoReply : PingResult
    data object Unavailable : PingResult
}

internal object VpnPing {
    private val address = Regex("""10\.9\.([1-9][0-9]{0,2})\.([1-9][0-9]{0,2})""")
    private val replyTime = Regex("""\btime[=<]\s*(\d+(?:\.\d+)?)\s*ms\b""")
    private val noReplies = Regex("""\b0 (?:packets )?received\b""")

    fun canPing(source: String, destination: String): Boolean {
        val network = subnetOctet(source) ?: return false
        return source != destination && subnetOctet(destination) == network
    }

    suspend fun measure(source: String, destination: String): PingResult {
        if (!canPing(source, destination)) return PingResult.Unavailable
        return withTimeoutOrNull(4_000) {
            runInterruptible(Dispatchers.IO) {
                try {
                    val process = ProcessBuilder(
                        "/system/bin/ping", "-c", "1", "-W", "2", "-w", "3", "-I", source, destination
                    ).redirectErrorStream(true).start()
                    try {
                        // One probe produces only a few lines, which fit in the process pipe.
                        val exitCode = process.waitFor()
                        val output = process.inputStream.bufferedReader().use { it.readText() }
                        parseResult(exitCode, output)
                    } finally {
                        process.destroy()
                    }
                } catch (_: IOException) {
                    PingResult.Unavailable
                } catch (_: SecurityException) {
                    PingResult.Unavailable
                }
            }
        } ?: PingResult.NoReply
    }

    internal fun parseResult(exitCode: Int, output: String): PingResult {
        val milliseconds = replyTime.find(output)?.groupValues?.get(1)?.toDoubleOrNull()
        return when {
            exitCode == 0 && milliseconds != null -> PingResult.Reply(milliseconds.roundToInt())
            noReplies.containsMatchIn(output) -> PingResult.NoReply
            else -> PingResult.Unavailable
        }
    }

    private fun subnetOctet(ip: String): Int? {
        val match = address.matchEntire(ip) ?: return null
        val network = match.groupValues[1].toInt()
        val host = match.groupValues[2].toInt()
        return network.takeIf { it in 1..255 && host in 2..254 }
    }
}
