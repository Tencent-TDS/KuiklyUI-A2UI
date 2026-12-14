package com.tencent.kuikly.a2ui.demo

internal object A2UIDemoAssetVersion {
    fun validate(versions: List<String?>, directory: String) {
        requireV10Directory(directory)
        require(versions.isNotEmpty() && versions.all { it == "1.0" }) {
            "样本目录 $directory 仅接受显式 version: 1.0"
        }
    }

    fun config(directory: String): String {
        requireV10Directory(directory)
        return "{\"debug\":true,\"protocolVersion\":\"1.0\",\"strictV10\":true}"
    }

    private fun requireV10Directory(directory: String) {
        val segments = directory.split('/')
        require(segments.first() == "v1_0" && segments.none { it.isEmpty() || it == "." || it == ".." }) {
            "仅支持 v1_0 资源目录：$directory"
        }
    }
}
