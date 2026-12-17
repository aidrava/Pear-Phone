#!/bin/bash
# ./b  build+install+launch (S=none: build only). Prints OK or only the errors.
cd "$(dirname "$0")"; S=${S:-$(adb get-serialno)}; L=build.log
export JAVA_HOME=~/.local/share/android-build/jdk-dl/jdk-17.0.21.1+2 ANDROID_HOME=~/.local/share/android-build/sdk
flock /tmp/pear-gradle.lock nice -n 15 ./gradlew -q :app:assembleDebug --console=plain --max-workers=2 >$L 2>&1 || { grep -E 'error:|went wrong' -A2 $L | sed "s#$PWD/##" | cut -c1-220 | head -${N:-15}; exit 1; }
[ "$S" = none ] && { echo OK; exit 0; }
adb -s $S get-state >/dev/null 2>&1 || { echo "built; phone offline"; exit 2; }
adb -s $S install -r -g app/build/outputs/apk/debug/*.apk 2>&1 | grep -iE 'fail|error' && exit 3
adb -s $S logcat -c; adb -s $S shell am start -n xyz.pearos.measure/org.woheller69.level.Level >/dev/null; sleep 4
adb -s $S logcat -d -s AndroidRuntime:E | grep -E 'Exception|Error|at org' | cut -c1-200 | head -6 | grep . || echo OK
