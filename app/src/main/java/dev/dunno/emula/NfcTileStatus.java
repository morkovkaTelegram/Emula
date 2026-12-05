package dev.dunno.emula;

import android.content.Context;
import android.nfc.NfcAdapter;

/** Shared user-facing NFC state used by Quick Settings and the home-screen widget. */
final class NfcTileStatus {
    final SavedCard card;
    final boolean active;
    final int message;
    final int widgetMessage;

    private NfcTileStatus(SavedCard card, boolean active, int message, int widgetMessage) {
        this.card = card;
        this.active = active;
        this.message = message;
        this.widgetMessage = widgetMessage;
    }

    static NfcTileStatus resolve(Context context, SavedCard card, boolean busy) {
        NfcAdapter adapter = NfcAdapter.getDefaultAdapter(context);
        boolean enabled = adapter != null && adapter.isEnabled();
        boolean active = enabled && card != null && CardSession.isActive(card.id);
        int message = busy ? R.string.background_working
                : !enabled ? R.string.quick_nfc_off
                : card == null ? R.string.quick_choose_card
                : active ? R.string.quick_active : R.string.quick_inactive;
        int widgetMessage = busy ? R.string.background_working
                : !enabled ? R.string.quick_nfc_off
                : card == null ? R.string.quick_widget_choose
                : active ? R.string.quick_widget_active : R.string.quick_widget_inactive;
        return new NfcTileStatus(card, active, message, widgetMessage);
    }
}
