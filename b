#!/bin/bash
# ./b [fast]  build (release, test-key signed) + install. Prints OK or only the errors.
cd "$(dirname "$0")"; F=${1:+-Pfast}; S=${S:-$(adb get-serialno)}; L=build.log
export JAVA_HOME=~/.local/share/android-build/jdk-dl/jdk-17.0.21.1+2 ANDROID_HOME=~/.local/share/android-build/sdk
flock /tmp/pear-gradle.lock nice -n 15 ./gradlew -q :app:assembleVanillaRelease $F --console=plain >$L 2>&1 || { grep -E "^e: |error:|went wrong|requires|Exception" -A2 $L | sed "s#file://$PWD/##;s#$PWD/##" | cut -c1-260 | head -${N:-20}; exit 1; }
adb -s $S install -r app/build/outputs/apk/vanilla/release/*.apk 2>&1 | grep -iE 'fail|error' && exit 3; echo OK
