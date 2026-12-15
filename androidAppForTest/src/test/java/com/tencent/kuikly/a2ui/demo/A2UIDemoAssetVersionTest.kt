package com.tencent.kuikly.a2ui.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class A2UIDemoAssetVersionTest {
    @Test
    fun explicitV10VersionsAreAccepted() {
        A2UIDemoAssetVersion.validate(listOf("1.0", "1.0"), "v1_0/a2ui_function_tests")
        A2UIDemoAssetVersion.validate(listOf("1.0"), "v1_0/a2ui_function_tests/required")
    }

    @Test
    fun missingVersionDoesNotInheritThePreviousEnvelope() {
        for (versions in listOf(listOf("1.0", null), listOf("1.0", ""), emptyList())) {
            assertThrows(IllegalArgumentException::class.java) {
                A2UIDemoAssetVersion.validate(versions, "v1_0/a2ui_v10_tests")
            }
        }
    }

    @Test
    fun legacyVersionsAndAliasesAreRejected() {
        for (version in listOf("0.9", "v0.9", "v0.9.1", "v1.0", "1.1")) {
            assertThrows(IllegalArgumentException::class.java) {
                A2UIDemoAssetVersion.validate(listOf("1.0", version), "v1_0/a2ui_v10_tests")
            }
        }
    }

    @Test
    fun legacyBareAndInvalidDirectoriesAreRejected() {
        for (directory in listOf("v0_9/a2ui_examples", "a2ui_function_tests", "v1_0/../text", "v1_0//text", "v1_0/./text", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                A2UIDemoAssetVersion.validate(listOf("1.0"), directory)
            }
            assertThrows(IllegalArgumentException::class.java) {
                A2UIDemoAssetVersion.config(directory)
            }
        }
    }

    @Test
    fun configurationIsAlwaysStrictV10() {
        val expected = "{\"debug\":true,\"protocolVersion\":\"1.0\",\"strictV10\":true}"
        for (directory in listOf("v1_0", "v1_0/a2ui_v10_tests", "v1_0/a2ui_function_tests")) {
            assertEquals(expected, A2UIDemoAssetVersion.config(directory))
        }
    }
}
