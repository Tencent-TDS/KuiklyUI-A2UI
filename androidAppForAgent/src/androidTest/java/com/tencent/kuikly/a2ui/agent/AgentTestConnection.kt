package com.tencent.kuikly.a2ui.agent

import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.agent.data.AgentConnectionPresets

internal fun disableExternalAgentForTest() {
    InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("agent_connection", 0).edit()
        .clear().putString("base", "disabled-for-test").putString("routes", AgentConnectionPresets.standardRoutes())
        .putString("environment", "custom").commit()
}

internal fun clearExternalAgentTestConfig() {
    InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("agent_connection", 0)
        .edit().clear().commit()
}
