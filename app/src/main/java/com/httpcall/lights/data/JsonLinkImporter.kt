package com.httpcall.lights.data

import com.httpcall.lights.data.model.DEFAULT_LIGHTS_TYPE_ID
import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.HttpMethod
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class ImportedLightDraft(
    val name: String?,
    val readUrl: String = "",
    val turnOnUrl: String = "",
    val turnOffUrl: String = "",
    val toggleUrl: String = ""
) {
    val configuredLinksCount: Int
        get() = listOf(readUrl, turnOnUrl, turnOffUrl, toggleUrl).count { it.isNotBlank() }

    fun toHttpLinkItem(
        fallbackName: String,
        typeId: String = DEFAULT_LIGHTS_TYPE_ID,
        httpMethod: HttpMethod = HttpMethod.GET
    ): HttpLinkItem = HttpLinkItem(
        name = name?.takeIf { it.isNotBlank() } ?: fallbackName,
        typeId = typeId,
        httpMethod = httpMethod,
        readUrl = readUrl.trim(),
        turnOnUrl = turnOnUrl.trim(),
        turnOffUrl = turnOffUrl.trim(),
        toggleUrl = toggleUrl.trim()
    )
}

sealed class JsonImportParseResult {
    data class Success(val drafts: List<ImportedLightDraft>) : JsonImportParseResult()
    data class Error(val message: String) : JsonImportParseResult()
}

object JsonLinkImporter {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val linkFieldKeys = setOf(
        "read", "turn-on", "turn-off", "toggle",
        "turnOn", "turnOff", "turn_on", "turn_off",
        "readUrl", "turnOnUrl", "turnOffUrl", "toggleUrl"
    )

    val exampleJson: String = """
        [
          {
            "name": "Comodino Sara",
            "read": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/read",
            "turn-on": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-on",
            "turn-off": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/turn-off",
            "toggle": "https://svr133.supla.org/direct/346/yAnjdNvSAMf/toggle"
          }
        ]
    """.trimIndent()

    /**
     * Parses JSON containing one or more light definitions.
     * Supported structures:
     * 1. Array of objects: [ { "name": "...", "read": "...", "turn-on": "...", "turn-off": "...", "toggle": "..." }, ... ]
     * 2. Map keyed by name: { "Comodino Sara": { "read": "...", "turn-on": "...", ... }, ... }
     * 3. Single object: { "name": "...", "read": "...", "turn-on": "...", "turn-off": "...", "toggle": "..." }
     * 4. Wrapper object: { "luci": [ ... ] } / { "lights": [ ... ] } / { "items": [ ... ] }
     */
    fun parse(rawJson: String): JsonImportParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            return JsonImportParseResult.Error("Il contenuto JSON è vuoto.")
        }

        val root = try {
            json.parseToJsonElement(trimmed)
        } catch (e: Exception) {
            return JsonImportParseResult.Error("JSON non valido: ${e.localizedMessage ?: "errore di sintassi"}")
        }

        val drafts = when (root) {
            is JsonArray -> parseArray(root)
            is JsonObject -> parseObjectRoot(root)
            else -> emptyList()
        }

        if (drafts.isEmpty()) {
            return JsonImportParseResult.Error(
                "Nessun dispositivo valido trovato. Ogni oggetto deve avere almeno uno tra: read, turn-on, turn-off, toggle."
            )
        }

        return JsonImportParseResult.Success(drafts)
    }

    private fun parseArray(array: JsonArray): List<ImportedLightDraft> =
        array.mapNotNull { element ->
            (element as? JsonObject)?.let { parseSingleObject(it, explicitName = null) }
        }

    private fun parseObjectRoot(obj: JsonObject): List<ImportedLightDraft> {
        // Case A: Wrapper object containing an array under a common key
        for (wrapperKey in listOf("luci", "lights", "items", "devices", "dispositivi")) {
            val child = obj[wrapperKey]
            if (child is JsonArray) {
                val parsed = parseArray(child)
                if (parsed.isNotEmpty()) return parsed
            }
        }

        // Case B: Single light object directly at root
        if (obj.keys.any { it in linkFieldKeys }) {
            val single = parseSingleObject(obj, explicitName = null)
            return listOfNotNull(single)
        }

        // Case C: Map keyed by device name: { "Comodino Sara": { "read": "...", ... } }
        val mapped = obj.entries.mapNotNull { (key, value) ->
            (value as? JsonObject)?.let { childObj ->
                parseSingleObject(childObj, explicitName = key)
            }
        }
        return mapped
    }

    private fun parseSingleObject(obj: JsonObject, explicitName: String?): ImportedLightDraft? {
        val name = explicitName
            ?: obj.stringValue("name", "nome", "title", "label")

        val read = obj.stringValue("read", "readUrl", "read_url").orEmpty()
        val turnOn = obj.stringValue("turn-on", "turnOn", "turn_on", "turnOnUrl", "on").orEmpty()
        val turnOff = obj.stringValue("turn-off", "turnOff", "turn_off", "turnOffUrl", "off").orEmpty()
        val toggle = obj.stringValue("toggle", "toggleUrl", "toggle_url").orEmpty()

        val draft = ImportedLightDraft(
            name = name?.trim()?.takeIf { it.isNotEmpty() },
            readUrl = read.trim(),
            turnOnUrl = turnOn.trim(),
            turnOffUrl = turnOff.trim(),
            toggleUrl = toggle.trim()
        )
        return if (draft.configuredLinksCount > 0) draft else null
    }

    private fun JsonObject.stringValue(vararg keys: String): String? {
        for (key in keys) {
            val el: JsonElement = this[key] ?: continue
            val value = (el as? JsonPrimitive)?.contentOrNull
            if (!value.isNullOrBlank()) return value
        }
        return null
    }
}
