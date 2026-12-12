package com.example.autoiprotator

import com.example.autoiprotator.data.ConnectionStateManager
import com.example.autoiprotator.data.CredentialManager
import com.example.autoiprotator.data.OpenVpnConfigManager
import com.example.autoiprotator.model.formatBytesPerSec
import com.example.autoiprotator.model.formatTotalUsage
import com.example.autoiprotator.vpn.WireGuardConfigParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnParsersAndFormattersTest {

    @Test
    fun parseCredentialsText_handlesDashAndLineFormats() {
        val dashFormat = """
            username-vpnbook
            password-testPass99
        """.trimIndent()
        val parsedDash = CredentialManager.parseCredentialsText(dashFormat)
        assertNotNull(parsedDash)
        assertEquals("vpnbook", parsedDash?.first)
        assertEquals("testPass99", parsedDash?.second)

        val twoLine = "alice\ns3cr3t!"
        val parsedLines = CredentialManager.parseCredentialsText(twoLine)
        assertNotNull(parsedLines)
        assertEquals("alice", parsedLines?.first)
        assertEquals("s3cr3t!", parsedLines?.second)
    }

    @Test
    fun parseOvpnProfile_extractsRemoteProtoAuthAndCertPresence() {
        val sample = """
            client
            dev tun
            proto tcp
            remote 198.51.100.10 443
            cipher AES-128-CBC
            auth SHA1
            auth-user-pass
            <ca>
            -----BEGIN CERTIFICATE-----
            MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA
            -----END CERTIFICATE-----
            </ca>
        """.trimIndent()

        val parsed = OpenVpnConfigManager.parseOvpnProfile(
            id = "bundled_vpnbook-de20-tcp443.ovpn",
            fileName = "vpnbook-de20-tcp443.ovpn",
            rawConfig = sample,
            isBundled = true,
            isSelected = false
        )

        assertNull(parsed.parseError)
        assertEquals("DE", parsed.countryCode)
        assertEquals("198.51.100.10", parsed.remoteHost)
        assertEquals(443, parsed.remotePort)
        assertEquals("TCP", parsed.proto)
        assertTrue(parsed.requiresAuth)
        assertTrue(parsed.hasCaCert)
        assertFalse(parsed.hasClientCert)
    }

    @Test
    fun wireGuardParser_validatesEndpointAndKeys() {
        val clientKp = com.wireguard.crypto.KeyPair()
        val peerKp = com.wireguard.crypto.KeyPair()
        val sampleConf = """
            [Interface]
            PrivateKey = ${clientKp.privateKey.toBase64()}
            Address = 10.66.66.2/32
            DNS = 1.1.1.1

            [Peer]
            PublicKey = ${peerKp.publicKey.toBase64()}
            Endpoint = 203.0.113.5:51820
            AllowedIPs = 0.0.0.0/0, ::/0
            PersistentKeepalive = 25
        """.trimIndent()

        val result = WireGuardConfigParser.parse(sampleConf)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("203.0.113.5:51820", parsed.endpoint)
        assertEquals(25L, parsed.persistentKeepalive)
    }

    @Test
    fun trafficFormatters_matchExpectedUnits() {
        assertEquals("0 B/s", formatBytesPerSec(0L))
        assertEquals("512 B/s", formatBytesPerSec(512L))
        assertEquals("2.0 KB/s", formatBytesPerSec(2048L))
        assertEquals("0 MB", formatTotalUsage(0L))
        assertEquals("1.5 MB", formatTotalUsage((1.5 * 1024.0 * 1024.0).toLong()))
    }

    @Test
    fun logSanitizer_redactsSensitiveFields() {
        val raw = "Auth error password=mySuperSecret123 privateKey: abcdef12345"
        val clean = ConnectionStateManager.sanitizeLogMessage(raw)
        assertFalse(clean.contains("mySuperSecret123"))
        assertFalse(clean.contains("abcdef12345"))
        assertTrue(clean.contains("[REDACTED]"))
    }
}
