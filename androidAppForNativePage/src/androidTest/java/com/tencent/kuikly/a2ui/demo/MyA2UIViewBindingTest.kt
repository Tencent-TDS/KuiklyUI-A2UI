package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceView
import com.tencent.kuikly.a2ui.render.android.A2UISurfaceViewListener
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyA2UIViewBindingTest {
    @Test fun nativeInputsWriteFiveTypesAndMirrorModelChanges() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, "a2ui_custom_components")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "02_my_view")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, "MyA2UIView")
        }
        ActivityScenario.launch<A2UIComponentTestActivity>(intent).use { scenario ->
            val model = AtomicReference<JSONObject>()
            var surface: A2UISurfaceView? = null
            var editor: MyA2UIView? = null
            var mirror: MyA2UIView? = null
            await(scenario) { activity ->
                val candidate = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>()
                    .singleOrNull { view -> descendants(view).filterIsInstance<MyA2UIView>().count() == 2 &&
                        texts(view).any { it.startsWith("原生编辑 ·") } } ?: return@await false
                val views = descendants(candidate).filterIsInstance<MyA2UIView>().toList()
                editor = views.singleOrNull { texts(it).any { text -> text.startsWith("原生编辑 ·") } }
                mirror = views.singleOrNull { texts(it).contains("实时模型镜像 · 只读") }
                surface = candidate
                editor != null && mirror != null && editor!!.height > 0
            }
            scenario.onActivity {
                surface!!.setListener(object : A2UISurfaceViewListener {
                    override fun onDataModelChanged(dataModelJson: String, changedKey: String) { model.set(JSONObject(dataModelJson)) }
                })
                descendants(editor!!).filterIsInstance<EditText>().first().setText("Typed on native Android")
            }
            await(scenario) { model.get()?.optJSONObject("form")?.optString("text") == "Typed on native Android" &&
                texts(mirror!!).any { it.contains("Typed on native Android") } &&
                texts(editor!!).any { it.startsWith("textPreview") && it.contains("Typed on native Android") } }
            scenario.onActivity {
                val inputs = descendants(editor!!).filterIsInstance<EditText>().toList()
                inputs[1].setText("9.25")
                click(editor!!, "应用数字")
                descendants(editor!!).filterIsInstance<Switch>().single().isChecked = false
                descendants(editor!!).filterIsInstance<CheckBox>().forEach { it.isChecked = false }
                inputs[2].setText("\"true\"")
                click(editor!!, "应用 JSON")
            }
            await(scenario) {
                val form = model.get()?.optJSONObject("form") ?: return@await false
                form.optDouble("count") == 9.25 && !form.optBoolean("enabled") &&
                    form.optJSONArray("labels")?.length() == 0 && form.opt("payload") == "true" &&
                    texts(mirror!!).any { text -> text.contains("payload = \"true\"") }
            }
            scenario.onActivity {
                descendants(editor!!).filterIsInstance<EditText>().last().setText("true")
                click(editor!!, "应用 JSON")
            }
            await(scenario) { model.get()?.optJSONObject("form")?.opt("payload") == true &&
                texts(mirror!!).any { it.contains("payload = true") } }
            scenario.onActivity {
                descendants(editor!!).filterIsInstance<EditText>().last().setText("{invalid JSON}")
                click(editor!!, "应用 JSON")
            }
            scenario.onActivity {
                assertEquals(true, model.get().getJSONObject("form").get("payload"))
                assertTrue(texts(editor!!).any { it.contains("无效 JSON") })
                descendants(editor!!).filterIsInstance<EditText>().last().setText("null")
                click(editor!!, "应用 JSON")
            }
            await(scenario) { model.get()?.optJSONObject("form")?.has("payload") == false &&
                texts(mirror!!).any { it.contains("payload = null") } }
            scenario.onActivity {
                surface!!.writeStream("{\"version\":\"1.0\",\"updateDataModel\":{\"surfaceId\":\"cc-my-typed\",\"path\":\"/form/text\",\"value\":\"Model to native\"}}")
            }
            await(scenario) { descendants(editor!!).filterIsInstance<EditText>().first().text.toString() == "Model to native" &&
                texts(mirror!!).any { it.contains("Model to native") } }
        }
    }

    private fun click(root: View, title: String) {
        assertTrue(descendants(root).filterIsInstance<Button>().single { it.text.toString() == title }.performClick())
    }

    private fun await(scenario: ActivityScenario<A2UIComponentTestActivity>, predicate: (A2UIComponentTestActivity) -> Boolean) {
        var ready = false
        repeat(100) {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { ready = predicate(it) }
            if (ready) return
            Thread.sleep(100)
        }
        var details = ""
        scenario.onActivity { activity ->
            details = descendants(activity.window.decorView).filterIsInstance<A2UISurfaceView>().map { surface ->
                val native = descendants(surface).filterIsInstance<MyA2UIView>().map { view ->
                    val owner = MyA2UIView::class.java.getDeclaredField("owningPagerId").apply { isAccessible = true }.get(view)
                    val tokens = MyA2UIView::class.java.getDeclaredField("tokensJson").apply { isAccessible = true }.get(view)
                    "owner=$owner ref=${view.getViewTag()} tokens=$tokens"
                }.toList()
                "surface ${surface.width}x${surface.height}, native=$native, texts=${texts(surface).take(40)}"
            }.joinToString("\n")
        }
        assertTrue("Native binding did not reach the expected state: $details", ready)
    }

    private fun texts(root: View) = descendants(root).filterIsInstance<TextView>().map { it.text.toString() }.toList()
    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) yieldAll(descendants(view.getChildAt(index)))
    }
}
