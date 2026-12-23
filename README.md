# Stremio Patches

[Morphe](https://morphe.software) patches for the Stremio Android app (`com.stremio.one`).

| Patch | What it does |
| --- | --- |
| Skip segments | Skips intros, recaps, credits and more using IntroDB and Anime-Skip, marks them on the seek bar, and offers an Undo. |
| Seek bar previews | Shows a frame of the video, the segment and the time above the seek bar while scrubbing. |
| Sync subtitles to speech | Finds the delay of addon subtitles by matching their lines with the voices in the video. |
| Disable promotions | Hides the popups that Stremio's servers send, such as seasonal addons, discounts and announcements. |
| Disable update check | Stops the app from looking for updates and asking to install them. Only the 2.8.0 betas do that. |
| Install as a separate app | Off by default. Installs beside the original Stremio as "Stremio Patches", with its own sign-in. |

Supported versions: **2.8.0-beta.2**, **2.8.0-beta.1** and **2.7.1**.

This is an unofficial project. It is not affiliated with or endorsed by Stremio, Morphe, IntroDB or Anime-Skip,
and it contains no part of the Stremio app. Patched apps are not provided: patch your own copy.

## Installing

1. Add the patches to Morphe Manager with the button below, or by the address of this repository:
   https://github.com/Viceroyy/stremio-morphe-patches

   <a href="https://morphe.software/add-source?github=Viceroyy/stremio-morphe-patches">
     <img src=".github/assets/add-to-morphe.svg" alt="Add to Morphe" height="48">
   </a>
2. Download a supported version of Stremio from its own server. Most phones need `arm64-v8a`.

   | Version | arm64-v8a | armeabi-v7a | x86_64 | x86 |
   | --- | --- | --- | --- | --- |
   | 2.8.0-beta.2 | [23945729](https://dl.strem.io/android/v2.8.0-beta.2-android/com.stremio.one-2.8.0-beta.2-23945729-arm64-v8a.apk) | [21848577](https://dl.strem.io/android/v2.8.0-beta.2-android/com.stremio.one-2.8.0-beta.2-21848577-armeabi-v7a.apk) | [24994305](https://dl.strem.io/android/v2.8.0-beta.2-android/com.stremio.one-2.8.0-beta.2-24994305-x86_64.apk) | [22897153](https://dl.strem.io/android/v2.8.0-beta.2-android/com.stremio.one-2.8.0-beta.2-22897153-x86.apk) |
   | 2.8.0-beta.1 | [23945728](https://dl.strem.io/android/v2.8.0-beta.1-android/com.stremio.one-2.8.0-beta.1-23945728-arm64-v8a.apk) | [21848576](https://dl.strem.io/android/v2.8.0-beta.1-android/com.stremio.one-2.8.0-beta.1-21848576-armeabi-v7a.apk) | [24994304](https://dl.strem.io/android/v2.8.0-beta.1-android/com.stremio.one-2.8.0-beta.1-24994304-x86_64.apk) | [22897152](https://dl.strem.io/android/v2.8.0-beta.1-android/com.stremio.one-2.8.0-beta.1-22897152-x86.apk) |
   | 2.7.1 | [23845729](https://dl.strem.io/android/v2.7.1-android/com.stremio.one-2.7.1-23845729-arm64-v8a.apk) | [21748577](https://dl.strem.io/android/v2.7.1-android/com.stremio.one-2.7.1-21748577-armeabi-v7a.apk) | [24894305](https://dl.strem.io/android/v2.7.1-android/com.stremio.one-2.7.1-24894305-x86_64.apk) | [22797153](https://dl.strem.io/android/v2.7.1-android/com.stremio.one-2.7.1-22797153-x86.apk) |

3. Patch and install it with Morphe Manager. To keep the original Stremio, also select "Install as a
   separate app".

## Settings

The settings are in Stremio's own settings. In the 2.8.0 betas they are a page of their own, **Patches**,
below Playback. In 2.7.1, which has all settings on one page, they are a section below Advanced. Changes
apply at once.

## Good to know

- A patched app has another signature than the original, so Android cannot install it over the original.
  Uninstall the original first and sign in again afterwards, or turn on "Install as a separate app".
- Anime-Skip's last segment of an episode has no end. Credits, previews and post-credits scenes are skipped
  to the end then. Any other kind is ignored if IntroDB has segments too, and otherwise lasts one second.
- Previews and subtitle sync read the stream through a connection of their own. A sync downloads up to
  four minutes of the stream, and checks again every ten minutes of playback.
- Previews need a stream that Android itself can decode. Without one, the card shows only the time.
- Subtitles inside the video are in sync already, so only addon subtitles are matched. A delay changed
  by hand is left alone.
- "Disable promotions" hides every popup of that kind, so announcements from Stremio do not show either.

## Privacy

The patches have no server, analytics or account of their own. With their features on, the app contacts:

- **IntroDB** (`api.introdb.app`): the IMDb ID, season and episode of the video.
- **Anime-Skip** (`api.anime-skip.com`): the AniList ID and episode of the video, and your client ID if you set one.
- **ARM** (`arm.haglund.dev`): the IMDb or Kitsu ID of the video, to find its AniList ID.
- The addons and streams that Stremio already uses, for metadata, previews and subtitle sync.

Like any server, these also see your IP address. "Use IntroDB" and "Use Anime-Skip" turn the first three off.
Speech is matched on the device, and no audio leaves it.

## Troubleshooting

What the sources answered, and what the previews and the subtitle sync are doing, is logged on request:

```bash
adb shell setprop log.tag.StremioPatches DEBUG
```

```bash
adb logcat -s StremioPatches
```

The log names the videos you play, and an error can name the server of an addon or stream. Check it before you
share it.

## Building

Needs JDK 21 and the Android SDK (`ANDROID_HOME`).

```bash
./gradlew :patches:buildAndroid
```

The bundle is written to `patches/build/libs/patches-<version>.mpp`. Unit tests of the extension:

```bash
./gradlew :extensions:extension:testDebugUnitTest
```

Changes go to the `dev` branch, with [conventional commit](https://www.conventionalcommits.org) messages.
Releases are made by the [release workflow](.github/workflows/release.yml): `feat:` and `fix:` commits become a
pre-release on `dev` and a stable release on `main`.

## How it is built

- `patches/` finds the places in the app and changes them. The app is obfuscated, so everything is found by
  strings, resources, signatures and the keys Compose generates, never by an obfuscated name.
- `extensions/extension/` is the code added to the app. It talks to the app through the interfaces in `bridge/`,
  which the patches implement on the app's own classes.
- `extensions/extension/stub/` declares the app classes that keep their names. It is not packaged.

## License

Copyright (C) 2026 Viceroyy. [GPLv3](LICENSE), with the additional terms in [NOTICE](NOTICE). Based on the
[Morphe patches template](https://github.com/MorpheApp/morphe-patches-template).
