package me.enivzoy.anilife.app.data

/** Public AniList OAuth client ID, overridable via environment or a local .env file. */
object AniListConfig {
    const val DEFAULT_CLIENT_ID = "56997"

    fun clientId(): String = configuredClientId("ANILIST_CLIENT_ID")
        .ifBlank { DEFAULT_CLIENT_ID }
        .take(128)

}