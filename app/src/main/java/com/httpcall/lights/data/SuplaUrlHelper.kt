package com.httpcall.lights.data

data class SuplaDirectLinks(
    val readUrl: String,
    val turnOnUrl: String,
    val turnOffUrl: String,
    val toggleUrl: String
)

object SuplaUrlHelper {
    private val knownSuffixes = listOf(
        "/read",
        "/turn-on",
        "/turn-off",
        "/toggle",
        "/open",
        "/close",
        "/open-close",
        "/execute-action"
    )

    /**
     * Given any Supla direct link (e.g. https://svr133.supla.org/direct/346/yAnjdNvSAMf/read)
     * or base direct link (https://svr133.supla.org/direct/346/yAnjdNvSAMf),
     * returns the 4 standard light control URLs.
     */
    fun deriveLightLinks(anyUrl: String): SuplaDirectLinks? {
        val trimmed = anyUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val withoutQuery = trimmed.substringBefore('?')
        var base = withoutQuery
        for (suffix in knownSuffixes) {
            if (base.endsWith(suffix, ignoreCase = true)) {
                base = base.dropLast(suffix.length)
                break
            }
        }
        base = base.trimEnd('/')
        if (base.length < 10) return null

        return SuplaDirectLinks(
            readUrl = "$base/read",
            turnOnUrl = "$base/turn-on",
            turnOffUrl = "$base/turn-off",
            toggleUrl = "$base/toggle"
        )
    }
}
