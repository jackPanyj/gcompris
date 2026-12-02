# GCompris TV edition

This fork adapts [GCompris](https://gcompris.net) (KDE's educational suite for
children) to **Android TV**, so it can be played with a regular TV remote:
D-pad + OK + Back, no mouse or touchscreen.

## What changed

| Area | Change |
|---|---|
| Launcher | Shows on the TV home screen (`LEANBACK_LAUNCHER` + banner); touchscreen not required. |
| OK key | The remote's OK (`DPAD_CENTER`) is delivered as Enter, which GCompris already handles everywhere. |
| Main menu | Arrow keys move between the section bar, the category bar and the activity grid (no Tab key needed). Moving along the section/category bar opens it. |
| Remote cursor | Activities that only understand mouse/touch get an on-screen cursor: arrows move it, **OK** clicks, **hold OK** grabs and **OK again** drops (drag & drop). Touches are injected as real touch events. |
| Automatic switch | Activities that can be played with arrows + OK alone (no Tab, Space or typing) are listed in `src/core/main.qml` (`tvKeyboardActivities`); every other activity turns the cursor on automatically. The **Menu** key toggles it by hand. |
| Typing | Activities that need letters or digits use the TV's own input method: click the activity with the cursor and the system keyboard appears (tested with Sogou TV IME). |
| Chinese | Simplified Chinese is enabled; missing strings were filled from the Traditional Chinese translation (converted with OpenCC), bringing it from 66% to 90%. |
| Build | Android builds now work from a macOS host (NDK host tag, Box2D, data directory layout). |

The cursor is only active on TV devices (UI mode television, leanback, or no
touchscreen); phones and tablets behave exactly like upstream.

## Build

See `tools/android_build_tv_apk.sh` for the one-time Qt setup, then:

```sh
tools/android_build_tv_apk.sh            # build bb-tv/gcompris-tv.apk
tools/android_build_tv_apk.sh <device>   # build, install and start via adb
```

Tested on a Xiaomi MiTV (Android 9, armeabi-v7a, 1080p).
