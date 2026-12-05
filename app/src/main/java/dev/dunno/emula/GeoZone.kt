package dev.dunno.emula

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * A circular geofence that activates a named Emula card for a fixed duration.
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
) {
    init {
        require(name.isNotBlank()) { "Zone name required" }
        require(cardName.isNotBlank()) { "Card name required" }
        require(radiusM in 30f..5000f) { "Radius must be 30–5000 m" }
        require(durationMin in 1..180) { "Duration must be 1–180 minutes" }
        require(lat in -90.0..90.0 && lng in -180.0..180.0) { "Invalid coordinates" }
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
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val o = array.getJSONObject(i)
                    add(
                        GeoZone(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            cardName = o.getString("cardName"),
                            lat = o.getDouble("lat"),
                            lng = o.getDouble("lng"),
                            radiusM = o.getDouble("radiusM").toFloat(),
                            durationMin = o.getInt("durationMin"),
                            enabled = o.optBoolean("enabled", true),
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            AppLog.warning("Could not read geo zones", e)
            emptyList()
        }
    }

    @JvmStatic
    @Synchronized
    fun save(context: Context, zones: List<GeoZone>) {
        val array = JSONArray()
        zones.forEach { z ->
            array.put(
                JSONObject()
                    .put("id", z.id)
                    .put("name", z.name)
                    .put("cardName", z.cardName)
                    .put("lat", z.lat)
                    .put("lng", z.lng)
                    .put("radiusM", z.radiusM.toDouble())
                    .put("durationMin", z.durationMin)
                    .put("enabled", z.enabled),
            )
        }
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

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
