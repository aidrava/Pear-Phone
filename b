#!/bin/bash
# ./b  build+install+launch. Prints OK or only the errors.
cd "$(dirname "$0")"; S=${S:-$(adb get-serialno)}; L=build.log
export JAVA_HOME=~/.local/share/android-build/jdk-dl/jdk-17.0.21.1+2
flock /tmp/pear-gradle.lock nice -n 15 ./gradlew -q :app:assembleApiQDebug --console=plain >$L 2>&1 || { grep -E '^e: |error:|went wrong' -A2 $L | sed "s#file://$PWD/##;s#$PWD/##" | cut -c1-220 | head -${N:-15}; exit 1; }
adb -s $S get-state >/dev/null 2>&1 || { echo "built; phone offline"; exit 2; }
adb -s $S install -r -g app/build/outputs/apk/apiQ/debug/*.apk 2>&1 | grep -iE 'fail|error' && exit 3
adb -s $S logcat -c; adb -s $S shell am start -n xyz.pearos.launcher/foundation.e.blisslauncher.features.launcher.LauncherActivity >/dev/null; sleep 4
adb -s $S logcat -d -s AndroidRuntime:E | grep -E 'Exception|Error|at foundation' | cut -c1-200 | head -6 | grep . || echo OK
