package dev.dunno.emula;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Opened by a long-press on the Quick Settings tile
 * ({@code android.service.quicksettings.action.QS_TILE_PREFERENCES}).
 *
 * Shows a compact card picker (like Private DNS QS “Select DNS”), then
 * activates the chosen card or restores standard NFC.
 */
public final class CardTilePreferencesActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        List<SavedCard> cards = CardStore.getCards(this);
        if (cards.isEmpty()) {
            Toast.makeText(this, R.string.quick_add_card_first, Toast.LENGTH_LONG).show();
            startActivity(new Intent(this, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
            return;
        }

        String activeId = CardSession.getActiveCardId();

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(list);

        // “Off” / standard NFC
        list.addView(row(
                getString(R.string.standard_nfc_restored),
                getString(R.string.quick_inactive),
                activeId == null,
                () -> activate(null)));

        for (SavedCard card : cards) {
            boolean selected = card.id.equals(activeId);
            list.addView(row(
                    card.name,
                    "UID " + card.uid,
                    selected,
                    () -> activate(card)));
        }

        new AlertDialog.Builder(this)
                .setTitle(R.string.quick_choose_card)
                .setView(scroll)
                .setNegativeButton(R.string.action_cancel, (d, w) -> finish())
                .setOnCancelListener(d -> finish())
                .setOnDismissListener(d -> {
                    if (!isFinishing()) finish();
                })
                .show();
    }

    private void activate(SavedCard card) {
        PhoneNfcRuntime runtime = PhoneNfcRuntime.get(this);
        PhoneNfcSession.Reason reason = runtime.quickProblem(null);
        if (reason == PhoneNfcSession.Reason.BUSY) {
            Toast.makeText(this, R.string.background_busy, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        if (reason != null) {
            // Fall back to full app UI which can explain permission / NFC off.
            startActivity(QuickAccess.tileIntent(this, card == null));
            finish();
            return;
        }
        try {
            if (card == null) {
                startForegroundService(BackgroundNfcService.command(this, null, true));
            } else {
                QuickAccess.remember(this, card);
                startForegroundService(BackgroundNfcService.command(this, card.id, false));
            }
            CardTileService.refreshListening();
        } catch (RuntimeException e) {
            AppLog.warning("QS pick failed", e);
            Toast.makeText(this, R.string.nfc_error, Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private LinearLayout row(String title, String subtitle, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackgroundColor(selected ? 0xFF2A3140 : Color.TRANSPARENT);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTextColor(Color.WHITE);
        if (selected) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        row.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(12);
        s.setTextColor(0xFF9AA0A6);
        s.setPadding(0, dp(2), 0, 0);
        row.addView(s);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.setLayoutParams(lp);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return row;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
