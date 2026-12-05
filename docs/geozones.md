# Geozones

Automatically activate a saved Emula card when you enter a geographic area.

## Open from the app

**Menu (three dots) → Geozones**  
(CI builds apply `patches/geozones-menu.patch` so the item is present in the APK.)

Or via ADB:

```sh
adb shell am start -n dev.dunno.emula.debug/.GeoZonesActivity
```

## Modes per zone

| Mode | Behaviour |
|------|-----------|
| **Timer (default)** | On enter → activate card → after N minutes → restore normal NFC |
| **Hold while inside** | On enter → activate card → on leave → restore normal NFC |

Optional: **Show remaining time notification** (updates every minute for timed zones).

## JSON export / import

- **Export JSON** — copies the full zone list to the clipboard and shows it.
- **Import JSON** — paste JSON; choose **Merge** (upsert by id) or **Replace all**.

Format:

```json
{
  "version": 1,
  "zones": [
    {
      "id": "uuid",
      "name": "Home",
      "cardName": "Home",
      "lat": 55.75,
      "lng": 37.62,
      "radiusM": 120,
      "durationMin": 10,
      "enabled": true,
      "holdWhileInside": false,
      "notifyRemaining": true
    }
  ]
}
```

A bare JSON array of zones is also accepted.

## Requirements

- Location permission (Fine + Background / “Allow all the time”)
- Card **name** must match a saved Emula card (case-insensitive)
- Feature toggle enabled on the Geozones screen

## Privacy

All zone data stays on the device. No coordinates are uploaded.
