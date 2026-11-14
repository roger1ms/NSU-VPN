package com.example.nsu_vpn

import com.example.nsu_vpn.model.parseJoinToken

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InvitationLinkTest {
    private val token = "a".repeat(41) + "-_"

    @Test fun acceptsApplicationLinkAndSecretCode() {
        assertEquals(token, parseJoinToken("nsuvpn://join/$token"))
        assertEquals(token, parseJoinToken("  $token  "))
    }

    @Test fun rejectsNumericIdsAndOtherUrls() {
        listOf("", "3", "nsuvpn://join/3", "https://example.com/$token",
            "other://join/$token", "nsuvpn://join/$token/extra", "nsuvpn://join/$token?x=1")
            .forEach { assertNull(parseJoinToken(it)) }
    }
}
