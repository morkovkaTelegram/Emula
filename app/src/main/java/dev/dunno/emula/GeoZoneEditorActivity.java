package dev.dunno.emula;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Full-screen zone editor: map gets real touch events (not nested in a dialog ScrollView).
 */
public final class GeoZoneEditorActivity extends Activity {
    public static final String EXTRA_ZONE_ID = "zone_id";

    private WebView mapView;
    private EditText nameInput;
    private EditText cardInput;
    private EditText durationInput;
    private CheckBox holdBox;
    private CheckBox notifyBox;
    private TextView coordsText;

    private String zoneId;
    private boolean enabled = true;
    private double lat = 55.75;
    private double lng = 37.62;
    private float radiusM = 150f;
    private boolean mapReady;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle(R.string.geo_edit_zone);

        zoneId = getIntent().getStringExtra(EXTRA_ZONE_ID);
        GeoZone existing = null;
        if (zoneId != null) {
            for (GeoZone z : GeoZoneStore.getZones(this)) {
                if (z.getId().equals(zoneId)) {
                    existing = z;
                    break;
                }
            }
        }
        if (existing != null) {
            lat = existing.getLat();
            lng = existing.getLng();
            radiusM = existing.getRadiusM();
            enabled = existing.getEnabled();
        } else {
            zoneId = GeoZoneStore.newId();
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(15, 17, 21));
        setContentView(root);

        mapView = createMapView();
        root.addView(mapView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Bottom sheet-like form (does not cover the whole map)
        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackgroundColor(Color.argb(235, 24, 27, 33));
        sheet.setPadding(dp(14), dp(12), dp(14), dp(16));
        FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sheetLp.gravity = Gravity.TOP;
        root.addView(sheet, sheetLp);

        TextView title = new TextView(this);
        title.setText(existing == null ? R.string.geo_add_zone : R.string.geo_edit_zone);
        title.setTextSize(18);
        title.setTextColor(Color.WHITE);
        title.setPadding(0, 0, 0, dp(8));
        sheet.addView(title);

        nameInput = field(getString(R.string.geo_zone_name), existing != null ? existing.getName() : "");
        cardInput = field(getString(R.string.geo_card_name), existing != null ? existing.getCardName() : "");
        durationInput = field(getString(R.string.geo_duration),
                existing != null ? String.valueOf(existing.getDurationMin()) : "10");
        durationInput.setInputType(InputType.TYPE_CLASS_NUMBER);

        holdBox = new CheckBox(this);
        holdBox.setText(R.string.geo_hold_while_inside);
        holdBox.setTextColor(Color.WHITE);
        holdBox.setChecked(existing != null && existing.getHoldWhileInside());

        notifyBox = new CheckBox(this);
        notifyBox.setText(R.string.geo_notify_remaining);
        notifyBox.setTextColor(Color.WHITE);
        notifyBox.setChecked(existing == null || existing.getNotifyRemaining());

        holdBox.setOnCheckedChangeListener((b, checked) -> durationInput.setEnabled(!checked));
        durationInput.setEnabled(!holdBox.isChecked());

        sheet.addView(label(R.string.geo_zone_name));
        sheet.addView(nameInput);
        sheet.addView(label(R.string.geo_card_name));
        sheet.addView(cardInput);

        LinearLayout checks = new LinearLayout(this);
        checks.setOrientation(LinearLayout.VERTICAL);
        checks.addView(holdBox);
        checks.addView(notifyBox);
        sheet.addView(checks);

        sheet.addView(label(R.string.geo_duration));
        sheet.addView(durationInput);

        coordsText = new TextView(this);
        coordsText.setTextSize(12);
        coordsText.setTextColor(Color.rgb(154, 160, 166));
        coordsText.setPadding(0, dp(6), 0, dp(4));
        updateCoordsLabel();
        sheet.addView(coordsText);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(6), 0, 0);

        Button cancel = new Button(this);
        cancel.setText(R.string.action_cancel);
        cancel.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.rightMargin = dp(6);
        actions.addView(cancel, cLp);

