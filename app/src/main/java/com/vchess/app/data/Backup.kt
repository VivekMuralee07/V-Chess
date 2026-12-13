package com.vchess.app.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/**
 * Backup and restore: games, ratings, puzzle progress, mastered openings, repertoire, drills,
 * streaks and settings in one JSON file. The Claude API key is never written to a backup.
 */
object Backup {
    const val FORMAT = "v-chess-backup"
    const val VERSION = 1
    private val PREFS = listOf("vchess", "training", "daily", "openings_progress")
    private val FILES = listOf("rated_games.json", "imported_puzzles.json")
    /** Secrets and per-device identity stay on the device. */
    private val EXCLUDED = setOf("claudeApiKey", "onlineId")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    data class Summary(val games: Int, val ratedGames: Int, val settings: Int)

    fun export(context: Context): String = buildJsonObject {
        put("format", FORMAT); put("version", VERSION); put("createdAt", System.currentTimeMillis())
        put("prefs", buildJsonObject {
            PREFS.forEach { name -> put(name, prefsToJson(context.getSharedPreferences(name, Context.MODE_PRIVATE))) }
        })
        put("games", json.encodeToJsonElement(ListSerializer(SavedGame.serializer()), SavedGames.games.value))
        put("files", buildJsonObject {
            FILES.forEach { f -> File(context.filesDir, f).takeIf { it.exists() }?.let { put(f, it.readText()) } }
        })
    }.toString()

    suspend fun exportTo(context: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val text = export(context)
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("Can't write the file")
    }

    suspend fun importFrom(context: Context, uri: Uri): Summary = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Can't read the file")
        withContext(Dispatchers.Main) { restore(context, text) }
    }

    /** Restores a backup: settings and progress are replaced, games are merged with the ones on this device. */
    fun restore(context: Context, text: String): Summary {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw IllegalArgumentException("Not a V-Chess backup")
        if (root["format"]?.jsonPrimitive?.content != FORMAT) throw IllegalArgumentException("Not a V-Chess backup")
        var settings = 0
        root["prefs"]?.jsonObject?.forEach { (name, values) ->
            if (name !in PREFS) return@forEach
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val keep = EXCLUDED.associateWith { sp.all[it] }
            val e = sp.edit().clear()
            values.jsonObject.forEach { (k, v) -> if (k !in EXCLUDED && putJson(e, k, v)) settings++ }
            keep.forEach { (k, v) -> if (v is String) e.putString(k, v) }
            e.commit()
        }
        root["files"]?.jsonObject?.forEach { (name, v) ->
            if (name in FILES) File(context.filesDir, name).writeText(v.jsonPrimitive.content)
        }
        val games = root["games"]?.let { runCatching { json.decodeFromJsonElement(ListSerializer(SavedGame.serializer()), it) }.getOrNull() }.orEmpty()
        val added = SavedGames.restore(games)
        // Reload every store from disk.
        Prefs.init(context)
        Ratings.init(context)
        Endgames.init(context)
        Repertoire.init(context)
        Daily.init(context)
        com.vchess.app.chess.OpeningLibrary.reloadProgress(context)
        com.vchess.app.puzzles.PuzzleRepository.init(context)
        return Summary(added, Ratings.games.value.size, settings)
    }

    private fun prefsToJson(sp: SharedPreferences): JsonObject = buildJsonObject {
        sp.all.toSortedMap().forEach { (k, v) ->
            if (k in EXCLUDED) return@forEach
            when (v) {
                is String -> put(k, buildJsonObject { put("s", v) })
                is Boolean -> put(k, buildJsonObject { put("b", v) })
                is Int -> put(k, buildJsonObject { put("i", v) })
                is Long -> put(k, buildJsonObject { put("l", v) })
                is Float -> put(k, buildJsonObject { put("f", v) })
                is Set<*> -> put(k, buildJsonObject { put("set", JsonArray(v.map { JsonPrimitive(it.toString()) })) })
            }
        }
    }

    private fun putJson(e: SharedPreferences.Editor, k: String, v: JsonElement): Boolean {
        val o = v as? JsonObject ?: return false
        val (type, value) = o.entries.firstOrNull() ?: return false
        runCatching {
            when (type) {
                "s" -> e.putString(k, value.jsonPrimitive.content)
                "b" -> e.putBoolean(k, value.jsonPrimitive.booleanOrNull ?: return false)
                "i" -> e.putInt(k, value.jsonPrimitive.content.toInt())
                "l" -> e.putLong(k, value.jsonPrimitive.content.toLong())
                "f" -> e.putFloat(k, value.jsonPrimitive.content.toFloat())
                "set" -> e.putStringSet(k, value.jsonArray.map { it.jsonPrimitive.content }.toSet())
                else -> return false
            }
        }.getOrElse { return false }
        return true
    }
}
