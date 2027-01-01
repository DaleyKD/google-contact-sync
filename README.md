# Google Contact Ferry

An Android app that copies contacts **one way**, from a Google Workspace account to a personal Gmail
account, both signed in on the same phone.

It works entirely on the device through Android's Contacts Provider. There is no server, no Google Cloud
project, no OAuth and no internet permission: Google's own contact sync carries the changes to Gmail.

## Why this exists

My contacts live in a Google Workspace account on my own domain, from the old free tier that Google calls
**G Suite legacy free edition**.

Then Google began replacing Google Assistant with Gemini, including on Android Auto, and the Workspace
account was left behind: asking for someone by name in the car no longer worked the way it had. For Gemini
to work properly there, it needed to read contacts from a **personal Gmail account**, in the cloud.

Moving everything to Gmail wasn't the goal, and keeping two address books up to date by hand wasn't going
to last. So this app keeps the Gmail account's contacts in step with the Workspace ones: Workspace stays
the place to edit, and Gmail gets a copy that Gemini can use.

## What it does

- **Preview, then apply.** See every contact that would be added, matched or updated before anything is
  written, and untick what you don't want.
- **Copies the whole contact:** names, nicknames, phones, emails, addresses, relationships, company and
  job title, birthdays and other dates, notes, websites, chat handles, custom fields, photos, labels,
  stars and "File as".
- **No duplicates.** It remembers which contact goes with which, and matches contacts you already copied
  by hand. Anything doubtful waits for your answer.
- **Nightly copy (optional).** Adds and updates while the phone is charging and idle, and notifies you when
  something is waiting or a run fails.

## Safety rules

- The source account is only ever read.
- In the target account, only contacts the app created, or matched in a preview you applied, are changed.
- Deletions are never automatic. They are listed, unticked, until you choose them. If most of the source
  seems to have vanished (sync off, account removed), deletions are blocked.
- A copy you deleted is not recreated unless you ask.
- If you edited a copied value and it now differs from the original, you choose which to keep.

## Installing

Released builds are `.apk` files on the repository's **Releases** page. An APK is Android's installer file.
Installing one from outside the Play Store is called *sideloading*. There are two ways to do it.

### On the phone (easiest)

1. Open the Releases page in the phone's browser and download the `.apk`.
2. Open the downloaded file. Android asks you to let the browser install apps: tap **Settings**, turn on
   **Allow from this source**, then go back.
3. Tap **Install**.

On Samsung phones, **Auto Blocker** may stop this. Turn it off under **Settings → Security and privacy**,
install, then turn it back on.

### From a computer, with adb

`adb` is a command-line tool that talks to the phone over USB. It comes with Android Studio, in the SDK's
`platform-tools` folder (on Windows, `%LOCALAPPDATA%\Android\Sdk\platform-tools` by default).

**One-time setup on the phone**

