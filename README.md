# Pear Phone

> **Hobby project.** Made for fun and learning, for personal use. It is not a product and nothing here is sold or run as a business.
> It is not affiliated with, endorsed by or connected to Apple, Google or Samsung. Their names and trademarks belong to them and are only used to describe what the project looks like or works with.
> Something here is yours and should not be? Please open an issue and it will be removed.
> The licences in this repository still apply to the code they cover.

iOS-style apps for Android, built for a Samsung Galaxy J6 (Android 10). Each app has its own branch.

| Branch | App | Based on |
|---|---|---|
| [`launcher`](../../tree/launcher) | Home screen, lock screen, Control Centre, App Library | [BlissLauncher](https://gitlab.e.foundation/e/os/BlissLauncher) (GPL-3.0) |
| [`phone`](../../tree/phone) | Calls, recents, contacts, voicemail | |
| [`messages`](../../tree/messages) | SMS | |
| [`settings`](../../tree/settings) | Settings, Hide Apps, Delete App, Remove Bloatware | |
| [`camera`](../../tree/camera) | Camera | |
| [`journal`](../../tree/journal) | Journal | |
| [`utilities`](../../tree/utilities) | Calculator, Clock, Notes, Reminders, Weather | |
| [`app-store`](../../tree/app-store) | App store client | [Aurora Store](https://gitlab.com/AuroraOSS/AuroraStore) (GPL-3.0-or-later) |
| [`keyboard`](../../tree/keyboard) | Keyboard, English and Hindi | [HeliBoard](https://github.com/Helium314/HeliBoard) (GPL-3.0) |

The launcher, app store and keyboard are modified versions (December 2026) of the projects above. Their licences and copyright notices are in their branches.

## Build

```sh
git clone -b launcher https://github.com/aidrava/Pear-Phone.git
cd Pear-Phone
./gradlew tasks   # JDK 17 and the Android SDK are needed
```

`./b` builds an app and installs it on the phone connected through adb. It expects the JDK in `~/.local/share/android-build`; change `JAVA_HOME` in the script if yours is elsewhere.

Some features need root: deleting built-in apps, installing without a prompt, and the custom status bar icons.
