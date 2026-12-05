package dev.dunno.emula;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Manage circular geofences that automatically activate Emula cards.
 */
public final class GeoZonesActivity extends Activity {

    private static final int REQ_FINE = 9101;
    private static final int REQ_BACKGROUND = 9102;

    private LinearLayout listContainer;
    private Switch featureSwitch;
    private TextView statusText;
    private double pendingLat = 55.75, pendingLng = 37.62;
    private float pendingRadius = 150f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.geo_title);

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout toggleRow = new LinearLayout(this);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView toggleLabel = new TextView(this);
        toggleLabel.setText(R.string.geo_enable);
        toggleLabel.setTextSize(16);
        toggleLabel.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        featureSwitch = new Switch(this);
        featureSwitch.setChecked(GeoZoneStore.isFeatureEnabled(this));
        featureSwitch.setOnCheckedChangeListener((btn, checked) -> onFeatureToggled(checked));
        toggleRow.addView(toggleLabel);
        toggleRow.addView(featureSwitch);
        root.addView(toggleRow);

        statusText = new TextView(this);
        statusText.setTextSize(13);
        statusText.setPadding(0, dp(4), 0, dp(12));
        root.addView(statusText);
        updateStatus();

        TextView hint = new TextView(this);
        hint.setText(R.string.geo_hint);
        hint.setTextSize(13);
        hint.setAlpha(0.7f);
        hint.setPadding(0, 0, 0, dp(12));
        root.addView(hint);

        TextView listHeader = new TextView(this);
        listHeader.setText(R.string.geo_zones_header);
        listHeader.setTextSize(15);
        listHeader.setPadding(0, dp(8), 0, dp(6));
        root.addView(listHeader);

        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        Button addBtn = new Button(this);
        addBtn.setText(R.string.geo_add_zone);
        addBtn.setOnClickListener(v -> openEditor(null));
        root.addView(addBtn);

        LinearLayout io = new LinearLayout(this);
        io.setOrientation(LinearLayout.HORIZONTAL);
        io.setPadding(0, dp(8), 0, 0);
        Button exportBtn = new Button(this);
        exportBtn.setText(R.string.geo_export_json);
        exportBtn.setOnClickListener(v -> exportZones());
        Button importBtn = new Button(this);
        importBtn.setText(R.string.geo_import_json);
        importBtn.setOnClickListener(v -> importZones());
        io.addView(exportBtn);
        io.addView(importBtn);
        root.addView(io);

        refreshList();
    }

    private void onFeatureToggled(boolean checked) {
        if (checked) {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                }, REQ_FINE);
                return;
            }
            requestBackgroundIfNeeded();
        } else {
            GeoZoneStore.setFeatureEnabled(this, false);
            GeoFenceManager.clear(this);
            updateStatus();
            Toast.makeText(this, R.string.geo_feature_off, Toast.LENGTH_SHORT).show();
        }
    }

    private void requestBackgroundIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= 29 &&
                checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_BACKGROUND);
        } else {
            enableFeature();
        }
    }

    private void enableFeature() {
        GeoZoneStore.setFeatureEnabled(this, true);
        GeoFenceManager.refresh(this);
        updateStatus();
        Toast.makeText(this, R.string.geo_feature_on, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_FINE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                requestBackgroundIfNeeded();
            } else {
                Toast.makeText(this, R.string.geo_permission_denied, Toast.LENGTH_LONG).show();
                featureSwitch.setChecked(false);
            }
        } else if (requestCode == REQ_BACKGROUND) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                enableFeature();
            } else {
                Toast.makeText(this, R.string.geo_background_hint, Toast.LENGTH_LONG).show();
                featureSwitch.setChecked(false);
            }
        }
    }

    private void updateStatus() {
        boolean on = GeoZoneStore.isFeatureEnabled(this);
        int count = 0;
        for (GeoZone z : GeoZoneStore.getZones(this)) if (z.getEnabled()) count++;
        statusText.setText(getString(R.string.geo_status, on ? getString(R.string.geo_on) : getString(R.string.geo_off), count));
    }

    private void refreshList() {
        listContainer.removeAllViews();
        List<GeoZone> zones = GeoZoneStore.getZones(this);
        if (zones.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(R.string.geo_empty);
            empty.setAlpha(0.6f);
            listContainer.addView(empty);
            return;
        }
        for (GeoZone z : zones) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(10), dp(10), dp(10));
            row.setBackgroundColor(0xFF1E2228);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);

            TextView title = new TextView(this);
            title.setText(z.getName() + (z.getEnabled() ? "" : " (off)"));
            title.setTextSize(16);
            title.setTextColor(0xFFE8EAED);
            row.addView(title);

            String mode = z.getHoldWhileInside()
                    ? getString(R.string.geo_mode_hold)
                    : getString(R.string.geo_mode_timer, z.getDurationMin());
            TextView detail = new TextView(this);
            detail.setText(getString(R.string.geo_zone_detail_v2, z.getCardName(), mode, (int) z.getRadiusM()));
            detail.setTextSize(13);
            detail.setTextColor(0xFF9AA0A6);
            row.addView(detail);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setPadding(0, dp(6), 0, 0);

            Button edit = new Button(this);
            edit.setText(R.string.menu_edit);
            edit.setOnClickListener(v -> openEditor(z));
            actions.addView(edit);

            Button del = new Button(this);
            del.setText(R.string.menu_delete);
            del.setOnClickListener(v -> confirmDelete(z));
            actions.addView(del);

            row.addView(actions);
            listContainer.addView(row);
        }
    }

    private void confirmDelete(GeoZone z) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.geo_delete_title)
                .setMessage(getString(R.string.geo_delete_message, z.getName()))
                .setPositiveButton(R.string.menu_delete, (d, w) -> {
                    GeoZoneStore.delete(this, z.getId());
                    GeoFenceManager.refresh(this);
                    refreshList();
                    updateStatus();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void exportZones() {
        String json = GeoZoneStore.exportJson(this);
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("emula-geozones", json));
            Toast.makeText(this, R.string.geo_export_copied, Toast.LENGTH_LONG).show();
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.geo_export_json)
                .setMessage(json)
                .setPositiveButton(R.string.action_close, null)
                .show();
    }

    private void importZones() {
        EditText input = new EditText(this);
        input.setHint(R.string.geo_import_hint);
        input.setMinLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);

        new AlertDialog.Builder(this)
                .setTitle(R.string.geo_import_json)
                .setView(input)
                .setPositiveButton(R.string.geo_import_merge, (d, w) -> doImport(input.getText().toString(), false))
                .setNeutralButton(R.string.geo_import_replace, (d, w) -> doImport(input.getText().toString(), true))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void doImport(String raw, boolean replace) {
        try {
            int n = GeoZoneStore.importJson(this, raw.trim(), replace);
            if (n == 0) {
                Toast.makeText(this, R.string.geo_import_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            GeoFenceManager.refresh(this);
            refreshList();
            updateStatus();
            Toast.makeText(this, getString(R.string.geo_import_done, n), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            AppLog.warning("Geo import failed", e);
            Toast.makeText(this, R.string.geo_import_failed, Toast.LENGTH_LONG).show();
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void openEditor(GeoZone existing) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(12), dp(16), dp(8));

        EditText nameInput = field(getString(R.string.geo_zone_name), existing != null ? existing.getName() : "");
        EditText cardInput = field(getString(R.string.geo_card_name), existing != null ? existing.getCardName() : "");
        EditText durationInput = field(getString(R.string.geo_duration), existing != null ? String.valueOf(existing.getDurationMin()) : "10");
        durationInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        EditText radiusInput = field(getString(R.string.geo_radius), existing != null ? String.valueOf((int) existing.getRadiusM()) : "150");
        radiusInput.setInputType(InputType.TYPE_CLASS_NUMBER);

        CheckBox holdBox = new CheckBox(this);
        holdBox.setText(R.string.geo_hold_while_inside);
        holdBox.setChecked(existing != null && existing.getHoldWhileInside());

        CheckBox notifyBox = new CheckBox(this);
        notifyBox.setText(R.string.geo_notify_remaining);
        notifyBox.setChecked(existing == null || existing.getNotifyRemaining());

        holdBox.setOnCheckedChangeListener((b, checked) -> durationInput.setEnabled(!checked));
        durationInput.setEnabled(!holdBox.isChecked());

        form.addView(label(R.string.geo_zone_name));
        form.addView(nameInput);
        form.addView(label(R.string.geo_card_name));
        form.addView(cardInput);
        form.addView(holdBox);
        form.addView(label(R.string.geo_duration));
        form.addView(durationInput);
        form.addView(notifyBox);
        form.addView(label(R.string.geo_radius));
        form.addView(radiusInput);

        WebView map = new WebView(this);
        map.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(260)));
        WebSettings ws = map.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        map.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onMapUpdate(double lat, double lng, double radius) {
                pendingLat = lat;
                pendingLng = lng;
                pendingRadius = (float) radius;
                runOnUiThread(() -> radiusInput.setText(String.valueOf((int) radius)));
            }
        }, "Android");
        map.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                double lat = existing != null ? existing.getLat() : 55.75;
                double lng = existing != null ? existing.getLng() : 37.62;
                float r = existing != null ? existing.getRadiusM() : 150f;
                pendingLat = lat;
                pendingLng = lng;
                pendingRadius = r;
                view.evaluateJavascript("initMap(" + lat + "," + lng + "," + r + ");", null);
            }
        });
        map.loadUrl("file:///android_asset/geo_map.html");
        form.addView(map);

        radiusInput.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) {
                try {
                    int r = Integer.parseInt(radiusInput.getText().toString().trim());
                    map.evaluateJavascript("setRadius(" + r + ");", null);
                } catch (NumberFormatException ignored) {}
            }
        });

        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? R.string.geo_add_zone : R.string.geo_edit_zone)
                .setView(scroll)
                .setPositiveButton(R.string.action_save, (d, w) -> {
                    String name = nameInput.getText().toString().trim();
                    String card = cardInput.getText().toString().trim();
                    int duration;
                    int radius;
                    try {
                        duration = Integer.parseInt(durationInput.getText().toString().trim());
                        radius = Integer.parseInt(radiusInput.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        Toast.makeText(this, R.string.geo_invalid_numbers, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (name.isEmpty() || card.isEmpty()) {
                        Toast.makeText(this, R.string.geo_name_required, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (duration < 1 || duration > 180 || radius < 30 || radius > 5000) {
                        Toast.makeText(this, R.string.geo_range_error, Toast.LENGTH_LONG).show();
                        return;
                    }
                    float finalRadius = pendingRadius > 0 ? pendingRadius : radius;
                    GeoZone zone = new GeoZone(
                            existing != null ? existing.getId() : GeoZoneStore.newId(),
                            name,
                            card,
                            pendingLat,
                            pendingLng,
                            finalRadius,
                            duration,
                            existing == null || existing.getEnabled(),
                            holdBox.isChecked(),
                            notifyBox.isChecked()
                    );
                    GeoZoneStore.upsert(this, zone);
                    GeoFenceManager.refresh(this);
                    refreshList();
                    updateStatus();
                    Toast.makeText(this, R.string.geo_saved, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private TextView label(int resId) {
        TextView t = new TextView(this);
        t.setText(resId);
        t.setTextSize(13);
        t.setPadding(0, dp(8), 0, dp(2));
        return t;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        return e;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
