#!/bin/bash
# ./b  build+install+launch (S=none: build only). Prints OK or only the errors.
cd "$(dirname "$0")"; S=${S:-$(adb get-serialno)}; L=build.log
export JAVA_HOME=$(ls -d ~/.local/share/android-build/jdk-dl/jdk-21* | tail -1)
flock /tmp/pear-gradle.lock nice -n 15 ./gradlew -q :app:assembleFreeDebug --console=plain >$L 2>&1 || { grep -E '^e: |error:|warning: \[|went wrong' -A2 $L | sed "s#file://$PWD/##;s#$PWD/##" | cut -c1-260 | head -${N:-15}; exit 1; }
[ "$S" = none ] && { echo OK; exit 0; }
adb -s $S get-state >/dev/null 2>&1 || { echo "built; phone offline"; exit 2; }
adb -s $S install -r -g app/build/outputs/apk/free/debug/*.apk 2>&1 | grep -iE 'fail|error' && exit 3
adb -s $S logcat -c; adb -s $S shell am start -n xyz.pearos.podcasts/de.danoeh.antennapod.activity.SplashActivity >/dev/null; sleep 4
adb -s $S logcat -d -s AndroidRuntime:E | grep -E 'Exception|Error|at de' | cut -c1-200 | head -6 | grep . || echo OK
