package dev.dunno.emula

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices

/**
 * Registers and removes circular geofences for enabled GeoZones.
 * Uses Play Services GeofencingClient for battery-efficient monitoring.
 */
internal object GeoFenceManager {
    private const val REQ_CODE = 4401

    @JvmStatic
    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fine) return false
        if (Build.VERSION.SDK_INT >= 29) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    @JvmStatic
    @SuppressLint("MissingPermission")
    fun refresh(context: Context) {
        val client = LocationServices.getGeofencingClient(context)
        client.removeGeofences(pendingIntent(context))
            .addOnCompleteListener {
                if (!GeoZoneStore.isFeatureEnabled(context) || !hasLocationPermission(context)) {
                    AppLog.info("Geo fences cleared (feature off or no permission)")
                    return@addOnCompleteListener
                }
                val zones = GeoZoneStore.getZones(context).filter { it.enabled }
                if (zones.isEmpty()) {
                    AppLog.info("No enabled geo zones to register")
                    return@addOnCompleteListener
                }
                val geofences = zones.map { z ->
                    Geofence.Builder()
                        .setRequestId(z.id)
                        .setCircularRegion(z.lat, z.lng, z.radiusM)
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                        .setLoiteringDelay(0)
                        .build()
                }
                val request = GeofencingRequest.Builder()
                    .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
                    .addGeofences(geofences)
                    .build()
                client.addGeofences(request, pendingIntent(context))
                    .addOnSuccessListener {
                        AppLog.info("Registered ${geofences.size} geo fences")
                    }
                    .addOnFailureListener { e ->
                        AppLog.warning("Failed to register geo fences", e)
                    }
            }
    }

    @JvmStatic
    fun clear(context: Context) {
        LocationServices.getGeofencingClient(context)
            .removeGeofences(pendingIntent(context))
            .addOnCompleteListener {
                AppLog.info("All geo fences removed")
            }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeoFenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }
}
