#!/bin/bash
adb logcat -c; adb shell settings put secure immersive_mode_confirmations confirmed
gradle connectedDebugAndroidTest --console=plain -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true > device.log 2>&1; r=$?
tail -60 device.log; mkdir -p shots; adb pull /sdcard/Android/data/com.thisara.arduel/files/. shots
adb logcat -d | grep -E "ARDUEL|AndroidRuntime|TestRunner|CameraX" | tail -400 > logcat.txt; grep ARDUEL logcat.txt
exit $r
