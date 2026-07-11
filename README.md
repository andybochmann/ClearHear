# ClearHear

An Android app that relays your phone's microphone to your Bluetooth headphones — a personal "remote microphone" for conferences, lectures, and noisy rooms. Place the phone near the speaker at the front of the room and hear them clearly through your earbuds in the back row.

Built for and tested against a Pixel 10 Pro + Pixel Buds Pro 2, but works on any Android 12+ (API 31) device with Bluetooth or wired headphones.

## Features

- **Live mic relay** — captures phone microphone audio and streams it to connected Bluetooth headphones (prefers LE Audio, falls back to classic A2DP, then wired/USB headphones).
- **Volume boost** — software gain from 0% to 400% with a soft limiter, on top of the normal headphone media volume.
- **Voice boost** — one switch that isolates speech from background noise:
  - hardware noise suppression + automatic gain control (Pixel devices have good implementations of both),
  - a 140 Hz high-pass filter to cut room rumble and HVAC noise,
  - an adjustable presence boost around 3 kHz for speech intelligibility,
  - a noise gate with adjustable threshold that mutes steady background noise between words.
- **Low-latency tuned** — 10 ms processing frames, minimum-size output buffer, and the low-latency `VOICE_RECOGNITION` capture path. The status card shows whether your headphones are on LE Audio (low latency) or classic A2DP (adds ~0.1–0.2 s — enable LE Audio for the device in Bluetooth settings if supported).
- **Settings persist** — volume, voice boost, and advanced tuning survive app restarts.
- **Runs in your pocket** — a foreground service keeps the relay alive with the screen off; stop it from the notification.
- **Quick Settings tile** — add ClearHear to the notification-shade quick settings to start/stop without opening the app (starting opens the app briefly, since Android only allows mic capture to begin in the foreground).
- **Feedback protection** — the relay refuses to start without headphones connected and stops automatically if they disconnect, so audio never loops through the phone speaker.

## Installing

Every push builds the app via GitHub Actions and publishes the APK to the [**Releases**](../../releases) page — on your phone, open the latest release, download `clearhear.apk`, and install it (allow "install unknown apps" if prompted).

Debug and release APKs are also available as workflow artifacts under the **Actions** tab (those require a GitHub login and expire after 90 days).

All APKs are signed with a debug key — fine for personal use, but replace the signing config in `app/build.gradle.kts` before any wider distribution.

## Using it

1. Connect your Bluetooth headphones (e.g. Pixel Buds Pro 2).
2. Open ClearHear and tap **Start listening** (grant microphone, Bluetooth, and notification permissions on first run).
3. Place the phone near whoever you want to hear — closer is dramatically better for signal-to-noise ratio.
4. Adjust the volume slider, and flip on **Voice boost** in noisy rooms.

Notes:

- Bluetooth adds roughly 0.1–0.3 s of latency; LE Audio is far lower than classic A2DP. Check the status card while relaying — if it says A2DP, try enabling LE Audio for your headphones in the phone's Bluetooth device settings. Some lip-sync offset when watching the speaker is inherent to Bluetooth audio.
- Keep the phone's microphone unobstructed (don't leave it face-down on soft material).
- The relay uses the *media* audio stream, so headphone volume controls work normally.

## Building locally

Requires JDK 17 and the Android SDK (API 35):

```
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

## Architecture

- `MainActivity.kt` — Jetpack Compose UI (start/stop, volume slider, voice boost switch, status).
- `AudioRelayService.kt` — foreground service (microphone type); picks the output device, guards against speaker feedback, hosts the audio engine.
- `audio/AudioEngine.kt` — dedicated audio thread: `AudioRecord` (48 kHz mono) → DSP → `AudioTrack` routed to the headphones via `setPreferredDevice`.
- `audio/Dsp.kt` — RBJ biquad filters (high-pass, peaking EQ), noise gate, soft clipper.
- `RelayController.kt` — shared state (`StateFlow`) between UI and audio thread; gain/voice-boost changes apply instantly without restarting the stream.
