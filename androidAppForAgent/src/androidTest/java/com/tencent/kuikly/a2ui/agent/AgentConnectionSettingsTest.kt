package com.tencent.kuikly.a2ui.agent

import android.app.Application
import android.view.View
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.assertion.ViewAssertions.matches
import org.hamcrest.Matchers.startsWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.agent.data.AgentConnectionPresets
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AgentConnectionSettingsTest {
    @org.junit.After fun resetConnection() { clearExternalAgentTestConfig() }

    @Test fun defaultCloudRestoresAuthAndMigratesOldImplicitLocalWithoutNetwork() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("agent_connection", 0)
        prefs.edit().clear().putString("base", AgentConnectionPresets.LOCAL_URL).putString("session", "old-local-session").commit()
        val model = ChatViewModel(context.applicationContext as Application)
        try {
            assertEquals(BuildConfig.AGENT_BASE_URL, model.connection.baseUrl)
            assertEquals("Authorization", model.connection.headerName)
            assertTrue(model.connection.headerValue.startsWith("Bearer "))
            assertFalse(model.connection.headerValue.removePrefix("Bearer ").isBlank())
            assertFalse(prefs.contains("session"))
            assertEquals("cloud", prefs.getString("environment", null))
            assertFalse(prefs.all.values.any { it is String && it.contains(BuildConfig.AGENT_AUTH_TOKEN) })
        } finally { disableExternalAgentForTest() }
    }

    @Test fun presetsSwitchAndRememberLocalWithoutPersistingCloudCredentials() {
        disableExternalAgentForTest()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val prefs = context.getSharedPreferences("agent_connection", 0)
        ActivityScenario.launch(AIChatActivity::class.java).use { scenario ->
            lateinit var model: ChatViewModel
            scenario.onActivity { activity ->
                model = ViewModelProvider(activity)[ChatViewModel::class.java]
                model.foreground(false)
                activity.findViewById<View>(R.id.settings).performClick()
            }
            onView(withText("云端服务")).inRoot(isDialog()).perform(click())
            onView(withId(R.id.connection)).check(matches(withText(startsWith("云端服务 ·"))))
            onView(withId(R.id.connection)).perform(click())
            onView(withText("检查连接")).inRoot(isDialog()).check(matches(withText("检查连接")))
            onView(withText("关闭")).inRoot(isDialog()).perform(click())
            scenario.onActivity { activity ->
                assertEquals(BuildConfig.AGENT_BASE_URL, model.connection.baseUrl)
                assertEquals("Authorization", model.connection.headerName)
                activity.findViewById<View>(R.id.settings).performClick()
            }
            onView(withText("本地开发")).inRoot(isDialog()).perform(click())
            onView(withId(R.id.connection)).check(matches(withText(startsWith("本地连接 ·"))))
            scenario.onActivity { activity ->
                assertEquals(AgentConnectionPresets.LOCAL_URL, model.connection.baseUrl)
                assertTrue(model.connection.headerValue.isEmpty())
                assertEquals("local", prefs.getString("environment", null))
                val restored = ChatViewModel(context.applicationContext as Application)
                assertEquals(AgentConnectionPresets.LOCAL_URL, restored.connection.baseUrl)
                assertTrue(restored.connection.headerValue.isEmpty())
                activity.findViewById<View>(R.id.settings).performClick()
            }
            onView(withText("云端服务")).inRoot(isDialog()).perform(click())
            scenario.onActivity {
                assertEquals("cloud", prefs.getString("environment", null))
                assertEquals(BuildConfig.AGENT_BASE_URL, model.connection.baseUrl)
                assertFalse(prefs.all.values.any { it is String && it.contains(BuildConfig.AGENT_AUTH_TOKEN) })
            }
        }
        disableExternalAgentForTest()
    }
}
