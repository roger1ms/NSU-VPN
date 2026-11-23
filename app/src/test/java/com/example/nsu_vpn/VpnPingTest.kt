package com.example.nsu_vpn

import com.example.nsu_vpn.vpn.PingResult
import com.example.nsu_vpn.vpn.VpnPing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnPingTest {
    @Test
    fun allowsOnlyOtherDevicesInTheSameVpnSubnet() {
        val source = "10.9.3.2"
        assertTrue(VpnPing.canPing(source, "10.9.3.254"))
        for (destination in listOf(source, "10.9.4.3", "10.9.3.255", "10.9.3.1", "8.8.8.8", "-f")) {
            assertFalse(destination, VpnPing.canPing(source, destination))
        }
    }

    @Test
    fun usesTheIcmpRoundTripTimeFromTheReply() {
        val reply = "64 bytes from 10.9.3.3: icmp_seq=1 ttl=63 time=27 ms"
        assertEquals(PingResult.Reply(27), VpnPing.parseResult(0, reply))
    }

    @Test
    fun differentiatesNoResponseFromACommandFailure() {
        assertEquals(PingResult.NoReply, VpnPing.parseResult(1, "1 packets transmitted, 0 received, 100% packet loss"))
        assertEquals(PingResult.Unavailable, VpnPing.parseResult(1, "ping: bind: Permission denied"))
    }
}
