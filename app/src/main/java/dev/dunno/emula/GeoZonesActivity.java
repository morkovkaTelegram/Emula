package dev.dunno.emula;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/**
 * Manage circular geofences that automatically activate Emula cards.
 * Zone geometry is edited on a full-screen map ({@link GeoZoneEditorActivity}).
 */
public final class GeoZonesActivity extends Activity {

    private static final int REQ_FINE = 9101;
    private static final int REQ_BACKGROUND = 9102;
    private static final int REQ_EDITOR = 9201;

    private LinearLayout listContainer;
    private Switch featureSwitch;
    private TextView statusText;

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

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_EDITOR && resultCode == RESULT_OK) {
            refreshList();
            updateStatus();
        }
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

    private void openEditor(GeoZone existing) {
        startActivityForResult(
                GeoZoneEditorActivity.intent(this, existing != null ? existing.getId() : null),
                REQ_EDITOR);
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

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
