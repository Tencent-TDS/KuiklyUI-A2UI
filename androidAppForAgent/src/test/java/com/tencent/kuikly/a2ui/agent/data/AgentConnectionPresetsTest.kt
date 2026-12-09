package com.tencent.kuikly.a2ui.agent.data

import org.junit.Assert.*
import org.junit.Test

class AgentConnectionPresetsTest {
    private val cloudUrl = "https://cloud.example.com"
    private val presets = AgentConnectionPresets(cloudUrl, AgentConnectionPresets.standardRoutes(), "synthetic-test-token")

    @Test fun firstLaunchUsesCloudWithBearerAuth() {
        val config = presets.restore(null, null, null)
        config.validate(false)
        assertEquals(cloudUrl, config.baseUrl)
        assertEquals("Authorization", config.headerName)
        assertEquals("Bearer synthetic-test-token", config.headerValue)
        assertEquals("$cloudUrl/v1/sessions", config.url("sessions"))
    }

    @Test fun oldImplicitLocalDefaultMigratesButExplicitLocalChoicePersists() {
        assertEquals(cloudUrl, presets.restore(AgentConnectionPresets.LOCAL_URL, "{}", null).baseUrl)
        val local = presets.restore(AgentConnectionPresets.LOCAL_URL, "{}", "local")
        local.validate(true)
        assertEquals(AgentConnectionPresets.LOCAL_URL, local.baseUrl)
        assertEquals("", local.headerName)
        assertEquals("", local.headerValue)
        assertEquals("local", presets.environment(local))
    }

    @Test fun cloudChoiceRestoresAuthWithoutPersistedHeaders() {
        val selected = presets.cloud()
        val restored = presets.restore(selected.baseUrl, selected.routesJson, presets.environment(selected))
        assertEquals(selected, restored)
    }

    @Test fun customHostsAndPathsNeverReceiveDefaultCredential() {
        listOf("https://cloud.example.com.attacker.invalid", "https://other.example.com", "http://cloud.example.com",
            "https://cloud.example.com/another-api", AgentConnectionPresets.LOCAL_URL).forEach { url ->
            val config = presets.authorize(AgentConnection(url, AgentConnectionPresets.standardRoutes()))
            assertEquals("", config.headerValue)
        }
        assertEquals("Bearer synthetic-test-token", presets.authorize(AgentConnection("https://cloud.example.com/",
            AgentConnectionPresets.standardRoutes())).headerValue)
    }

    @Test fun explicitHeaderIsNotOverwrittenAndBearerIsNotDuplicated() {
        val custom = AgentConnection(cloudUrl, "{}", "Authorization", "Bearer custom-test-token")
        assertEquals(custom, presets.authorize(custom))
        assertEquals("Bearer synthetic-test-token", AgentConnectionPresets(cloudUrl, "{}", "Bearer synthetic-test-token").cloud().headerValue)
        assertEquals("", AgentConnectionPresets(cloudUrl, "{}", "").cloud().headerValue)
    }

    @Test fun connectionStringCannotExposeHeaderValue() {
        val config = presets.cloud()
        assertFalse(config.toString().contains("synthetic-test-token"))
        assertTrue(config.toString().contains("redacted"))
    }
}
