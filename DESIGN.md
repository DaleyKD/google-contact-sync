# Google Contact Ferry: design

Copies contacts one way, from the delyk.com account to the Gmail account, on the phone.
Copying, photos and the app screens are built and tested on the emulator. Not yet run on
the phone. The daily schedule is not built.

## 1. This PC (first check, 2026-12-31)

| Item | Found |
| --- | --- |
| OS / CPU / RAM | Windows 11 Pro, Ryzen 5 7600X, 31 GB (7.8 GB free at check time) |
| Disk free | C: 1,369 GB, D: 759 GB. Well above 50 GB |
| Virtualization | On in firmware. **Windows Hypervisor Platform is off** and the emulator needs it |
| Installed | Git 2.56.1, winget. No JDK, Android SDK or Gradle found in the usual places |

## 2. How it works

The app has four tabs along the bottom:

- **Home:** the two accounts, a count of what is waiting, and **Preview changes**.
- **Changes:** one card per contact, with search, filters and **Apply**.
- **Decisions:** doubtful matches and values that differ on the two sides.
- **Settings:** which account to copy from and to.

**Preview** reads both accounts and changes nothing. **Apply** carries out what is ticked. It
rechecks first, and if contacts changed in the meantime it shows a new preview. Apply covers
every ticked contact, including ones hidden by a search or filter.

The app uses only the contacts permissions. It has no internet permission. Google's own
contact sync uploads the changes to Gmail.

### Safety rules
- Every write goes through one component that rejects anything outside the Gmail account.
  delyk.com is only ever read.
- Existing Gmail contacts are changed only if the app created them or you saw the match
  in a preview and applied it.
- Deletions are unticked by default. If delyk.com returns no contacts, or more than 5 copies
  and over half of them have lost their original (sync off, account removed), deletions are
  blocked.
- A copy you deleted in Gmail is not recreated unless you tick it.

### Avoiding duplicates
- The app keeps a list of which delyk.com contact goes with which Gmail contact, using
  Google's contact ID where it exists.
- With no entry (first run, reinstall, new phone, contacts merged on delyk.com), it
  matches on email, phone number and name. This is how your 3 test contacts are found.
- A clear single match is proposed. Anything ambiguous waits for you and is never
  guessed.

### Updates
- Everything on a saved contact is copied: names (including phonetic), nicknames,
  phones, emails, addresses, relationships, company and job title, birthdays and other
  dates, notes, websites, chat handles, custom fields, photos, labels and stars.
  "Other contacts" are still left out.
- Labels are created in Gmail with the same names if missing.
- Custom fields are stored in a Google-specific form and may not survive the trip. The
  one-contact phone test checks them. The preview lists anything that can't be copied.
- Photos are recompressed when the phone saves them, so the app remembers what it wrote and
  what that came from. A new photo on delyk.com replaces the copy. A photo you set in Gmail
  stays; if the original's photo then changes, you are shown both and choose.
- A change on delyk.com replaces the value previously copied.
- Values, labels and stars you added in Gmail stay.
- If you edited a copied value in Gmail and it differs from delyk.com, the preview shows
  it and you choose.

## 3. Code layout

The same file and folder structure as a new Android Studio project: one `app` module.

- `app/src/main/java/.../core`: plain Kotlin with no Android imports. Matching, change
  detection, the preview plan.
- Elsewhere in `app/src/main`: reading and writing the Contacts Provider, the match list
  (a local file), and a small Jetpack Compose screen.
- `app/src/test`: tests that run on the PC in seconds. Most tests go here.
- `app/src/androidTest`: tests that run on the emulator.

Each behavior gets a failing test first, then the code.

## 4. Testing

1. Unit tests on the PC (JUnit 6).
2. Emulator tests with invented contacts. A test-only helper creates two fake accounts,
   one for each side, so no real Google sign-in is needed.
3. Phone, in stages. The emulator **cannot** show how Google sync or Samsung behaves.
   - You export both accounts from contacts.google.com as a backup.
   - Preview only. Check the counts and the 3 matches.
   - Apply one contact. Check it on the web: it is under Contacts, not "Other contacts",
     and relationships and addresses arrived.
   - Apply the rest, then run again. The second preview should be empty.

Later, a daily run (WorkManager) that adds and updates. It never deletes without you.

## 5. Versions

| Tool | Version |
| --- | --- |
| JDK (bundled with Android Studio; 27 is newer but would be a separate download) | 25.0.4.1 |
| Gradle | 9.9.4 |
| Android Gradle plugin | 9.5.3 |
| Kotlin | 2.5.0 |
| Compose BOM | 2026.12.00 |
| Compile API | 37.2 (latest; above AGP 9.5's official limit of 37) |
| Target API | 37 |
| Minimum API | 36 (Android 16, your Galaxy S22) |

We may lower the minimum to API 29 (Android 10, about 94% of devices as of October 2026) if the app is ever shared. A trial build at API 26 succeeded; it has not been run on an older Android.

**Compatibility:** this set is newer than the official support tables (Kotlin lists up to
Gradle 9.8.1 and AGP 9.4.1). On 2026-12-31 it built, and one unit test and one emulator
test passed.

## 6. Tools

You install Android Studio (Rabbit 3 Patch 1). It supplies Java, and you use it to get the
SDK and emulator and to accept the licenses. I build and test from the command line, and
you can open the same project in Android Studio.

| Item | Where |
| --- | --- |
| Android SDK | `D:\Android\Sdk` |
| Virtual device (Pixel 10 Pro, Android 16, API 36.1, Google APIs) | `D:\Android\avd` |
| Gradle and its libraries | `D:\Android\gradle` |

The first build also fetches Gradle 9.9.4 and the libraries. I'll ask before that.

## 7. What you need to do

- Before the phone test: turn on USB debugging. Samsung's Auto Blocker may block it, so
  you may need to turn that off for the install and back on afterwards.
- Check that contact sync is on for both accounts on the phone.
