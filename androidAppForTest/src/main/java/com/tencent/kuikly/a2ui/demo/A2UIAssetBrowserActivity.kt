package com.tencent.kuikly.a2ui.demo

import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

class A2UIAssetBrowserActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_DIRECTORY = "asset_directory"
        const val EXTRA_CARD_CASES = "card_cases"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val directory = intent.getStringExtra(EXTRA_DIRECTORY) ?: "v1_0"
        require(directory.split('/').first() == "v1_0")
        require(directory.split('/').none { it == "." || it == ".." || it.isEmpty() })
        val cardCases = intent.getBooleanExtra(EXTRA_CARD_CASES, false)
        val children = assets.list(directory).orEmpty().sorted()
        val folders = children.filter { assets.list("$directory/$it").orEmpty().isNotEmpty() }
        if (!cardCases && children.any { it.endsWith(".json") }) {
            openSamples(directory)
            finish()
            return
        }
        val entries = if (cardCases) A2UIDemoAssetPath.selectJsonFiles(children) else folders
        val names = if (cardCases) entries.map { file ->
            runCatching {
                val document = JSONObject(assets.open(A2UIDemoAssetPath.join(directory, file)).bufferedReader().use { it.readText() })
                document.optString("name").takeIf { it.isNotBlank() } ?: file
            }.getOrDefault(file)
        } else entries
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 48, 24, 24)
            setBackgroundColor(0xFFF5F5F5.toInt())
        }
        layout.addView(TextView(this).apply {
            text = if (cardCases) "←  卡片用例\n选择一张卡片，进入独立展示页面" else "←  A2UI 1.0 回归样本\n$directory"
            textSize = 18f
            setPadding(0, 0, 0, 24)
            setOnClickListener { finish() }
        })
        val list = ListView(this).apply {
            val labels = if (cardCases) entries.indices.map { "${names[it]}\n${entries[it]}" } else entries
            adapter = ArrayAdapter(this@A2UIAssetBrowserActivity, android.R.layout.simple_list_item_1, labels)
            setOnItemClickListener { _, _, position, _ ->
                val nextDirectory = "$directory/${entries[position]}"
                if (cardCases) {
                    openSamples(directory, entries[position], names[position])
                } else if (assets.list(nextDirectory).orEmpty().any { it.endsWith(".json") }) {
                    openSamples(nextDirectory)
                } else {
                    startActivity(Intent(this@A2UIAssetBrowserActivity, A2UIAssetBrowserActivity::class.java).apply {
                        putExtra(EXTRA_DIRECTORY, nextDirectory)
                    })
                }
            }
        }
        layout.addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        if (entries.isEmpty()) layout.addView(TextView(this).apply { text = "暂无样本" })
        setContentView(layout)
    }

    private fun openSamples(directory: String, sampleFile: String? = null, name: String = directory.substringAfterLast('/')) {
        startActivity(Intent(this, A2UIComponentTestActivity::class.java).apply {
            putExtra(A2UIComponentTestActivity.EXTRA_ROOT_DIR, directory)
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_DIR, "")
            putExtra(A2UIComponentTestActivity.EXTRA_COMPONENT_NAME, name)
            if (sampleFile != null) putExtra(A2UIComponentTestActivity.EXTRA_SAMPLE_FILE, sampleFile)
            putExtra(A2UIComponentTestActivity.EXTRA_TITLE_SUFFIX, if (sampleFile != null) "卡片展示" else "回归样本")
        })
    }
}
