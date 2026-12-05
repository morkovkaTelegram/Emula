package dev.dunno.emula

import android.content.Context

/**
 * Remembers the last card that was activated by a geofence so the timed stop
 * only restores NFC when the user has not manually switched cards in between.
 */
internal object GeoActivationTracker {
    private const val PREFS = "geo_activation"
    private const val KEY_CARD = "card_id"
    private const val KEY_ZONE = "zone_id"

    @JvmStatic
    fun mark(context: Context, cardId: String, zoneId: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CARD, cardId)
            .putString(KEY_ZONE, zoneId)
            .apply()
    }

    @JvmStatic
    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    @JvmStatic
    fun isStillGeoActive(context: Context, cardId: String, zoneId: String?): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val trackedCard = prefs.getString(KEY_CARD, null) ?: return false
        if (trackedCard != cardId) return false
        // Also verify the currently active card is still the one we activated
        val current = CardSession.getActiveCardId()
        return current == cardId
    }
}
