#!/bin/bash
# Fetches the code of windows and input that this build of Android 11 really has.
adb wait-for-device; adb root > /dev/null; sleep 3; adb wait-for-device; mkdir -p results
adb shell getprop ro.build.fingerprint; adb pull /system/framework/framework.jar results/; adb pull /system/lib64/libandroid_runtime.so results/; adb pull /system/lib64/libinput.so results/
