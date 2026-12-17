## Build

```sh
git clone -b launcher https://github.com/aidrava/Pear-Phone.git
cd Pear-Phone
./gradlew tasks   # JDK 17 and the Android SDK are needed
```

`./b` builds an app and installs it on the phone connected through adb. It expects the JDK in `~/.local/share/android-build`; change `JAVA_HOME` in the script if yours is elsewhere.

Some features need root: deleting built-in apps, installing without a prompt, and the custom status bar icons.
