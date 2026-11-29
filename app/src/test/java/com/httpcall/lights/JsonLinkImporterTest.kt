package com.httpcall.lights

import com.httpcall.lights.data.JsonImportParseResult
import com.httpcall.lights.data.JsonLinkImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonLinkImporterTest {

    @Test
    fun parse_arrayOfLightObjects() {
        val raw = """
            [
              {
                "name": "Comodino Sara",
                "read": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/read",
                "turn-on": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on",
                "turn-off": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off",
                "toggle": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/toggle"
              },
              {
                "nome": "Soggiorno",
                "read": "https://svr133.supla.org/direct/347/abc/read",
                "toggle": "https://svr133.supla.org/direct/347/abc/toggle"
              }
            ]
        """.trimIndent()

        val result = JsonLinkImporter.parse(raw)
        assertTrue(result is JsonImportParseResult.Success)
        val drafts = (result as JsonImportParseResult.Success).drafts
        assertEquals(2, drafts.size)
        assertEquals("Comodino Sara", drafts[0].name)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on", drafts[0].turnOnUrl)
        assertEquals(4, drafts[0].configuredLinksCount)
        assertEquals("Soggiorno", drafts[1].name)
        assertEquals(2, drafts[1].configuredLinksCount)
    }

    @Test
    fun parse_mapKeyedByDeviceName() {
        val raw = """
            {
              "Comodino Sara": {
                "read": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/read",
                "turn-on": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on",
                "turn-off": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off",
                "toggle": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/toggle"
              }
            }
        """.trimIndent()

        val result = JsonLinkImporter.parse(raw)
        assertTrue(result is JsonImportParseResult.Success)
        val drafts = (result as JsonImportParseResult.Success).drafts
        assertEquals(1, drafts.size)
        assertEquals("Comodino Sara", drafts[0].name)
        assertEquals("https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off", drafts[0].turnOffUrl)
    }

    @Test
    fun parse_singleObjectWithoutName() {
        val raw = """
            {
              "read": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/read",
              "turn-on": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on"
            }
        """.trimIndent()

        val result = JsonLinkImporter.parse(raw)
        assertTrue(result is JsonImportParseResult.Success)
        val drafts = (result as JsonImportParseResult.Success).drafts
        assertEquals(1, drafts.size)
        assertEquals(null, drafts[0].name)
        assertEquals(2, drafts[0].configuredLinksCount)
    }

    @Test
    fun parse_invalidJson_returnsError() {
        val result = JsonLinkImporter.parse("{ broken json")
        assertTrue(result is JsonImportParseResult.Error)
    }
}
