# Geozones

Automatically activate a saved Emula card when you enter a geographic area, keep it active for a fixed number of minutes, then restore normal NFC.

## Requirements

- Location permission (Fine + Background / “Allow all the time”)
- At least one saved card whose **name** matches the zone’s card name (case-insensitive)
- Feature toggle enabled in the Geozones screen

## How to open

From a computer with ADB:

```sh
adb shell am start -n dev.dunno.emula/.GeoZonesActivity
# or debug build:
adb shell am start -n dev.dunno.emula.debug/.GeoZonesActivity
```

A menu entry will be added in a follow-up release.

## Creating a zone

1. Open Geozones.
2. Turn the feature **On** and grant location permissions.
3. Tap **Add zone**.
4. Enter:
   - **Zone name** – e.g. `Home`, `College`
   - **Card name** – must match an existing card (e.g. `Home`)
   - **Duration** – 1–180 minutes (strict timer)
   - **Radius** – 30–5000 metres
5. On the map: drag the pin or tap to set the centre; adjust radius with the field or by dragging.
6. Save.

Multiple zones are supported. When several zones trigger at once, the first matching one is used.

## Behaviour

- On **ENTER** the circular region → the matching card is activated via the same path as shortcuts/tiles.
- After exactly **N minutes** → standard NFC is restored (only if the card was not manually changed in the meantime).
- Leaving the zone early does **not** stop the timer (strict duration as requested).

## Privacy

All zone data stays on the device. No coordinates are uploaded. Geofencing uses the Play Services Location library for efficient background monitoring.
