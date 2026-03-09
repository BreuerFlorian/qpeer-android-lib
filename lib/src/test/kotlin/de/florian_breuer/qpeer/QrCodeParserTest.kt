package de.florian_breuer.qpeer

import de.florian_breuer.qpeer.api.QPeerException
import de.florian_breuer.qpeer.pairing.QrCodeParser
import org.junit.Assert.*
import org.junit.Test

class QrCodeParserTest {

    private val validPsk = "a1b2c3d4e5f6a7b8c9d0e1f2a3b4c5d6a7b8c9d0e1f2a3b4c5d6a7b8c9d0e1f2"
    private val futureExpiry = System.currentTimeMillis() + 300_000L

    @Test
    fun `parse valid v2 payload`() {
        val json = """
            {
                "v": 2,
                "psk": "$validPsk",
                "expiry": $futureExpiry,
                "bootstrap": ["/ip4/1.2.3.4/tcp/4001/p2p/12D3KooWTest"]
            }
        """.trimIndent()

        val payload = QrCodeParser.parse(json)
        assertEquals(2, payload.version)
        assertEquals(validPsk, payload.pskHex)
        assertEquals(futureExpiry, payload.expiry)
        assertEquals(1, payload.bootstrap.size)
    }

    @Test(expected = QPeerException.QrVersionUnsupported::class)
    fun `reject v1 payload`() {
        val json = """
            {
                "v": 1,
                "psk": "$validPsk",
                "expiry": $futureExpiry
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test(expected = QPeerException.QrExpired::class)
    fun `reject expired QR code`() {
        val json = """
            {
                "v": 2,
                "psk": "$validPsk",
                "expiry": ${System.currentTimeMillis() - 1000},
                "bootstrap": []
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test(expected = QPeerException.QrInvalid::class)
    fun `reject PSK with wrong length`() {
        val json = """
            {
                "v": 2,
                "psk": "abcdef",
                "expiry": $futureExpiry,
                "bootstrap": []
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test(expected = QPeerException.QrInvalid::class)
    fun `reject PSK with uppercase hex`() {
        val upperPsk = "A1B2C3D4E5F6A7B8C9D0E1F2A3B4C5D6A7B8C9D0E1F2A3B4C5D6A7B8C9D0E1F2"
        val json = """
            {
                "v": 2,
                "psk": "$upperPsk",
                "expiry": $futureExpiry,
                "bootstrap": []
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test(expected = QPeerException.QrVersionUnsupported::class)
    fun `reject unsupported version`() {
        val json = """
            {
                "v": 99,
                "psk": "$validPsk",
                "expiry": $futureExpiry,
                "bootstrap": []
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test(expected = QPeerException.QrInvalid::class)
    fun `reject malformed JSON`() {
        QrCodeParser.parse("not json at all")
    }

    @Test(expected = QPeerException.QrInvalid::class)
    fun `reject bootstrap without p2p component`() {
        val json = """
            {
                "v": 2,
                "psk": "$validPsk",
                "expiry": $futureExpiry,
                "bootstrap": ["/ip4/1.2.3.4/tcp/4001"]
            }
        """.trimIndent()

        QrCodeParser.parse(json)
    }

    @Test
    fun `parse payload with optional fields`() {
        val json = """
            {
                "v": 2,
                "psk": "$validPsk",
                "expiry": $futureExpiry,
                "bootstrap": ["/ip4/1.2.3.4/tcp/4001/p2p/12D3KooWTest"],
                "relay": "/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay",
                "desktop": "/ip4/10.0.0.1/tcp/4001/p2p/12D3KooWDesktop"
            }
        """.trimIndent()

        val payload = QrCodeParser.parse(json)
        assertEquals("/ip4/5.6.7.8/tcp/4002/p2p/12D3KooWRelay", payload.relay)
        assertEquals("/ip4/10.0.0.1/tcp/4001/p2p/12D3KooWDesktop", payload.desktop)
    }
}
