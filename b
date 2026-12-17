#!/bin/bash
# ./b  build+install+launch (S=none: build only). Prints OK or only the errors.
cd "$(dirname "$0")"; S=${S:-$(adb get-serialno)}; L=build.log; P=xyz.pearos.books
export JAVA_HOME=$(ls -d ~/.local/share/android-build/jdk-dl/jdk-21* | tail -1)
flock /tmp/pear-gradle.lock nice -n 15 ./gradlew -q :app:assembleFdroidRelease --console=plain >$L 2>&1 || { grep -E '^e: |error:|ERROR|went wrong' -A2 $L | sed "s#file://$PWD/##;s#$PWD/##" | cut -c1-220 | head -${N:-15}; exit 1; }
A=$(ls -t app/build/outputs/apk/fdroid/release/*.apk | head -1); cp "$A" Books.apk
[ "$S" = none ] && { echo "OK built Books.apk"; exit 0; }
adb -s $S get-state >/dev/null 2>&1 || { echo "built; phone offline"; exit 2; }
adb -s $S install -r -g Books.apk 2>&1 | grep -iE 'fail|error' && exit 3
adb -s $S logcat -c; adb -s $S shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 4
adb -s $S logcat -d -s AndroidRuntime:E | grep -E 'Exception|Error|at (xyz|com\.foobnix)' | cut -c1-200 | head -6 | grep . || echo OK
