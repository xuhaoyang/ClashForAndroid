package com.github.kr328.clash.core.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostsParserTest {
    @Test
    fun parsesAllHostNamesOnALineAndNormalizesCase() {
        val result = HostsParser.parse(
            """
            # comment
            1.2.3.4 Example.COM api.example.com # inline comment
            """.trimIndent()
        )

        assertTrue(result.isValid)
        assertEquals(
            mapOf("example.com" to "1.2.3.4", "api.example.com" to "1.2.3.4"),
            result.hosts
        )
    }

    @Test
    fun acceptsIpv6AndWildcardHost() {
        val result = HostsParser.parse("2001:db8::1 *.Example.org")

        assertTrue(result.errors.toString(), result.isValid)
        assertEquals("2001:db8::1", result.hosts["*.example.org"])
    }

    @Test
    fun reportsBadLinesWithoutDiscardingGoodLines() {
        val result = HostsParser.parse(
            """
            not-an-ip example.com
            1.2.3.4 bad!
            5.6.7.8 good.example.com
            only-one-token
            """.trimIndent()
        )

        assertFalse(result.isValid)
        assertEquals(3, result.errors.size)
        assertEquals(mapOf("good.example.com" to "5.6.7.8"), result.hosts)
    }

    @Test
    fun repeatedHostUsesLastAddress() {
        val result = HostsParser.parse(
            """
            1.1.1.1 example.com
            2.2.2.2 EXAMPLE.COM
            """.trimIndent()
        )

        assertTrue(result.isValid)
        assertEquals("2.2.2.2", result.hosts["example.com"])
    }

    @Test
    fun rejectsOutOfRangeIpv4Address() {
        assertFalse(HostsParser.isIpAddress("256.1.1.1"))
        assertTrue(HostsParser.isIpAddress("255.255.255.255"))
        assertFalse(HostsParser.isIpAddress("example.com"))
    }
}
