package com.tencent.kuikly.a2ui.demo

internal object A2UIDemoAssetPath {
    fun join(vararg parts: String): String {
        val segments = parts.flatMap { it.split('/') }.filter { it.isNotEmpty() }
        require(segments.isNotEmpty() && segments.none { it == "." || it == ".." }) {
            "无效的样本资源路径"
        }
        return segments.joinToString("/")
    }

    fun selectJsonFiles(files: List<String>, sampleFile: String? = null): List<String> {
        require(sampleFile == null || (sampleFile.endsWith(".json") && !sampleFile.contains('/') && !sampleFile.contains('\\'))) {
            "无效的样本文件名"
        }
        return files.filter { it.endsWith(".json") && (sampleFile == null || it == sampleFile) }.sorted()
    }
}
