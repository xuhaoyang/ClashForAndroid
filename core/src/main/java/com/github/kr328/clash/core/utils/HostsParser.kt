package com.github.kr328.clash.core.utils

import java.net.IDN
import java.net.InetAddress

/**
 * Parser for user supplied hosts entries.
 *
 * Supported syntax follows the system hosts file: one IP address followed by one
 * or more host names. Blank lines and comments (starting with `#`) are ignored.
 * The result is keyed by the normalized host name because mihomo's `hosts`
 * configuration maps domains to addresses.
 */
data class HostsParseResult(
    val hosts: Map<String, String>,
    val errors: List<String>,
) {
    val isValid: Boolean get() = errors.isEmpty()
}

object HostsParser {
    private val hostLabel = Regex("^[a-z0-9_](?:[a-z0-9_-]*[a-z0-9_])?$")
    private val ipv4 = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun parse(content: String): HostsParseResult {
        val hosts = linkedMapOf<String, String>()
        val errors = mutableListOf<String>()

        content.lineSequence().forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed

            val parts = line.split(Regex("\\s+"))
            if (parts.size < 2) {
                errors += "Line $lineNumber: expected an IP address followed by a host name"
                return@forEachIndexed
            }

            val address = parts.first().trim()
            if (!isIpAddress(address)) {
                errors += "Line $lineNumber: invalid IP address '$address'"
                return@forEachIndexed
            }

            for (rawHost in parts.drop(1)) {
                val host = normalizeHost(rawHost)
                if (host == null) {
                    errors += "Line $lineNumber: invalid host name '$rawHost'"
                    continue
                }
                hosts[host] = address
            }
        }

        return HostsParseResult(hosts, errors)
    }

    fun normalizeHost(rawHost: String): String? {
        val trimmed = rawHost.trim().trimEnd('.')
        if (trimmed.isEmpty()) return null
        val wildcard = trimmed.startsWith("*.")
        val name = if (wildcard) trimmed.substring(2) else trimmed
        val ascii = try {
            IDN.toASCII(name, IDN.ALLOW_UNASSIGNED).lowercase()
        } catch (_: Exception) {
            return null
        }
        if (ascii.isEmpty() || ascii.length > 253) return null
        val labels = ascii.split('.')
        if (labels.any { it.isEmpty() || it.length > 63 || !hostLabel.matches(it) }) return null
        if (!wildcard && isIpAddress(ascii)) return null
        return if (wildcard) "*.$ascii" else ascii
    }

    fun isIpAddress(value: String): Boolean {
        val candidate = value.substringBefore('%')
        val v4 = ipv4.matchEntire(candidate)
        if (v4 != null) {
            return v4.groupValues.drop(1).all { it.toIntOrNull() in 0..255 }
        }
        if (!candidate.contains(':')) return false
        if (!candidate.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' || it in ":.[]" }) {
            return false
        }
        return try {
            // The input is numeric/colon-only, so this performs parsing rather than DNS lookup.
            InetAddress.getByName(candidate) is java.net.Inet6Address
        } catch (_: Exception) {
            false
        }
    }
}