1. Open **Settings → About phone → Software information** and tap **Build number** seven times. This unlocks
   **Developer options**. (Menu names are Samsung's; other phones differ slightly.)
2. Open **Settings → Developer options** and turn on **USB debugging**.
3. Turn off **Auto Blocker** if it is on.

**Each time**

1. Connect the phone with a USB cable that carries data, not a charge-only one. Turn off USB tethering.
2. On the phone, accept **Allow USB debugging**.
3. Check that the computer sees it. The list should show one device marked `device`. `unauthorized` means
   the prompt on the phone is still waiting.

   ```sh
   adb devices
   ```

4. Install, using the file's real name. `-r` means replace the installed app and keep its data.

   ```sh
   adb install -r google-contact-ferry-2027.1.3.apk
   ```

If `adb` is "not recognized", run it from inside `platform-tools` (`./adb`, or `.\adb.exe` on Windows) or
add that folder to your `PATH`. Turn USB debugging off again when you're done, if you don't use it.

### Upgrading

Install the newer APK the same way, over the old one. Settings and matched contacts are kept. Afterwards,
check that **Copy every night** is still on. The version is under **Settings → About**.

The app can't check for updates itself, having no internet permission. Watch the repository's releases, or
use [Obtainium](https://github.com/ImranR98/Obtainium).

If Android says the app is **not installed** or the signatures conflict, the installed copy was signed with a
different key, such as a build made on your own computer. Uninstalling it fixes that, but erases the list of
matched contacts. Check the next preview carefully: contacts are matched again by email, phone and name.

Google is phasing in
[developer verification](https://9to5google.com/2026/08/18/google-gradually-rolling-out-androids-advanced-sideloading-ahead-of-developer-verification/). Where it applies, installing
an unverified app on the phone needs a one-time extra setup with a waiting period. Installing with `adb` is
not affected.

## Using it

1. **Back up both accounts** by exporting them from [contacts.google.com](https://contacts.google.com/).
2. Check that contact sync is on for both accounts on the phone.
3. Open the app, allow contacts access, and choose the **From** and **To** accounts in **Settings**.
4. Tap **Preview changes**.
5. For the first run, choose **Deselect all** in the menu, tick one contact, apply it and check it on the
   web.
6. Apply the rest. A second preview should have nothing left to copy.
7. Then, if you like, turn on **Copy every night** in **Settings**.

## Building

It is a standard Gradle project, so it builds on Windows, macOS and Linux. So far it has only been built on
Windows.

**You need**

- Android Studio, for its JDK and SDK manager (a separate JDK and the command-line SDK tools also work)
- Android SDK Platform 37.2 and Build-Tools 37.0.0
- A phone or emulator on Android 16 (API 36) or later

The commands below are for macOS and Linux. **On Windows, type `.\gradlew.bat` instead of `./gradlew`.**

Tell Gradle where the JDK and SDK are. Opening the project in Android Studio once does the SDK part for
you. Otherwise set `JAVA_HOME` and `ANDROID_HOME`:

| System | `JAVA_HOME` (Android Studio's JDK) | `ANDROID_HOME` (default) |
| --- | --- | --- |
| Windows | `C:\Program Files\Android\Android Studio\jbr` | `%LOCALAPPDATA%\Android\Sdk` |
| macOS | `/Applications/Android Studio.app/Contents/jbr/Contents/Home` | `~/Library/Android/sdk` |
| Linux | `<where you unpacked Android Studio>/jbr` | `~/Android/Sdk` |

Build the debug app:

```sh
./gradlew assembleDebug
```

Install it on a connected phone with USB debugging on:

```sh
./gradlew installDebug
```

## Testing

Unit tests run on your computer:

```sh
./gradlew testDebugUnitTest
```

Device tests use invented contacts in two fake accounts:

```sh
./gradlew connectedDebugAndroidTest
```

> **Run device tests on an emulator only**, and unplug your phone first. The test run can uninstall the app
> afterwards, which erases the record of which contacts belong together. If more than one device is
> connected, set `ANDROID_SERIAL` to the emulator's name, such as `emulator-5554`.

## Continuous integration and releases

GitHub Actions builds the app and runs both sets of tests on every pull request and every push to `main`.

A release is started by hand: **Actions → Release → Run workflow**. It runs the tests, builds a signed APK,
tags the commit and publishes the APK on the Releases page.

There's no version to type. It's the year, month and release run number, such as `2027.1.3`. The last number
never starts over, and skips one when a run fails. Builds made any other way say `0.1`.

### Signing key (once, before the first release)

Every release must be signed with the same key. **Back up the key file and its password somewhere safe.**
If you lose either, installed copies can't be upgraded. Never commit the file.

These commands are for PowerShell, and need the [GitHub CLI](https://cli.github.com/) signed in. Run them
in a folder outside the repository. `keytool` comes with the JDK, in `$env:JAVA_HOME\bin`, and asks you to
choose the password.

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore ferry-release.jks -alias ferry -keyalg RSA -keysize 4096 -validity 10000
```

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$PWD\ferry-release.jks")) | gh secret set KEYSTORE_BASE64 --repo <owner>/<repository>
```

```powershell
gh secret set KEYSTORE_PASSWORD --repo <owner>/<repository>
```

## Project layout

| Path | Contents |
| --- | --- |
| `app/src/main/java/.../core` | Matching, change detection and planning. Plain Kotlin, no Android imports |
| `app/src/main/java/.../contacts` | Reading and writing the Contacts Provider, and the match list |
| `app/src/main/java/.../nightly` | The scheduled run and its notification |
| `app/src/main/java/.../ui` | Jetpack Compose screens |
| `app/src/test` | Unit tests |
| `app/src/androidTest` | Device tests and demo data |

Written in Kotlin with Jetpack Compose, test-first. Design decisions and tool versions are in
[DESIGN.md](DESIGN.md).

## Limits

- Google's "Other contacts" are not copied.
- Two kinds of on-device data, favorite ordering and "important people", are not copied. The preview lists
  anything it leaves out.
- Some of Google's extra details are undocumented and copied as they are, so Google could change them.
- Contacts you untick are not remembered: a later preview ticks them again, and the nightly copy includes
  them.
- Android chooses when the nightly copy runs, and battery saving (Samsung's in particular) can delay or
  skip it.
