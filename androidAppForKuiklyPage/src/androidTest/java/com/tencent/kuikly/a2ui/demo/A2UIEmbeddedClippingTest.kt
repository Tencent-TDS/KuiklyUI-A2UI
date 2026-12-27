package com.tencent.kuikly.a2ui.demo

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class A2UIEmbeddedClippingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun descendants(view: View): List<View> = buildList {
        add(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) addAll(descendants(view.getChildAt(index)))
    }

    private fun text(view: View): String? = if (view is TextView) view.text.toString() else
        view.javaClass.methods.firstOrNull {
            (it.name == "getText" || it.name.startsWith("getText$")) && it.parameterCount == 0
        }?.invoke(view)?.toString()

    private fun awaitContent(activity: Activity, expected: String): List<View> {
        val deadline = SystemClock.uptimeMillis() + 10000
        var previous = emptyList<String>()
        var stable = 0
        while (SystemClock.uptimeMillis() < deadline) {
            var result = emptyList<View>()
            var hasContent = false
            var signature = emptyList<String>()
            instrumentation.runOnMainSync {
                result = descendants(activity.window.decorView)
                hasContent = result.any { text(it)?.contains(expected) == true && it.width > 0 }
                signature = result.map { "${it.javaClass.name}:${it.left}:${it.top}:${it.width}:${it.height}:${text(it)}" }
            }
            stable = if (hasContent && signature == previous) stable + 1 else 0
            if (stable >= 2) return result
            previous = signature
            SystemClock.sleep(50)
        }
        error("No stable embedded content for $expected")
    }

    private fun assertHorizontalBounds(activity: Activity, views: List<View>) {
        val tolerance = activity.resources.displayMetrics.density * 2
        var checked = 0
        instrumentation.runOnMainSync {
            for (view in views) {
                if (view.visibility != View.VISIBLE || view.width == 0) continue
                if (!view.javaClass.name.startsWith("com.tencent.kuikly") &&
                    !view.javaClass.name.contains("A2UINestedScrollHost")) continue
                val parent = view.parent as? ViewGroup ?: continue
                if (parent.width == 0) continue
                checked++
                assertTrue("${view.javaClass.name} text=${text(view)} bounds=${view.left}..${view.right} parent=${parent.javaClass.name} width=${parent.width}",
                    view.left >= -tolerance && view.right <= parent.width + tolerance)
            }
        }
        assertTrue("No Kuikly native frames checked", checked > 3)
    }

    private fun component(root: String, directory: String, expected: String) {
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, A2UIComponentTestActivity::class.java)
            .putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, root)
            .putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, directory)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val views = awaitContent(activity, expected)
            assertHorizontalBounds(activity, views)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun flightCitiesKeepHorizontalNaturalWidths() {
        val activity = instrumentation.startActivitySync(Intent(instrumentation.targetContext, A2UISurfaceDSLDemoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            val views = awaitContent(activity, "深圳")
            instrumentation.runOnMainSync {
                for (city in listOf("深圳", "北京")) {
                    val labels = views.filter { text(it) == city }
                    assertTrue("Missing $city", labels.isNotEmpty())
                    labels.forEach { label ->
                        assertTrue("Vertical city $city: ${label.width}x${label.height}", label.width > label.height)
                    }
                }
            }
            assertHorizontalBounds(activity, views)
        } finally {
            instrumentation.runOnMainSync { activity.finish() }
        }
    }

    @Test fun textExamplesHaveNoRightClipping() = component("a2ui_components", "text", "Long body text")
    @Test fun modalButtonsHaveNoRightClipping() = component("a2ui_components", "modal", "Open")
    @Test fun textFieldExamplesFitBeforeEditing() = component("a2ui_components", "textfield", "Your name")
    @Test fun sliderExamplesFitBeforeDragging() = component("a2ui_components", "slider", "Progress")
    @Test fun dateTimeExamplesFitBeforePicking() = component("a2ui_components", "datetimeinput", "Departure")
    @Test fun customPriceLabelHasNoRightClipping() = component("a2ui_custom_functions", "03_number_return", "折后价")
    @Test fun customViewHasNoRightClipping() = component("a2ui_custom_components", "02_my_view", "MyA2UIView")
}
