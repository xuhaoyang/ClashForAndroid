package com.github.kr328.clash.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesValidationTest {
    @Test
    fun acceptsTypicalClashConfigurations() {
        val config = """
            mixed-port: 7890
            proxies:
              - name: demo
                type: ss
                server: example.com
                port: 443
            rules:
              - MATCH,DIRECT
        """.trimIndent()

        assertTrue(ProfilesViewModel.isValidClashConfig(config))
    }

    @Test
    fun acceptsProviderBasedConfigurations() {
        assertTrue(
            ProfilesViewModel.isValidClashConfig(
                """
                proxy-providers:
                  demo:
                    type: http
                    url: https://example.com/sub.yaml
                rules:
                  - MATCH,DIRECT
                """.trimIndent()
            )
        )
    }

    @Test
    fun rejectsHtmlAndArbitraryText() {
        assertFalse(ProfilesViewModel.isValidClashConfig(""))
        assertFalse(ProfilesViewModel.isValidClashConfig("<html><body>blocked</body></html>"))
        assertFalse(ProfilesViewModel.isValidClashConfig("{\"error\": \"expired\"}"))
        assertFalse(ProfilesViewModel.isValidClashConfig("just some text: still invalid"))
    }
}
