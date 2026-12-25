package com.tencent.kuikly.a2ui.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class A2UIDemoAssetPathTest {
    @Test
    fun emptySubdirectoryDoesNotAppendASlash() {
        assertEquals("v1_0/a2ui_function_tests/required", A2UIDemoAssetPath.join("v1_0/a2ui_function_tests/required", ""))
        assertEquals("v1_0/a2ui_function_tests", A2UIDemoAssetPath.join("v1_0/a2ui_function_tests", ""))
    }

    @Test
    fun directAndExistingDirectoryEntriesResolveToTheSamePath() {
        assertEquals(A2UIDemoAssetPath.join("v1_0/a2ui_function_tests", "required"),
            A2UIDemoAssetPath.join("v1_0/a2ui_function_tests/required", ""))
    }

    @Test
    fun filePathHasNoEmptySegments() {
        assertEquals("v1_0/a2ui_function_tests/required/1_required_literal_pass.json",
            A2UIDemoAssetPath.join("v1_0/a2ui_function_tests/required/", "", "1_required_literal_pass.json"))
    }

    @Test
    fun redundantSlashesAreNormalized() {
        assertEquals("v1_0/a2ui_function_tests/required", A2UIDemoAssetPath.join("/v1_0//a2ui_function_tests/", "/required/"))
    }

    @Test
    fun sampleSelectionPreservesAllCardsOrSelectsOnlyTravel() {
        val files = listOf("travel-plan.json", "nested", "coffee-order.json")
        assertEquals(listOf("coffee-order.json", "travel-plan.json"), A2UIDemoAssetPath.selectJsonFiles(files))
        assertEquals(listOf("travel-plan.json"), A2UIDemoAssetPath.selectJsonFiles(files, "travel-plan.json"))
        assertEquals(emptyList<String>(), A2UIDemoAssetPath.selectJsonFiles(files, "missing.json"))
    }

    @Test
    fun sampleSelectionRejectsPathsAndNonJsonFiles() {
        for (file in listOf("../travel-plan.json", "nested/travel-plan.json", "nested\\travel-plan.json", "travel-plan", "")) {
            assertThrows(IllegalArgumentException::class.java) {
                A2UIDemoAssetPath.selectJsonFiles(emptyList(), file)
            }
        }
    }

    @Test
    fun emptyPathsAndTraversalAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { A2UIDemoAssetPath.join("", "/") }
        assertThrows(IllegalArgumentException::class.java) { A2UIDemoAssetPath.join("v1_0", "../text") }
        assertThrows(IllegalArgumentException::class.java) { A2UIDemoAssetPath.join("v1_0", "./text") }
    }
}
