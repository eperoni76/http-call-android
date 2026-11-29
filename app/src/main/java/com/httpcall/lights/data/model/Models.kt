package com.httpcall.lights.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class HttpMethod {
    GET,
    POST,
    PUT,
    PATCH,
    DELETE
}

@Serializable
enum class LinkBehaviorKind {
    LIGHT_SWITCH,
    CUSTOM_ACTIONS
}

@Serializable
enum class LightState {
    ON,
    OFF,
    UNKNOWN,
    OFFLINE
}

@Serializable
data class LinkType(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val iconKey: String = "lightbulb",
    val behaviorKind: LinkBehaviorKind = LinkBehaviorKind.LIGHT_SWITCH,
    val accentColorHex: Long = 0xFFFFB300,
    val isBuiltIn: Boolean = false
)

@Serializable
data class CustomHttpAction(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val url: String,
    val method: HttpMethod = HttpMethod.GET
)

@Serializable
data class HttpLinkItem(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val typeId: String = DEFAULT_LIGHTS_TYPE_ID,
    val httpMethod: HttpMethod = HttpMethod.GET,
    val readUrl: String = "",
    val turnOnUrl: String = "",
    val turnOffUrl: String = "",
    val toggleUrl: String = "",
    val customActions: List<CustomHttpAction> = emptyList(),
    val lastKnownState: LightState = LightState.UNKNOWN,
    val lastStatusMessage: String? = null,
    val lastUpdatedEpochMs: Long? = null
)

@Serializable
data class AppDataSnapshot(
    val linkTypes: List<LinkType> = listOf(defaultLightsType()),
    val items: List<HttpLinkItem> = emptyList(),
    val widgetBindings: Map<Int, String> = emptyMap()
)

const val DEFAULT_LIGHTS_TYPE_ID = "type_lights"

fun defaultLightsType(): LinkType = LinkType(
    id = DEFAULT_LIGHTS_TYPE_ID,
    name = "Luci",
    iconKey = "lightbulb",
    behaviorKind = LinkBehaviorKind.LIGHT_SWITCH,
    accentColorHex = 0xFFFFB300,
    isBuiltIn = true
)
