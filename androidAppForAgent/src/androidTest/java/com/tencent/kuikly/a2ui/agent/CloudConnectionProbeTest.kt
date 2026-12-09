package com.tencent.kuikly.a2ui.agent

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.agent.data.AgentApiClient
import com.tencent.kuikly.a2ui.agent.data.AgentConnectionPresets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudConnectionProbeTest {
    @Test fun explicitlyRequestedPhoneReadonlyProbe() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("agent.probeCloud") == "true")
        val config = AgentConnectionPresets(BuildConfig.AGENT_BASE_URL, BuildConfig.AGENT_ROUTES, BuildConfig.AGENT_AUTH_TOKEN).cloud()
        config.validate(false)
        val client = AgentApiClient(config)
        try {
            val result = client.probeConnection()
            Log.i("A2UIConnection", "phone.readonly.probe ${result.text}")
            assertEquals(result.health.summary, 200, result.health.httpStatus)
            assertEquals(result.auth.summary, "TEST_SESSION_NOT_FOUND", result.auth.code)
        } finally { client.close() }
    }
}
