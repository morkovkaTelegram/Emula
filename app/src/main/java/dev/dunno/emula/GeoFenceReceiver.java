package dev.dunno.emula;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.List;

/**
 * Receives geofence ENTER events, activates the matching Emula card,
 * and schedules a stop after the zone's configured duration.
 */
public final class GeoFenceReceiver extends BroadcastReceiver {
    private static final String ACTION_STOP = "dev.dunno.emula.action.GEO_STOP";
    private static final String EXTRA_CARD_ID = "card_id";
    private static final String EXTRA_ZONE_ID = "zone_id";
    private static final int STOP_REQ = 4402;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (ACTION_STOP.equals(intent.getAction())) {
            handleStop(context, intent);
            return;
        }

        GeofencingEvent event = GeofencingEvent.fromIntent(intent);
        if (event == null || event.hasError()) {
            AppLog.warning("Geofencing event error: " +
                    (event != null ? event.getErrorCode() : "null"));
            return;
        }

        if (event.getGeofenceTransition() != Geofence.GEOFENCE_TRANSITION_ENTER) {
            return;
        }

        List<Geofence> triggering = event.getTriggeringGeofences();
        if (triggering == null || triggering.isEmpty()) return;

        // Prefer the first matching enabled zone (multiple zones supported)
        for (Geofence fence : triggering) {
            String zoneId = fence.getRequestId();
            GeoZone zone = null;
            for (GeoZone z : GeoZoneStore.getZones(context)) {
                if (z.getId().equals(zoneId) && z.getEnabled()) {
                    zone = z;
                    break;
                }
            }
            if (zone == null) continue;

            SavedCard card = findCardByName(context, zone.getCardName());
            if (card == null) {
                AppLog.warning("No card named \"" + zone.getCardName() + "\" for zone " + zone.getName());
                continue;
            }

            // Activate the card via the same path as shortcuts / tile
            try {
                context.startForegroundService(
                        BackgroundNfcService.command(context, card.id, false));
                AppLog.info("Geo zone \"" + zone.getName() + "\" activated card \"" + card.name + "\"");

                // Remember that this activation was geo-triggered so we only auto-stop our own card
                GeoActivationTracker.mark(context, card.id, zone.getId());

                scheduleStop(context, card.id, zone.getId(), zone.getDurationMin());
            } catch (RuntimeException e) {
                AppLog.warning("Could not start NFC service from geofence", e);
            }
            // Only activate the first matching zone to avoid rapid card switching
            break;
        }
    }

    private void handleStop(Context context, Intent intent) {
        String cardId = intent.getStringExtra(EXTRA_CARD_ID);
        String zoneId = intent.getStringExtra(EXTRA_ZONE_ID);
        if (cardId == null) return;

        if (!GeoActivationTracker.isStillGeoActive(context, cardId, zoneId)) {
            AppLog.info("Geo stop skipped – card was changed manually");
            return;
        }

        try {
            context.startForegroundService(BackgroundNfcService.command(context, null, true));
            GeoActivationTracker.clear(context);
            AppLog.info("Geo timer expired – restored standard NFC");
        } catch (RuntimeException e) {
            AppLog.warning("Could not stop NFC from geo timer", e);
        }
    }

    private static SavedCard findCardByName(Context context, String name) {
        for (SavedCard c : CardStore.getCards(context)) {
            if (c.name.equalsIgnoreCase(name.trim())) return c;
        }
        return null;
    }

    private static void scheduleStop(Context context, String cardId, String zoneId, int durationMin) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) return;

        Intent stop = new Intent(context, GeoFenceReceiver.class)
                .setAction(ACTION_STOP)
                .putExtra(EXTRA_CARD_ID, cardId)
                .putExtra(EXTRA_ZONE_ID, zoneId);

        PendingIntent pi = PendingIntent.getBroadcast(
                context,
                STOP_REQ,
                stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long triggerAt = SystemClock.elapsedRealtime() + durationMin * 60_000L;
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
        AppLog.info("Geo stop scheduled in " + durationMin + " min");
    }
}
