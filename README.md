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
