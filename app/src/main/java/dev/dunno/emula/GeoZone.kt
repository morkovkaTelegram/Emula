package dev.dunno.emula

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A circular geofence that activates a named Emula card.
 *
 * @param holdWhileInside when true, the card stays active until the user leaves the zone
 *                        (durationMin is ignored for stop timing). When false, the card is
 *                        held for exactly [durationMin] minutes after enter.
 * @param notifyRemaining when true, a notification shows remaining time while a timed zone is active.
 */
internal data class GeoZone(
    val id: String,
    val name: String,
    val cardName: String,
    val lat: Double,
    val lng: Double,
    val radiusM: Float,
    val durationMin: Int,
    val enabled: Boolean = true,
    val holdWhileInside: Boolean = false,
    val notifyRemaining: Boolean = true,
) {
    init {
        require(name.isNotBlank()) { "Zone name required" }
        require(cardName.isNotBlank()) { "Card name required" }
        require(radiusM in 30f..5000f) { "Radius must be 30–5000 m" }
        require(durationMin in 1..180) { "Duration must be 1–180 minutes" }
        require(lat in -90.0..90.0 && lng in -180.0..180.0) { "Invalid coordinates" }
    }

    fun toJson(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("cardName", cardName)
            .put("lat", lat)
            .put("lng", lng)
            .put("radiusM", radiusM.toDouble())
            .put("durationMin", durationMin)
            .put("enabled", enabled)
            .put("holdWhileInside", holdWhileInside)
            .put("notifyRemaining", notifyRemaining)

    companion object {
        fun fromJson(o: JSONObject): GeoZone =
            GeoZone(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = o.getString("name"),
                cardName = o.getString("cardName"),
                lat = o.getDouble("lat"),
                lng = o.getDouble("lng"),
                radiusM = o.getDouble("radiusM").toFloat(),
                durationMin = o.getInt("durationMin"),
                enabled = o.optBoolean("enabled", true),
                holdWhileInside = o.optBoolean("holdWhileInside", false),
                notifyRemaining = o.optBoolean("notifyRemaining", true),
            )
    }
}

internal object GeoZoneStore {
    private const val FILE = "geo_zones"
    private const val KEY = "zones"
    private const val KEY_ENABLED = "feature_enabled"

    @JvmStatic
    @Synchronized
    fun isFeatureEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    @JvmStatic
    @Synchronized
    fun setFeatureEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    @JvmStatic
    @Synchronized
    fun getZones(context: Context): List<GeoZone> {
        val raw = prefs(context).getString(KEY, "[]") ?: "[]"
        return try {
            parseJsonArray(raw)
        } catch (e: Exception) {
            AppLog.warning("Could not read geo zones", e)
            emptyList()
        }
    }

    @JvmStatic
    fun exportJson(context: Context): String {
        val array = JSONArray()
        getZones(context).forEach { array.put(it.toJson()) }
        return JSONObject()
            .put("version", 1)
            .put("zones", array)
            .toString(2)
    }

    @JvmStatic
    @Synchronized
    fun importJson(context: Context, json: String, replace: Boolean): Int {
        val root = JSONObject(json)
        val array = when {
            root.has("zones") -> root.getJSONArray("zones")
            else -> JSONArray(json) // bare array also accepted
        }
        val imported = buildList {
            for (i in 0 until array.length()) {
                add(GeoZone.fromJson(array.getJSONObject(i)))
            }
        }
        if (imported.isEmpty()) return 0
        val next = if (replace) imported else {
            val byId = getZones(context).associateBy { it.id }.toMutableMap()
            imported.forEach { byId[it.id] = it }
            byId.values.toList()
        }
        save(context, next)
        return imported.size
    }

    @JvmStatic
    @Synchronized
    fun save(context: Context, zones: List<GeoZone>) {
        val array = JSONArray()
        zones.forEach { array.put(it.toJson()) }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    @JvmStatic
    @Synchronized
    fun upsert(context: Context, zone: GeoZone) {
        val current = getZones(context).toMutableList()
        val idx = current.indexOfFirst { it.id == zone.id }
        if (idx >= 0) current[idx] = zone else current.add(zone)
        save(context, current)
    }

    @JvmStatic
    @Synchronized
    fun delete(context: Context, id: String) {
        save(context, getZones(context).filter { it.id != id })
    }

    @JvmStatic
    fun newId(): String = UUID.randomUUID().toString()

    private fun parseJsonArray(raw: String): List<GeoZone> {
        val array = JSONArray(raw)
        return buildList {
            for (i in 0 until array.length()) {
                add(GeoZone.fromJson(array.getJSONObject(i)))
            }
        }
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
