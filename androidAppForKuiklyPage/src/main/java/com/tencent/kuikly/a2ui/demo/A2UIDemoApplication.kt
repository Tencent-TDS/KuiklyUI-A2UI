package com.tencent.kuikly.a2ui.demo

import android.app.Application
import android.util.Log
import android.widget.Toast
import com.tencent.kuikly.a2ui.render.android.A2UITheme
import com.tencent.kuikly.a2ui.theme.A2UIThemeDefaults
import com.tencent.kuikly.a2ui.demo.adapter.A2UIAudioViewAdapter
import com.tencent.kuikly.a2ui.demo.adapter.A2UIImageAdapter
import com.tencent.kuikly.a2ui.demo.adapter.A2UIVideoViewAdapter
import com.tencent.kuikly.a2ui.render.android.A2UIAndroidNativeMethodHandler
import com.tencent.kuikly.core.render.android.adapter.KuiklyRenderAdapterManager

/**
 * A2UI Demo Application.
 * Registers the image adapter for KRImageView to load images.
 */
class A2UIDemoApplication : Application() {

    data class ThemeOption(val name: String, val assetPath: String?)

    val themeOptions: List<ThemeOption> by lazy {
        val pattern = Regex("^tokens([0-9]+)\\.json$")
        val configured = assets.list(THEME_CONFIG_DIR).orEmpty().mapNotNull { file ->
            val number = pattern.matchEntire(file)?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            number to file
        }.sortedWith(compareBy<Pair<Int, String>> { it.first }.thenBy { it.second })
            .map { (number, file) -> ThemeOption("主题$number", "$THEME_CONFIG_DIR/$file") }
        listOf(ThemeOption("默认主题", null)) + configured
    }
    var selectedThemeIndex: Int = 0
        private set
    private val themeListeners = linkedSetOf<(Int) -> Unit>()
    var colorMode: String = "light"
        private set
    private val colorModeListeners = linkedSetOf<(String) -> Unit>()

    override fun onCreate() {
        super.onCreate()
        application = this
        // Register image adapter
        if (KuiklyRenderAdapterManager.krImageAdapter == null) {
            KuiklyRenderAdapterManager.krImageAdapter = A2UIImageAdapter(this)
        }
        // Register video adapter so the A2UI v1.0 "Video" component (KRVideoView) can play.
        if (KuiklyRenderAdapterManager.krVideoViewAdapter == null) {
            KuiklyRenderAdapterManager.krVideoViewAdapter = A2UIVideoViewAdapter()
        }
        // Register audio adapter so the A2UI v1.0 "AudioPlayer" component (KRAudioView) can play.
        if (KuiklyRenderAdapterManager.krAudioViewAdapter == null) {
            KuiklyRenderAdapterManager.krAudioViewAdapter = A2UIAudioViewAdapter()
        }
        // Install the A2UI native method handler so that A2UI content embedded
        // inside a Kuikly page (A2UISurfaceDSLView) can pop DatePickerDialogs,
        // execute client-side functionCall actions, and resolve user-registered
        // custom functions synchronously via the enclosing Kuikly page's
        // NativeBridge. A no-op if only A2UISurfaceView (native-page mode) is used.
        A2UIAndroidNativeMethodHandler.install(this)
        A2UITheme.onError = { message ->
            if (selectedThemeIndex != 0) {
                updateThemeState(0)
                A2UITheme.setDefaultTheme(A2UIThemeDefaults.JSON)
            }
            showThemeError(message)
        }
        CustomComponentDemoActivity.install()
        CustomFunctionDemoActivity.install(this)
        // NOTE: We do NOT register any Icon images at Application startup.
        // Icon customisation is demoed on-demand by CustomIconDemoActivity —
        // that activity registers a few icons via A2UIIconRegistry when it
        // opens and unregisters them when it closes, so the rest of this app
        // keeps rendering built-in unicode/emoji glyphs for Icon components.
    }

    fun selectTheme(index: Int) {
        if (selectedThemeIndex == index) return
        try {
            val option = themeOptions[index]
            val tokens = option.assetPath?.let { path ->
                assets.open(path).bufferedReader().use { it.readText() }
            } ?: A2UIThemeDefaults.JSON
            A2UITheme.setDefaultTheme(tokens)
            updateThemeState(index)
        } catch (error: Exception) {
            updateThemeState(selectedThemeIndex)
            showThemeError(error.message ?: "无法读取主题资源")
        }
    }

    fun selectColorMode(mode: String) {
        if (colorMode == mode) return
        try {
            A2UITheme.setColorMode(mode)
            updateColorModeState(mode)
        } catch (error: Exception) {
            updateColorModeState(colorMode)
            showThemeError(error.message ?: "无法切换日夜模式")
        }
    }

    fun addColorModeListener(listener: (String) -> Unit) {
        colorModeListeners.add(listener)
        listener(colorMode)
    }

    fun removeColorModeListener(listener: (String) -> Unit) {
        colorModeListeners.remove(listener)
    }

    private fun updateColorModeState(mode: String) {
        colorMode = mode
        colorModeListeners.toList().forEach { it(mode) }
    }

    fun addThemeListener(listener: (Int) -> Unit) {
        themeListeners.add(listener)
        listener(selectedThemeIndex)
    }

    fun removeThemeListener(listener: (Int) -> Unit) {
        themeListeners.remove(listener)
    }

    private fun updateThemeState(index: Int) {
        selectedThemeIndex = index
        themeListeners.toList().forEach { it(index) }
    }

    private fun showThemeError(message: String) {
        Log.e("A2UIDemoTheme", message)
        Toast.makeText(this, "主题应用失败：$message", Toast.LENGTH_LONG).show()
    }

    companion object {
        const val THEME_CONFIG_DIR = "v1_0/theme_config"

        lateinit var application: Application
            private set
    }
}
