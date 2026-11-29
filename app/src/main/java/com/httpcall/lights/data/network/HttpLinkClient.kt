package com.httpcall.lights.data.network

import com.httpcall.lights.data.model.HttpLinkItem
import com.httpcall.lights.data.model.HttpMethod
import com.httpcall.lights.data.model.LightState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class HttpCallResult(
    val isSuccess: Boolean,
    val statusCode: Int? = null,
    val body: String? = null,
    val errorMessage: String? = null
)

data class ReadStateResult(
    val state: LightState,
    val message: String,
    val isSuccess: Boolean
)

class HttpLinkClient(
    private val client: OkHttpClient = defaultOkHttpClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun executeCall(url: String, method: HttpMethod = HttpMethod.GET): HttpCallResult =
        withContext(Dispatchers.IO) {
            val cleanUrl = url.trim()
            if (cleanUrl.isBlank()) {
                return@withContext HttpCallResult(
                    isSuccess = false,
                    errorMessage = "URL non configurato"
                )
            }

            try {
                val emptyBody = "".toRequestBody("application/json; charset=utf-8".toMediaType())
                val requestBuilder = Request.Builder()
                    .url(cleanUrl)
                    .header("Accept", "application/json, text/plain;q=0.9, */*;q=0.8")
                    .header("User-Agent", "HttpCallLights-Android/1.0")

                when (method) {
                    HttpMethod.GET -> requestBuilder.get()
                    HttpMethod.POST -> requestBuilder.post(emptyBody)
                    HttpMethod.PUT -> requestBuilder.put(emptyBody)
                    HttpMethod.PATCH -> requestBuilder.patch(emptyBody)
                    HttpMethod.DELETE -> requestBuilder.delete()
                }

                client.newCall(requestBuilder.build()).execute().use { response ->
                    val bodyText = response.body?.string()?.trim()
                    if (response.isSuccessful) {
                        HttpCallResult(
                            isSuccess = true,
                            statusCode = response.code,
                            body = bodyText
                        )
                    } else {
                        HttpCallResult(
                            isSuccess = false,
                            statusCode = response.code,
                            body = bodyText,
                            errorMessage = "HTTP ${response.code}"
                        )
                    }
                }
            } catch (e: IllegalArgumentException) {
                HttpCallResult(
                    isSuccess = false,
                    errorMessage = "URL non valido"
                )
            } catch (e: IOException) {
                HttpCallResult(
                    isSuccess = false,
                    errorMessage = e.localizedMessage ?: "Errore di rete"
                )
            } catch (e: Exception) {
                HttpCallResult(
                    isSuccess = false,
                    errorMessage = e.localizedMessage ?: "Errore imprevisto"
                )
            }
        }

    suspend fun readLightState(url: String, method: HttpMethod = HttpMethod.GET): ReadStateResult {
        if (url.isBlank()) {
            return ReadStateResult(
                state = LightState.UNKNOWN,
                message = "Link lettura non impostato",
                isSuccess = false
            )
        }

        val result = executeCall(url, method)
        if (!result.isSuccess) {
            return ReadStateResult(
                state = LightState.OFFLINE,
                message = result.errorMessage ?: "Non raggiungibile",
                isSuccess = false
            )
        }

        val parsed = parseLightStateFromBody(result.body.orEmpty())
        val message = when (parsed) {
            LightState.ON -> "Accesa"
            LightState.OFF -> "Spenta"
            LightState.OFFLINE -> "Dispositivo offline"
            LightState.UNKNOWN -> "Risposta ricevuta (${result.statusCode ?: 200})"
        }
        return ReadStateResult(
            state = parsed,
            message = message,
            isSuccess = true
        )
    }

    /**
     * Switches a light ON, OFF, or performs a smart toggle (desiredOn == null),
     * then verifies the live state via readUrl if configured.
     */
    suspend fun switchLight(
        item: HttpLinkItem,
        desiredOn: Boolean? = null
    ): ReadStateResult {
        val targetOn = desiredOn ?: when (item.lastKnownState) {
            LightState.ON -> false
            LightState.OFF -> true
            LightState.UNKNOWN, LightState.OFFLINE -> null
        }

        val (actionUrl, expectedState) = when (targetOn) {
            true -> {
                if (item.turnOnUrl.isNotBlank()) item.turnOnUrl to LightState.ON
                else item.toggleUrl to LightState.ON
            }
            false -> {
                if (item.turnOffUrl.isNotBlank()) item.turnOffUrl to LightState.OFF
                else item.toggleUrl to LightState.OFF
            }
            null -> {
                when {
                    item.toggleUrl.isNotBlank() -> item.toggleUrl to LightState.UNKNOWN
                    item.turnOnUrl.isNotBlank() -> item.turnOnUrl to LightState.ON
                    item.turnOffUrl.isNotBlank() -> item.turnOffUrl to LightState.OFF
                    else -> "" to LightState.UNKNOWN
                }
            }
        }

        if (actionUrl.isBlank()) {
            return ReadStateResult(
                state = item.lastKnownState,
                message = "Nessun link azione configurato",
                isSuccess = false
            )
        }

        val callResult = executeCall(actionUrl, item.httpMethod)
        if (!callResult.isSuccess) {
            return ReadStateResult(
                state = LightState.OFFLINE,
                message = callResult.errorMessage ?: "Chiamata fallita",
                isSuccess = false
            )
        }

        // First check if the action response itself already includes the new state
        val directParsed = parseLightStateFromBody(callResult.body.orEmpty())
        if (directParsed == LightState.ON || directParsed == LightState.OFF) {
            return ReadStateResult(
                state = directParsed,
                message = if (directParsed == LightState.ON) "Accesa" else "Spenta",
                isSuccess = true
            )
        }

        // Otherwise query /read to verify real-time state from Supla
        if (item.readUrl.isNotBlank()) {
            delay(250)
            val readResult = readLightState(item.readUrl, item.httpMethod)
            if (readResult.isSuccess && readResult.state != LightState.UNKNOWN) {
                return readResult
            }
        }

        val fallbackState = if (expectedState != LightState.UNKNOWN) expectedState else item.lastKnownState
        val msg = when (fallbackState) {
            LightState.ON -> "Accesa"
            LightState.OFF -> "Spenta"
            else -> "Comando inviato"
        }
        return ReadStateResult(
            state = fallbackState,
            message = msg,
            isSuccess = true
        )
    }

    internal fun parseLightStateFromBody(rawBody: String): LightState {
        val body = rawBody.trim()
        if (body.isEmpty()) return LightState.UNKNOWN

        // Try JSON parsing first (Supla returns e.g. {"connected":true,"on":true})
        if (body.startsWith("{") && body.endsWith("}")) {
            try {
                val element = json.parseToJsonElement(body)
                if (element is JsonObject) {
                    return extractStateFromJsonObject(element)
                }
            } catch (_: Exception) {
                // Fall back to plain text heuristics
            }
        }

        val lower = body.lowercase()
        return when {
            lower == "true" || lower == "1" || lower == "on" || lower == "active" -> LightState.ON
            lower == "false" || lower == "0" || lower == "off" || lower == "inactive" -> LightState.OFF
            lower.contains("\"on\":true") || lower.contains("\"on\": true") -> LightState.ON
            lower.contains("\"on\":false") || lower.contains("\"on\": false") -> LightState.OFF
            else -> LightState.UNKNOWN
        }
    }

    private fun extractStateFromJsonObject(obj: JsonObject): LightState {
        // Supla includes "connected": false when the device is unreachable
        val connected = (obj["connected"] as? JsonPrimitive)?.booleanOrNull
        if (connected == false) {
            return LightState.OFFLINE
        }

        val candidateKeys = listOf("on", "isOn", "hi", "power", "state", "status", "value")
        for (key in candidateKeys) {
            val value = obj[key] ?: continue
            parsePrimitiveAsLightState(value)?.let { return it }
        }

        // Check nested "result" or "data" object if present
        for (nestedKey in listOf("result", "data")) {
            val nested = obj[nestedKey]
            if (nested is JsonObject) {
                val nestedState = extractStateFromJsonObject(nested)
                if (nestedState != LightState.UNKNOWN) return nestedState
            }
        }

        return LightState.UNKNOWN
    }

    private fun parsePrimitiveAsLightState(element: JsonElement): LightState? {
        val primitive = element as? JsonPrimitive ?: return null
        primitive.booleanOrNull?.let { return if (it) LightState.ON else LightState.OFF }
        primitive.intOrNull?.let { return if (it != 0) LightState.ON else LightState.OFF }
        return when (primitive.content.trim().lowercase()) {
            "true", "1", "on", "active", "open" -> LightState.ON
            "false", "0", "off", "inactive", "closed" -> LightState.OFF
            else -> null
        }
    }

    companion object {
        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
