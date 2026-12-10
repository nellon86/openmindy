package com.katoaapps.openminilaunch.features.apps

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

/**
 * What the user opens from OpenMindy, used to order search results that match equally well.
 *
 * - A usage score per launcher target that halves every [HALF_LIFE_MILLIS], so apps no longer
 *   used drift down on their own.
 * - The target chosen after typing each short query ("f" → Facebook), which wins first.
 *
 * Kept on this device only (not in backups). Main thread only.
 */
internal object AppUsageRanking : AppSearchUsage {
    private const val PREFS_NAME = "mini_launch"
    private const val KEY_SCORES = "app_usage_scores"
    private const val KEY_QUERY_CHOICES = "app_usage_query_choices"
    private const val HALF_LIFE_MILLIS = 14L * 24 * 60 * 60 * 1000
    private const val MAX_TRACKED_TARGETS = 300
    private const val MAX_QUERY_LENGTH = 6
    private const val MAX_QUERY_CHOICES = 300

    private class Score(val value: Double, val updatedAt: Long)

    private var prefs: SharedPreferences? = null
    private var scores: Map<String, Score> = emptyMap()
    private var queryChoices: Map<String, String> = emptyMap()

    /** Bumped on every change so search results that read it are recomputed. */
    val revision = mutableIntStateOf(0)

    fun ensureLoaded(context: Context) {
        if (prefs != null) return
        val loaded = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        scores = decodeScores(loaded.getString(KEY_SCORES, null))
        queryChoices = decodeChoices(loaded.getString(KEY_QUERY_CHOICES, null))
        prefs = loaded
    }

    /** Counts one launch of [selectionKey]; [query] is what was typed to find it, if anything. */
    fun recordLaunch(selectionKey: String, query: String? = null, now: Long = System.currentTimeMillis()) {
        val current = scores[selectionKey]
        val decayed = current?.let { decay(it.value, now - it.updatedAt) } ?: 0.0
        scores = (scores + (selectionKey to Score(decayed + 1.0, now))).trimmed(now)
        val normalizedQuery = query?.let(::normalizeQuery)
        if (!normalizedQuery.isNullOrEmpty()) {
            queryChoices = (queryChoices - normalizedQuery + (normalizedQuery to selectionKey))
                .entries.toList().takeLast(MAX_QUERY_CHOICES).associate { it.key to it.value }
        }
        persist()
    }

    /** Usage weight of [selectionKey] right now; 0 when never opened from OpenMindy. */
    override fun score(selectionKey: String): Double = score(selectionKey, System.currentTimeMillis())

    fun score(selectionKey: String, now: Long): Double =
        scores[selectionKey]?.let { decay(it.value, now - it.updatedAt) } ?: 0.0

    /** The target last opened after typing exactly [query], if any. */
    override fun choiceFor(query: String): String? = normalizeQuery(query)?.let(queryChoices::get)

    fun clear() {
        scores = emptyMap()
        queryChoices = emptyMap()
        persist()
    }

    val isEmpty: Boolean get() = scores.isEmpty() && queryChoices.isEmpty()

    private fun persist() {
        revision.intValue++
        prefs?.edit {
            putString(KEY_SCORES, encodeScores(scores))
            putString(KEY_QUERY_CHOICES, JSONObject(queryChoices as Map<*, *>).toString())
        }
    }

    private fun Map<String, Score>.trimmed(now: Long): Map<String, Score> =
        if (size <= MAX_TRACKED_TARGETS) {
            this
        } else {
            entries.sortedByDescending { decay(it.value.value, now - it.value.updatedAt) }
                .take(MAX_TRACKED_TARGETS)
                .associate { it.key to it.value }
        }

    internal fun decay(value: Double, elapsedMillis: Long): Double =
        value * 0.5.pow(elapsedMillis.coerceAtLeast(0L).toDouble() / HALF_LIFE_MILLIS)

    /** Short queries only: long ones already point at one app by name. */
    internal fun normalizeQuery(query: String): String? =
        normalizeAppSearchText(query).value.takeIf { it.isNotEmpty() && it.length <= MAX_QUERY_LENGTH }

    private fun encodeScores(values: Map<String, Score>): String =
        JSONObject().apply {
            values.forEach { (key, score) -> put(key, JSONArray().put(score.value).put(score.updatedAt)) }
        }.toString()

    private fun decodeScores(json: String?): Map<String, Score> = runCatching {
        if (json.isNullOrBlank()) return emptyMap()
        val source = JSONObject(json)
        buildMap {
            source.keys().forEach { key ->
                val entry = source.optJSONArray(key) ?: return@forEach
                put(key, Score(entry.optDouble(0, 0.0), entry.optLong(1, 0L)))
            }
        }
    }.getOrDefault(emptyMap())

    private fun decodeChoices(json: String?): Map<String, String> = runCatching {
        if (json.isNullOrBlank()) return emptyMap()
        val source = JSONObject(json)
        buildMap { source.keys().forEach { key -> source.optString(key).takeIf(String::isNotEmpty)?.let { put(key, it) } } }
    }.getOrDefault(emptyMap())
}