        Button save = new Button(this);
        save.setText(R.string.action_save);
        save.setOnClickListener(v -> saveZone());
        actions.addView(save, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(actions);

        // Load map after layout so WebView has a real size
        mapView.post(() -> {
            mapView.loadUrl("file:///android_asset/geo_map.html");
        });
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface", "ClickableViewAccessibility"})
    private WebView createMapView() {
        WebView web = new WebView(this) {
            @Override
            public boolean onTouchEvent(MotionEvent event) {
                // Keep parent from stealing gestures while interacting with the map
                requestDisallowInterceptTouchEvent(true);
                return super.onTouchEvent(event);
            }
        };
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setGeolocationEnabled(true);
        // Better zoom / scale behavior inside Android WebView
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setSupportZoom(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);

        web.setBackgroundColor(Color.rgb(26, 29, 35));
        web.setWebChromeClient(new WebChromeClient());
        web.addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void onMapUpdate(double newLat, double newLng, double radius) {
                lat = newLat;
                lng = newLng;
                radiusM = (float) radius;
                runOnUiThread(() -> updateCoordsLabel());
            }

            @JavascriptInterface
            public void onMapMessage(String message) {
                runOnUiThread(() -> Toast.makeText(GeoZoneEditorActivity.this, message, Toast.LENGTH_SHORT).show());
            }
        }, "Android");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                mapReady = true;
                // Slight delay helps Leaflet measure container size on first paint
                view.postDelayed(() -> initMapJs(), 120);
            }
        });
        return web;
    }

    private void initMapJs() {
        if (mapView == null) return;
        String js = "initMap(" + lat + "," + lng + "," + radiusM + ");";
        mapView.evaluateJavascript(js, null);
        mapView.evaluateJavascript(
                "setTimeout(function(){ if (window.map) map.invalidateSize(true); }, 50);", null);
    }

    private void updateCoordsLabel() {
        if (coordsText == null) return;
        coordsText.setText(String.format(
                java.util.Locale.US,
                "Center %.5f, %.5f · radius %d m",
                lat, lng, Math.round(radiusM)));
    }

    private void saveZone() {
        String name = nameInput.getText().toString().trim();
        String card = cardInput.getText().toString().trim();
        int duration;
        try {
            duration = Integer.parseInt(durationInput.getText().toString().trim());
        } catch (NumberFormatException e) {
            Toast.makeText(this, R.string.geo_invalid_numbers, Toast.LENGTH_SHORT).show();
            return;
        }
        if (name.isEmpty() || card.isEmpty()) {
            Toast.makeText(this, R.string.geo_name_required, Toast.LENGTH_SHORT).show();
            return;
        }
        if (duration < 1 || duration > 180 || radiusM < 30f || radiusM > 5000f) {
            Toast.makeText(this, R.string.geo_range_error, Toast.LENGTH_LONG).show();
            return;
        }

        GeoZone zone = new GeoZone(
                zoneId,
                name,
                card,
                lat,
                lng,
                radiusM,
                duration,
                enabled,
                holdBox.isChecked(),
                notifyBox.isChecked()
        );
        GeoZoneStore.upsert(this, zone);
        GeoFenceManager.refresh(this);
        Toast.makeText(this, R.string.geo_saved, Toast.LENGTH_SHORT).show();
        setResult(RESULT_OK);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (mapView != null) {
            mapView.destroy();
            mapView = null;
        }
        super.onDestroy();
    }

    private TextView label(int resId) {
        TextView t = new TextView(this);
        t.setText(resId);
        t.setTextSize(12);
        t.setTextColor(Color.rgb(154, 160, 166));
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.rgb(120, 125, 130));
        e.setBackgroundColor(Color.rgb(36, 40, 48));
        e.setPadding(dp(10), dp(10), dp(10), dp(10));
        return e;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    public static Intent intent(Activity from, String zoneIdOrNull) {
        Intent i = new Intent(from, GeoZoneEditorActivity.class);
        if (zoneIdOrNull != null) i.putExtra(EXTRA_ZONE_ID, zoneIdOrNull);
        return i;
    }
}
