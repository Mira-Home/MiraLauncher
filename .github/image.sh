#!/bin/bash
# Puts the plain Android 11 image from 2021 in place of the present one.
set -eu
[ "$1" = older ] || exit 0
d=$ANDROID_HOME/system-images/android-30/default; cat $d/x86_64/source.properties
curl -sSfo /tmp/older.zip https://dl.google.com/android/repository/sys-img/android/x86_64-30_r10.zip
rm -rf $d/x86_64; unzip -q /tmp/older.zip -d $d; cat $d/x86_64/source.properties
