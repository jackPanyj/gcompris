#!/bin/sh
# Build the TV edition APK (armeabi-v7a) on macOS or Linux and optionally install it.
#
# SPDX-FileCopyrightText: 2026 jackPanyj
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Prerequisites (one time):
#   pip install aqtinstall
#   aqt install-qt mac desktop 6.11.2 clang_64 -O ~/Qt6 -m qtmultimedia qtsensors qtgraphs qtquick3d qtshadertools qt5compat qtcharts qtimageformats
#   aqt install-qt all_os android 6.11.2 android_armv7 -O ~/Qt6 -m qtmultimedia qtsensors qtgraphs qtquick3d qtshadertools qt5compat qtcharts qtimageformats
#   chmod +x ~/Qt6/6.11.2/android_armv7/bin/*
#   git submodule update --init
#
# Usage: tools/android_build_tv_apk.sh [adb-device]
#   e.g. tools/android_build_tv_apk.sh 192.168.2.5:5555
set -e
cd "$(dirname "$0")/.."

QT=${QT:-$HOME/Qt6/6.11.2}
case "$(uname)" in
  Darwin) HOSTQT=$QT/macos ;;
  *)      HOSTQT=$QT/gcc_64 ;;
esac
export ANDROID_SDK_ROOT=${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}
export ANDROID_NDK=${ANDROID_NDK:-$(ls -d "$ANDROID_SDK_ROOT"/ndk/* | sort -V | tail -1)}
export ANDROID_NDK_ROOT=$ANDROID_NDK
[ -n "$JAVA_HOME" ] || export JAVA_HOME=$(/usr/libexec/java_home -v 21 2>/dev/null || echo /opt/homebrew/opt/openjdk@21)
BT=$(ls -d "$ANDROID_SDK_ROOT"/build-tools/* | sort -V | tail -1)

mkdir -p bb-tv
cd bb-tv
if [ ! -f build.ninja ]; then
  "$QT/android_armv7/bin/qt-cmake" -G Ninja \
    -DQT_HOST_PATH="$HOSTQT" \
    -DANDROID_SDK_ROOT="$ANDROID_SDK_ROOT" -DANDROID_NDK_ROOT="$ANDROID_NDK" \
    -DCMAKE_ANDROID_API=28 -DANDROID_PLATFORM=28 -DCMAKE_BUILD_TYPE=Release -DANDROID_ABI=armeabi-v7a \
    -Wno-dev -DUSE_16KB_PAGESIZE=OFF -DQML_BOX2D_MODULE=submodule -DWITH_DOWNLOAD=ON -DWITH_KIOSK_MODE=OFF ..
fi
ninja
ninja apk_release

"$BT/zipalign" -f 4 android-build/build/outputs/apk/release/android-build-release-unsigned.apk aligned.apk
"$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out gcompris-tv.apk aligned.apk
rm -f aligned.apk
ls -l gcompris-tv.apk

if [ -n "$1" ]; then
  adb -s "$1" install -r gcompris-tv.apk
  adb -s "$1" shell am start -n net.gcompris.full/net.gcompris.GComprisActivity
fi
