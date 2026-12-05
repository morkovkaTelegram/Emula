package dev.dunno.emula;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

import java.util.List;

/**
 * Geofence ENTER/EXIT → activate or stop the matching Emula card.
 * Timed zones schedule an exact alarm; hold-while-inside zones stop on EXIT.
 */
public final class GeoFenceReceiver extends BroadcastReceiver {
    private static final String ACTION_STOP = "dev.dunno.emula.action.GEO_STOP";
    private static final String ACTION_TICK = "dev.dunno.emula.action.GEO_TICK";
    private static final String EXTRA_CARD_ID = "card_id";
    private static final String EXTRA_ZONE_ID = "zone_id";
    private static final String EXTRA_END_ELAPSED = "end_elapsed";
    private static final int STOP_REQ = 4402;
    private static final int TICK_REQ = 4403;
    private static final int NOTIF_ID = 4404;
    private static final String CHANNEL = "geo_timer";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            handleStop(context, intent);
            return;
        }
        if (ACTION_TICK.equals(action)) {
            handleTick(context, intent);
            return;
        }

        GeofencingEvent event = GeofencingEvent.fromIntent(intent);
        if (event == null || event.hasError()) {
            AppLog.warning("Geofencing event error: " +
                    (event != null ? event.getErrorCode() : "null"));
            return;
        }

        int transition = event.getGeofenceTransition();
        List<Geofence> triggering = event.getTriggeringGeofences();
        if (triggering == null || triggering.isEmpty()) return;

        if (transition == Geofence.GEOFENCE_TRANSITION_ENTER) {
            for (Geofence fence : triggering) {
                if (handleEnter(context, fence.getRequestId())) break;
            }
        } else if (transition == Geofence.GEOFENCE_TRANSITION_EXIT) {
            for (Geofence fence : triggering) {
                handleExit(context, fence.getRequestId());
            }
        }
    }

    private boolean handleEnter(Context context, String zoneId) {
        GeoZone zone = findZone(context, zoneId);
        if (zone == null || !zone.getEnabled()) return false;

        SavedCard card = findCardByName(context, zone.getCardName());
        if (card == null) {
            AppLog.warning("No card named \"" + zone.getCardName() + "\" for zone " + zone.getName());
            return false;
        }

        try {
            context.startForegroundService(BackgroundNfcService.command(context, card.id, false));
            AppLog.info("Geo zone \"" + zone.getName() + "\" activated card \"" + card.name + "\"");
            GeoActivationTracker.mark(context, card.id, zone.getId());

            if (zone.getHoldWhileInside()) {
                cancelStop(context);
                cancelTick(context);
                cancelNotif(context);
                if (zone.getNotifyRemaining()) {
                    showStickyNotification(context, card.name, zone.getName(), -1);
                }
            } else {
                long endElapsed = SystemClock.elapsedRealtime() + zone.getDurationMin() * 60_000L;
                scheduleStop(context, card.id, zone.getId(), zone.getDurationMin());
                if (zone.getNotifyRemaining()) {
                    showStickyNotification(context, card.name, zone.getName(), zone.getDurationMin());
                    scheduleTick(context, card.id, zone.getId(), endElapsed);
                }
            }
            return true;
        } catch (RuntimeException e) {
            AppLog.warning("Could not start NFC service from geofence", e);
            return false;
        }
    }

    private void handleExit(Context context, String zoneId) {
        GeoZone zone = findZone(context, zoneId);
        if (zone == null) return;
        if (!zone.getHoldWhileInside()) return; // timed zones ignore exit

        String active = CardSession.getActiveCardId();
        if (active == null) return;
        if (!GeoActivationTracker.isStillGeoActive(context, active, zoneId)) return;

        try {
            context.startForegroundService(BackgroundNfcService.command(context, null, true));
            GeoActivationTracker.clear(context);
            cancelNotif(context);
            AppLog.info("Left zone \"" + zone.getName() + "\" – restored standard NFC");
        } catch (RuntimeException e) {
            AppLog.warning("Could not stop NFC on geo exit", e);
        }
    }

    private void handleStop(Context context, Intent intent) {
        String cardId = intent.getStringExtra(EXTRA_CARD_ID);
        String zoneId = intent.getStringExtra(EXTRA_ZONE_ID);
        if (cardId == null) return;

        cancelTick(context);
        cancelNotif(context);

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

    private void handleTick(Context context, Intent intent) {
        String cardId = intent.getStringExtra(EXTRA_CARD_ID);
        String zoneId = intent.getStringExtra(EXTRA_ZONE_ID);
        long endElapsed = intent.getLongExtra(EXTRA_END_ELAPSED, 0L);
        if (cardId == null || zoneId == null) return;

        if (!GeoActivationTracker.isStillGeoActive(context, cardId, zoneId)) {
            cancelNotif(context);
            cancelTick(context);
            return;
        }

        long remainingMs = endElapsed - SystemClock.elapsedRealtime();
        if (remainingMs <= 0) {
            cancelNotif(context);
            return;
        }
        int remainingMin = (int) Math.ceil(remainingMs / 60_000.0);
        GeoZone zone = findZone(context, zoneId);
        SavedCard card = findCardByName(context, zone != null ? zone.getCardName() : "");
        String cardName = card != null ? card.name : cardId;
        String zoneName = zone != null ? zone.getName() : zoneId;
        showStickyNotification(context, cardName, zoneName, remainingMin);
        scheduleTick(context, cardId, zoneId, endElapsed);
    }

    private static GeoZone findZone(Context context, String zoneId) {
        for (GeoZone z : GeoZoneStore.getZones(context)) {
            if (z.getId().equals(zoneId)) return z;
        }
        return null;
    }

    private static SavedCard findCardByName(Context context, String name) {
        if (name == null) return null;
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
                context, STOP_REQ, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        long triggerAt = SystemClock.elapsedRealtime() + durationMin * 60_000L;
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi);
        AppLog.info("Geo stop scheduled in " + durationMin + " min");
    }

    private static void scheduleTick(Context context, String cardId, String zoneId, long endElapsed) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) return;
        long remaining = endElapsed - SystemClock.elapsedRealtime();
        if (remaining <= 0) return;

        Intent tick = new Intent(context, GeoFenceReceiver.class)
                .setAction(ACTION_TICK)
                .putExtra(EXTRA_CARD_ID, cardId)
                .putExtra(EXTRA_ZONE_ID, zoneId)
                .putExtra(EXTRA_END_ELAPSED, endElapsed);

        PendingIntent pi = PendingIntent.getBroadcast(
                context, TICK_REQ, tick,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Update once a minute
        long next = SystemClock.elapsedRealtime() + Math.min(60_000L, remaining);
        am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, next, pi);
    }

    private static void cancelStop(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) return;
        Intent stop = new Intent(context, GeoFenceReceiver.class).setAction(ACTION_STOP);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, STOP_REQ, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    private static void cancelTick(Context context) {
        AlarmManager am = context.getSystemService(AlarmManager.class);
        if (am == null) return;
        Intent tick = new Intent(context, GeoFenceReceiver.class).setAction(ACTION_TICK);
        PendingIntent pi = PendingIntent.getBroadcast(
                context, TICK_REQ, tick,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    private static void cancelNotif(Context context) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm != null) nm.cancel(NOTIF_ID);
    }

    private static void showStickyNotification(Context context, String cardName, String zoneName, int remainingMin) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;
        if (context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            return;
        }

        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, context.getString(R.string.geo_timer_channel),
                NotificationManager.IMPORTANCE_LOW));

        String text;
        if (remainingMin < 0) {
            text = context.getString(R.string.geo_notif_hold, cardName, zoneName);
        } else {
            text = context.getString(R.string.geo_notif_remaining, cardName, remainingMin);
        }

        Intent open = new Intent(context, GeoZonesActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(
                context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_card_24)
                .setContentTitle(context.getString(R.string.geo_title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .build();
        nm.notify(NOTIF_ID, notification);
    }
}
