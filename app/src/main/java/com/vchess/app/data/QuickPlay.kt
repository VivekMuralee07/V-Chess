package com.vchess.app.data

import com.vchess.app.chess.TimeControl
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A game setup the player used recently, offered as a one-tap "Quick play" button. */
@Serializable
data class QuickConfig(val mode: String, val level: Int, val tc: TimeControl, val color: String) // color: white|black|random

object QuickPlay {
    private val json = Json { ignoreUnknownKeys = true }
    private const val KEY = "recentConfigs"

    fun recent(): List<QuickConfig> = runCatching {
        json.decodeFromString(ListSerializer(QuickConfig.serializer()), Prefs.getString(KEY) ?: "[]")
    }.getOrDefault(emptyList())

    /** Most recent first, de-duplicated, at most three. */
    fun remember(c: QuickConfig) {
        val list = (listOf(c) + recent().filter { it != c }).take(3)
        Prefs.putString(KEY, json.encodeToString(ListSerializer(QuickConfig.serializer()), list))
    }
}
