package com.tencent.kuikly.a2ui.catalog

class A2UICatalogException(message: String, val code: String = "VALIDATION_FAILED", val path: String? = null) : IllegalArgumentException(message)
