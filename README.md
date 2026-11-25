# Pathayam

Android app for a family to track what is at home, share one buy list, scan bills and watch spending. Kotlin, Jetpack Compose (Material 3), Firebase Auth and Firestore on the free Spark plan. There is no server; `firestore.rules` acts as the backend.

## Build

Requirements: JDK 17+ (JDK 21 used here), Android SDK with platform `android-37.2`, and the Gradle wrapper.

```powershell
.\gradlew.bat assembleDebug assembleRelease testDebugUnitTest
```

| Output | Path |
| --- | --- |
| Debug APK | `app\build\outputs\apk\debug\app-debug.apk` |
| Release APK (signed with your release key) | `app\build\outputs\apk\release\app-release.apk` |

These files are not in git and must be present:

| File | What it is |
| --- | --- |
| `app/google-services.json` | From Firebase |
| `local.properties` | `sdk.dir`, plus `pathayam.signing=<path to keystore .properties>` |

The keystore `.properties` file holds `storeFile`, `storePassword`, `keyAlias` and `keyPassword`.

`gradle.properties` sets `-Djava.net.preferIPv4Stack=true`, because Java downloads over IPv6 time out on the development machine.

## Install on phones

```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

Debug and release builds are signed with different keys. Uninstall one before installing the other.

## Security rules

- The rules are in `firestore.rules`.
- The emulator tests are in `rules-tests/` (67 tests). To run them:
  ```powershell
  cd rules-tests
  npm install
  npm test
  ```
- To deploy the rules, once and again after every rules change:
  ```powershell
  firebase login
  firebase deploy --only firestore:rules
  ```
  You can also paste the file into Firebase console → Firestore → Rules → Publish.

## Firebase console, one-time setup

1. **Authentication:** enable the Google and Email/Password providers. User account linking must be set to "one account per email".
2. **SHA fingerprints:** add four fingerprints under Project settings → Your apps: SHA-1 and SHA-256 for both the debug and the release key.
3. **App Check:** register Play Integrity and do **not** enforce it.
   - For each debug phone, run the app, read the token from `adb logcat -s DebugAppCheckProvider`, and add it under App Check → Manage debug tokens.
   - APKs shared outside the Play Store show as unverified in Play Integrity. That is expected while App Check is in monitor mode.
4. **Update checker:** create the document `appConfig/version` with:

   | Field | Type | Meaning |
   | --- | --- | --- |
   | `latestVersion` | number | Newest versionCode |
   | `minVersion` | number | Lowest allowed versionCode |
   | `note` | string | Optional message shown to users |

   Raise `latestVersion` to announce a new APK. Raise `minVersion` to block older APKs.
5. **Composite index:** the bill duplicate check, price history and clean-up queries use single-field indexes, which are automatic. If Firestore logs a "requires an index" link, open it once to create that index.

## Azure / OneDrive, one-time setup

- **App registration:** client ID `c914586c-7fce-43c6-892b-19d11ba8bd25`. Supported accounts must include **personal Microsoft accounts**.
- **Android redirect URIs:** package `com.ftapps.pathayam`, one per signature hash:

  | Build | Signature hash | Redirect URI |
  | --- | --- | --- |
  | Debug | `rUEUXahHiGffwKkUKtYtJoo+GK4=` | `msauth://com.ftapps.pathayam/rUEUXahHiGffwKkUKtYtJoo%2BGK4%3D` |
  | Release | `HtO4DHZMXsj1HsZw80Ol1pkm+Ac=` | `msauth://com.ftapps.pathayam/HtO4DHZMXsj1HsZw80Ol1pkm%2BAc%3D` |

- **API permissions:** delegated Microsoft Graph `Files.ReadWrite.AppFolder` and `User.Read`.

## CSV layout

The first row holds the column names, in any order. Only `name` is required.

| Column | Meaning |
| --- | --- |
| `name` | Item name |
| `category`, `subcategory` | Names; missing categories are created |
| `quantity` | Decimal |
| `unit` | `pcs`, `kg`, `g`, `L`, `ml`, `pack`, `packet`, `bottle`, `box`, `tin`, `bunch`, `dozen` |
| `pack_size`, `pack_unit` | Optional, e.g. 500 and g |
| `location`, `notes` | Text |
| `on_buy_list`, `urgent`, `favourite`, `archived` | yes / no |
| `needed_quantity` | Decimal |
| `usual_shop` | Shop name; created if missing |
| `last_price` | Decimal |

When importing, existing names are updated and new names are added.

## Project layout

| Path | Contents |
| --- | --- |
| `app/src/main/java/com/ftapps/pathayam/domain` | Pure Kotlin with unit tests: units, price per unit, pack calculator, bill rows, parser and matcher, CSV, bulk parser, backup format, money analytics, reminders, clean-up |
| `data` | Firestore access, sign-in, session, household store, item and purchase actions, backup, OneDrive |
| `ui` | Compose screens, by feature |
| `work` | WorkManager jobs: reminders, budget alerts, daily backup, plus the clean-up run on open |
| `widget` | Home-screen buy list widget |
| `log` | Local app log, with levels, retention and redaction |

## Design

- The theme lives in `ui/theme`: emerald, saffron and coral, in light and dark.
- The launcher icon is `res/drawable/ic_launcher_foreground.xml`, with the background colour `#0E8A6A`.
- `design/DESIGN_PROMPT.md` is a prompt for generating matching mock-ups in an outside design tool.
