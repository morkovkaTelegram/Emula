# Installing Emula (this fork)

## Download

1. Open [Actions](../../actions) → latest green **Build Emula** run.
2. Download the artifact:
   - **Emula-debug** — package `dev.dunno.emula.debug` (easiest for testing)
   - **Emula-release** — package `dev.dunno.emula` (signed with the fork CI key)

## Install

```sh
# Debug build
adb install -r app-debug.apk
adb shell pm grant dev.dunno.emula.debug android.permission.WRITE_SECURE_SETTINGS

# Release build
adb install -r app-release.apk
adb shell pm grant dev.dunno.emula android.permission.WRITE_SECURE_SETTINGS
```

Without the `pm grant` step, cards cannot be activated (UID emulation needs `WRITE_SECURE_SETTINGS`).

## Open Geozones

```sh
# Debug
adb shell am start -n dev.dunno.emula.debug/.GeoZonesActivity

# Release
adb shell am start -n dev.dunno.emula/.GeoZonesActivity
```

## Signing note

Release APKs from CI are signed with a **personal-fork key** (`signing/emula-ci.keystore.b64`), not the original Emula Play Store key.  
That is intentional: this fork is for local/geo experiments. Do not publish these APKs as an update over the official Play build.
