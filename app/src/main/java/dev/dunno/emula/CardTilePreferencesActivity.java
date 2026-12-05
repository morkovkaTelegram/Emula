package dev.dunno.emula;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

        list.addView(row(
                getString(R.string.quick_tile_off),
                getString(R.string.quick_tile_off_hint),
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
            Toast.makeText(this, PhoneNfcRuntime.message(this, e), Toast.LENGTH_SHORT).show();
        }
        finish();
    }

    private LinearLayout row(String title, String subtitle, boolean selected, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(selected ? themeColor(android.R.attr.colorAccent, 0xFF6750A4)
                : themeColor(android.R.attr.colorBackground, 0xFF292929));
        surface.setCornerRadius(dp(20));
        row.setBackground(surface);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> onClick.run());

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(18);
        t.setTextColor(selected ? readableOnAccent(themeColor(android.R.attr.colorAccent, 0xFF6750A4)) : Color.WHITE);
        if (selected) t.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(14);
        s.setTextColor(selected ? readableOnAccent(themeColor(android.R.attr.colorAccent, 0xFF6750A4)) : 0xFFB8B8C0);
        s.setPadding(0, dp(2), 0, 0);
        row.addView(s);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        row.setLayoutParams(lp);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        return row;
    }

    private int themeColor(int attribute, int fallback) {
        android.util.TypedValue value = new android.util.TypedValue();
        return getTheme().resolveAttribute(attribute, value, true) && value.type >= 28
                && value.type <= 31 ? value.data : fallback;
    }

    private int readableOnAccent(int color) {
        double luminance = (0.2126 * linear(Color.red(color))
                + 0.7152 * linear(Color.green(color)) + 0.0722 * linear(Color.blue(color)));
        return luminance > 0.42 ? Color.BLACK : Color.WHITE;
    }

    private double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
