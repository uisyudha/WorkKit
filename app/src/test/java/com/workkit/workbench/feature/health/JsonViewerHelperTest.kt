package com.workkit.workbench.feature.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonViewerHelperTest {

    @Test
    fun filterMatchingLines_returnsAllTextWhenQueryBlank() {
        val json = "{\n  \"id\": \"123\",\n  \"status\": \"ok\"\n}"
        val result = JsonViewerHelper.filterMatchingLines(json, "   ")
        assertEquals(json, result.displayText)
        assertEquals(0, result.matchCount)
        assertEquals(4, result.totalLines)
    }

    @Test
    fun filterMatchingLines_matchesCaseInsensitiveAndNumbersLines() {
        val json = "{\n  \"resourceType\": \"Patient\",\n  \"name\": \"Budi\",\n  \"STATUS\": \"active\"\n}"
        val result = JsonViewerHelper.filterMatchingLines(json, "status")
        assertEquals(1, result.matchCount)
        assertEquals(5, result.totalLines)
        assertTrue(result.displayText.startsWith("4: "))
        assertTrue(result.displayText.contains("active"))
    }

    @Test
    fun filterMatchingLines_handlesNoMatchesGracefully() {
        val json = "{\n  \"a\": 1\n}"
        val result = JsonViewerHelper.filterMatchingLines(json, "missing_key")
        assertEquals(0, result.matchCount)
        assertTrue(result.displayText.contains("Tidak ada baris yang cocok"))
    }
}
