package dev.dunno.emula;

import android.graphics.drawable.Icon;
import android.nfc.NfcAdapter;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Quick Settings tile behaviour mirrors Private DNS QS:
 * <ul>
 *   <li>Tap — cycle Off → card₁ → card₂ → … → Off</li>
 *   <li>Long-press — opens {@link CardTilePreferencesActivity} to pick a card</li>
 * </ul>
 */
public final class CardTileService extends TileService {
    private static volatile WeakReference<CardTileService> listening = new WeakReference<>(null);

    static CardTileService listeningService() { return listening.get(); }

    @Override public void onCreate() {
        super.onCreate();
        AppLog.info("QS event=create");
    }

    static void refreshListening() {
        CardTileService service = listeningService();
        if (service == null) return;
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            service.renderTile();
            return;
        }
        service.getMainExecutor().execute(() -> {
            if (listeningService() == service) service.renderTile();
        });
    }

    @Override public void onStartListening() {
        super.onStartListening();
        AppLog.info("QS event=listening_start");
        listening = new WeakReference<>(this);
        renderTile();
    }

    @Override public void onStopListening() {
        AppLog.info("QS event=listening_stop");
        releaseListening();
        super.onStopListening();
    }

    @Override public void onDestroy() {
        releaseListening();
        super.onDestroy();
    }

    private void releaseListening() {
        if (listeningService() == this) listening = new WeakReference<>(null);
    }

    private void renderTile() {
        Tile tile = getQsTile();
        if (tile == null) return;
        List<SavedCard> cards = CardStore.getCards(this);
        String activeId = CardSession.getActiveCardId();
        SavedCard active = QuickCardPolicy.find(cards, activeId);
        SavedCard shown = active != null ? active
                : QuickCardPolicy.tileCard(cards, null, QuickAccess.lastCard(this));

        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(this);
        boolean enabled = adapter != null && adapter.isEnabled();
        boolean isActive = enabled && active != null;

        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_card_24));
        if (PhoneNfcRuntime.get(this).isBusy()) {
            tile.setLabel(getText(R.string.app_name));
            tile.setSubtitle(getText(R.string.background_working));
        } else if (!enabled) {
            tile.setLabel(getText(R.string.app_name));
            tile.setSubtitle(getText(R.string.quick_nfc_off));
        } else if (isActive) {
            tile.setLabel(active.name);
            tile.setSubtitle(getText(R.string.quick_active));
        } else if (shown != null) {
            tile.setLabel(shown.name);
            tile.setSubtitle(getText(R.string.quick_inactive));
        } else {
            tile.setLabel(getText(R.string.app_name));
            tile.setSubtitle(getText(R.string.quick_choose_card));
        }
        tile.setState(isActive ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setContentDescription(getString(R.string.quick_tile_description,
                shown == null ? getString(R.string.quick_choose_card) : shown.name,
                getString(isActive ? R.string.quick_active : R.string.quick_inactive)));
        tile.updateTile();
        AppLog.info("QS event=render state=" + tile.getState()
                + " busy=" + PhoneNfcRuntime.get(this).isBusy()
                + " active=" + (active != null ? active.name : "none"));
    }

    @Override public void onClick() {
        super.onClick();
        boolean locked = isLocked();
        AppLog.info("QS event=click locked=" + locked);
        Runnable launch = this::cycleOrOpen;
        if (locked) unlockAndRun(launch);
        else launch.run();
    }

    private void cycleOrOpen() {
        long started = android.os.SystemClock.elapsedRealtime();
        PhoneNfcRuntime runtime = PhoneNfcRuntime.get(this);
        PhoneNfcSession.Reason reason = runtime.quickProblem(null);
        AppLog.info("QS event=preflight reason=" + (reason == null ? "READY" : reason.name())
                + " duration_ms=" + (android.os.SystemClock.elapsedRealtime() - started));

        if (reason == PhoneNfcSession.Reason.BUSY) {
            android.widget.Toast.makeText(this, R.string.background_busy, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        if (reason != null) {
            startActivityAndCollapse(QuickAccess.pending(this, QuickAccess.tileIntent(this, false), 0));
            return;
        }

        List<SavedCard> cards = CardStore.getCards(this);
        if (cards.isEmpty()) {
            startActivityAndCollapse(QuickAccess.pending(this, QuickAccess.tileIntent(this, true), 0));
            return;
        }

        SavedCard next = QuickCardPolicy.cycleNext(cards, CardSession.getActiveCardId());
        try {
            if (next == null) {
                startForegroundService(BackgroundNfcService.command(this, null, true));
                AppLog.info("QS event=cycle → off");
            } else {
                QuickAccess.remember(this, next);
                startForegroundService(BackgroundNfcService.command(this, next.id, false));
                AppLog.info("QS event=cycle → " + next.name);
            }
            getMainExecutor().execute(this::renderTile);
        } catch (RuntimeException failure) {
            AppLog.warning("QS cycle failed", failure);
            startActivityAndCollapse(QuickAccess.pending(this, QuickAccess.tileIntent(this, false), 0));
        }
    }
}
