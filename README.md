# AR Duel

A two-phone shooting game for Android. The screen shows the real world through the camera with a pistol on top. Aim the crosshair at the other player and shoot; their phone loses health.

**Play:** install `ARDuel.apk` from the latest release on both phones, put them on the same Wi-Fi or one phone's hotspot, tap *Create game* on one and *Join game* on the other. No internet needed.

Head 50, body 25, arms and legs 15. 12 rounds per magazine. First to 5 wins. The volume keys also shoot.

The camera recognises *a person*, not *which* person: anyone under the crosshair counts as the other player.

- `Match.kt` rules, `Body.kt` hit zones, `Net.kt` phone-to-phone link, `Tracker.kt` person detection (ML Kit, on the phone), `GameView.kt` gun and HUD
- `art/` makes the gun frames (Blender) and sounds
- Every push to `main` runs the tests on an emulator and publishes a signed APK as `build-N`
