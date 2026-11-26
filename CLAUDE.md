# Pathayam: development prompt

How to use this file:

1. Save Part A in the repo root as `CLAUDE.md` (or paste it at the start of every session). It is the standing brief.
2. Give the stage prompts in Part B one at a time, in order. Do not start a stage until the one before it passes its "done when" check on two phones.

---

# Part A: Project brief

## What we are building

Pathayam is an Android app where a family tracks what is at home, what needs buying and what was bought. People mark items as needed during the day, shop from a shared buy list, then photograph the bill in the evening. The app reads the bill, updates stock, records prices and adds anything that was bought without being planned.

I am the only developer. I am experienced in cloud infrastructure and security, and newer to Android. I work in VS Code on Windows 11 and build with the Gradle wrapper from the command line. Explain Android-specific choices briefly when you make them.

## Hard rules, never break these

1. Zero running cost. Firebase Spark (free) plan only. No Cloud Functions, no Cloud Storage, no billing account, no paid API of any kind.
2. No server of our own. The app talks straight to Firebase. Security rules do the job of a backend.
3. All processing happens on the phone: text recognition, image processing, reminders, clean-up, scheduled backup.
4. Never save a scanned bill without showing the review screen first.
5. Never keep full-size photos. Product photos become small thumbnails. Bill photos are kept only as grayscale copies of at most 100 KB per page in Firestore, removed after the household's keep period. Originals are discarded after reading.
6. Never write passwords, tokens, mobile numbers or email addresses to any log, at any log level.
7. No location permission anywhere in the app.
8. Every Firestore read and write must be allowed by `firestore.rules`. Update the rules file in the same change as any new collection or field that needs it.
9. All user-facing text lives in string resources. English only for now.
10. Do not build phase 2 features. Leave room for them where noted.

## Fixed facts

| Item | Value |
| --- | --- |
| App name | Pathayam |
| Package | `com.ftapps.pathayam` |
| Minimum Android | Android 9 (API 28) |
| Target and compile SDK | Latest stable at the time of building |
| Language | Kotlin |
| UI | Jetpack Compose, Material 3, light and dark themes |
| Firestore region | Mumbai (asia-south1) |
| Distribution | APK shared directly, not the Play Store |

## Tech stack

- Kotlin, Jetpack Compose, single Activity, Compose navigation
- MVVM: screens, view models, repositories. Coroutines and Flow
- Firebase Authentication: Google sign-in, plus email and password
- Firestore with snapshot listeners and its built-in offline cache. No Room database on top
- ML Kit on-device text recognition (Latin script) for bills and labels
- Android speech recognition for voice add
- WorkManager for scheduled backup and reminder checks
- Firebase Crashlytics
- Firebase App Check with Play Integrity, in monitor mode only. Use the debug provider for debug builds
- Microsoft sign-in library for Android (MSAL) and Microsoft Graph, for OneDrive backup into the app's own folder

Use current stable versions of everything. Do not rely on memory for library versions, API names or setup steps. Check the official documentation, and tell me when something you planned has changed. Ask before adding any dependency not listed here.

## Sign-in and registration

- Welcome screen: Continue with Google, or Sign up with email.
- Email and password accounts are blocked until the email is verified. Enforce this in the app and in the rules (`email_verified` on the auth token).
- Verify screen: shows the address, a spam folder note, Resend (one-minute wait), I've verified, and Wrong address? Sign out.
- After verification, force a token refresh. The old token still says unverified.
- Google accounts are already verified and skip the verify screen.
- One account per email address. The same email used with Google and with a password must end up as one linked account.
- Registration screen after first sign-in: name (required), photo (optional), mobile number (required, 10 digits, +91 default, format check only, no SMS), email (from the account, read only). Pre-fill from Google where possible.
- Password reset uses Firebase's built-in email flow.
- Signing in on a new phone brings back all the user's households with no code needed.
- Delete my account removes the profile and memberships. Items the person added stay, shown as added by a former member. If they own a household, ownership passes on first.
- Fingerprint lock is an optional per-phone setting.

## Households and roles

- A user can belong to several households. The app opens on the one used last. A switcher changes between them.
- Create: enter a name, get an 8-character invite code, become the owner.
- Join: type the code or scan its QR code.
- Join flow without a server: fetch `invites/{code}` by exact ID, read the household ID, then create your own member document quoting the code. Rules verify the code against the household. Listing invites is denied.
- One owner per household. All other members are equal.
- Owner only: remove a member, regenerate the code, hand over ownership, delete the household, set the monthly budget, set recycle bin days, set how long bill photos are kept, take a backup, restore a backup.
- Everything else is open to all members, including categories, shops, templates and dishes.
- Owner leaves: ownership passes to the member who joined earliest.
- Last member leaves: the household and all its data are deleted, after a clear warning.
- A removed member loses access at once.

## Data model

Top level:

| Path | Holds |
| --- | --- |
| `users/{uid}` | name, mobile, email, photo thumbnail bytes, household IDs, created |
| `invites/{code}` | household ID |
| `appConfig/version` | latest version, minimum allowed version, update note |
| `households/{hid}` | name, owner ID, invite code, monthly budget, recycle bin days, bill photo keep months (0 = forever, default 12), created |

Under `households/{hid}/`:

| Collection | Holds |
| --- | --- |
| `members/{uid}` | display name, joined date |
| `categories/{id}` | name, sort order, subcategories (each with its own ID and name) |
| `shops/{id}` | name, other names as printed on bills |
| `items/{id}` | the product, fields below |
| `items/{id}/history/{id}` | who changed what and when, kept permanently |
| `items/{id}/comments/{id}` | text, author, time |
| `thumbs/{itemId}` | image bytes as a Firestore Blob |
| `templates/{id}` | name, lines of item, quantity, unit |
| `dishes/{id}` | name, ingredient lines of item, quantity, unit |
| `purchases/{id}` | date, shop ID, total, source (bill or manual), added by, duplicate key, lines, bill page count, bill bytes, bill photo date, bill removed |
| `billImages/{purchaseId}_{page}` | purchase ID, page, image bytes as a Firestore Blob, by, at |
| `prices/{id}` | item ID, shop ID, date, price, MRP, price per unit, purchase ID |
| `billMatches/{id}` | shop ID, text as printed, item ID |
| `refills/{id}` | name, last refill date, usual gap in days, notes |
| `appliances/{id}` | name, purchase date, warranty end, next service date, notes |
| `loans/{id}` | what, with whom, lent or borrowed, date, returned |
| `activity/{id}` | who, when, action, target |

Item fields: name, category ID, subcategory ID (optional), has thumbnail, quantity, unit, pack size and pack unit (optional), location, notes, on buy list, needed quantity, urgent, claimed by, usual shop ID, last price, last price per unit, last shop, favourite, archived, deleted date, added by, created, updated.

Purchase line fields: item ID, text as printed, quantity, unit, price, MRP, planned or not planned. Lines are stored inside the purchase document.

Data rules:

- Reference categories, subcategories and shops by ID, never by name.
- Deleting a category moves its items to Other.
- Quantity changes use Firestore `increment`.
- Delete is a soft delete: set the deleted date and show the item in the recycle bin.
- Adding a name that already exists offers to update that item. Every change is written to the item's history.
- Thumbnails and profile photos are stored as bytes, not base64 text, and loaded only when their row is visible.
- Leave room on the item for phase 2 fields: minimum level, expiry date, tags.

## Units

- Fixed list: pcs, kg, g, L, ml, pack, packet, bottle, box, tin, bunch, dozen. Store the unit as a key so custom units can be added in phase 2.
- Quantity is a decimal number. Pack size is optional, for example quantity 2, unit pack, pack size 500 g.
- An item keeps one unit for life.
- Convert only weight to weight (g and kg) and volume to volume (ml and L). Anything else is a mismatch the user must resolve.
- Price per unit: per kg for weight, per litre for volume, per piece for counted items. Use pack size to convert packs. A pack with no size compares only with the same pack.

## Thumbnails

Photo Picker or camera intent (no storage permission). Read EXIF orientation and fix rotation. Centre-crop to a square. Scale to 256 x 256. Compress as WebP, about quality 70, and lower the quality until the result is under 30 KB. Discard the original.

## Phase 1 features

Products: add, edit, delete, undo after delete, recycle bin, thumbnail, category and subcategory, quantity and unit, location, notes, comments, change history, duplicate check, merge products, favourites, archive, Finished it button (quantity to zero and onto the buy list), sorting, recent items, search everywhere, voice add (always show text for correction), bulk add (one item per line), share text into the app (opens in bulk add), Scan label, CSV import with preview and CSV export.

Buy list: mark to buy, needed quantity, urgent flag, grouped by usual shop, I'll get this (claim), templates, meal to list (dishes), shopping mode (large checkboxes, screen kept on), running total from last known prices, cheaper pack calculator, share to WhatsApp as plain text, home screen widget with a setting for which household it shows.

Bills: bill scan, review screen, learned matches per shop, duplicate bill warning, shop name capture, purchase without a bill, purchase history, undo a whole purchase, shopping trip summary.

Money: price history, price per unit, shop comparison, biggest price rises this month, paid more than last time, MRP versus paid, monthly spending by category and by planned versus not planned, monthly budget with warnings at 80 and 100 percent.

Trackers: refills (gas, water), appliances (warranty and service dates), lent and borrowed. Reminders are local notifications worked out on each phone.

App basics: home dashboard (urgent items, budget left, refills due), dark theme, not-synced marker, fingerprint lock, update checker, light first-run tour, storage usage line, activity log, app log viewer.

## Bill scan logic

1. One or more photos of a bill. Run ML Kit on the phone.
2. Parse shop name, date, total and lines (name text, quantity, unit, price, MRP where printed).
3. Match each line in this order: learned matches for that shop, items on the buy list, all items. Use fuzzy matching and show a confidence.
4. Review screen: every line with its suggested match. The user can change the match, edit quantity and price, mark a line as a new product, or skip a line.
5. Before saving, check the duplicate key (date, total, shop) and warn if it exists.
6. On confirm, in one batched write:
   - Line matches an item on the buy list: increase stock. If the needed quantity is met, take it off the list. Tag planned.
   - Line matches an item not on the list: increase stock. Tag not planned.
   - Line matches nothing: create a new product. Tag not planned.
   - Items on the buy list that are not on the bill stay on the list.
   - Write a price record per line. Add the shop if new. Save any corrected match as a learned match.
7. Show the trip summary: planned and bought, planned but missed, bought but not planned, total paid, saved against MRP, items that cost more than last time.
8. Undoing a purchase reverses its stock changes and removes its price records.

Unit mismatches are flagged on the review screen and never saved silently. Keep the parser and matcher as pure Kotlin with unit tests, since they will need the most tuning.

Scan label: photograph the product front and the price tag, show the recognised text from both, and let the user tap which words are the name, pack size and price. Used on the add product screen and in the pack calculator.

## Backup and restore

- Owner only. Two routes with one file format: OneDrive, and a local zip through the share sheet.
- Format: a zip with JSON data, thumbnails and a manifest holding a format version number.
- Contents: products, thumbnails, categories, shops, buy list, templates, dishes, purchases, prices, learned matches, trackers, budget, household settings, member names. Never include mobile numbers or emails.
- OneDrive: the owner connects a Microsoft account once. Use the app folder permission only. Scheduled backup with WorkManager at a chosen frequency (off, every 1, 2, 3, 7, 14 or 30 days, default daily) and hour (default 2:00), plus Back up now. Delete backups older than the chosen keep period (1 week to 1 year, or forever, default 1 month), always keeping the newest. Keep the latest 1, 3, 5 or 10 safety backups (default 3). These settings are per phone. Show a reconnect prompt if the session expires.
- Restore replaces the household's data. Show the backup's date and item count, ask for confirmation, take an automatic safety backup of current data, then replace. Never touch the member list.

## Logs

| Record | Where | Kept |
| --- | --- | --- |
| Item change history | Firestore, on the item | Permanently |
| Activity log | Firestore, per household | The owner's log setting (1, 7, 14, 30, 60 or 90 days); other members' phones only remove entries older than 90 days |
| App log | Local file on the phone | 1, 7, 14, 30, 60 or 90 days, per phone, default 7 |

- App log levels: Error, Warning, Info, Debug. Selectable in settings. Viewer screen with a level filter. No share button.
- Clean-up without a server: when the app opens, delete activity entries past the owner's log setting (90 days on other members' phones), recycle bin items past the household's setting, and bill photos past the household's keep period. Make it safe for two phones to run at once.

## Update checker

On launch, read `appConfig/version`. If a newer version exists, show a notice. If the installed version is below the minimum, block the app with a message to install the new APK. I edit that document by hand in the Firebase console.

## Security rules must enforce

- Signed in with a verified email for every read and write.
- Household data readable and writable only by members of that household.
- Owner-only actions limited to the owner.
- `invites`: get by exact ID allowed, list denied.
- A user can create only their own member document, and only with the correct code.
- A user can write only their own profile. Profiles are readable only by people sharing a household with them.
- `appConfig/version`: readable by signed-in users, never writable from the app.
- Everything else denied.

Provide rules tests using the Firebase emulator where practical.

## Phase 2, do not build

Recurring items, low stock level and notifications, expiry date and notifications, buying pattern suggestions, custom units, tags, stock take mode, view-only member, festival lists, guest scaling, wishlist, return window reminder, monthly report, add item shortcut.

## How to work with me

- Build only the stage I ask for. If something from a later stage is needed, tell me first.
- Before writing code for a stage, give a short plan: files to add or change, and any decision you need from me.
- No placeholder or stub code presented as finished. If something is left undone, list it.
- Keep dependencies few. Ask before adding one.
- Write unit tests for pure logic: unit conversion, price per unit, bill parser, matcher, duplicate key, backup format.
- At the end of each stage give me: what was built, how to test it on two phones, the rules changes, and any setup I must do in the Firebase or Azure console.
- When you are not sure an API still works the way you remember, say so and check the documentation.

---

# Part B: Stage prompts

Give these one at a time.

## Stage 0: Setup

Create the Android project for Pathayam following the brief. Kotlin, Compose, Material 3 with light and dark themes, single Activity, navigation, minimum API 28, package `com.ftapps.pathayam`. Add Firebase (Auth, Firestore, Crashlytics, App Check with the debug provider for debug builds and Play Integrity for release, monitor mode only). Set up the app log (local file, four levels, retention setting) so every later stage can use it. Add a starter `firestore.rules` that denies everything.

Then give me a checklist of what I must do by hand: create the Firebase project on Spark, create Firestore in asia-south1, register the Android app, create the release signing key, add debug and release SHA-1 fingerprints, enable sign-in providers, and register the app in Azure.

Done when: a blank app builds from the command line, installs from an APK, and appears in the Firebase console.

## Stage 1: Accounts

Build sign-in and registration from the brief: welcome screen, Google sign-in, email and password sign-up and sign-in, the verify email screen with forced token refresh, password reset, account linking for the same email, the registration screen with the profile photo thumbnail, and the profile screen. Write the `users` rules.

Done when: two people can sign up, one by each method, and an unverified account can read nothing.

## Stage 2: Households

Build create, join by code, join by QR, the household switcher, the members list, roles, remove member, regenerate code, hand over ownership, leave, automatic ownership handover, and deletion when the last member leaves. Write the rules for `invites`, `households` and `members`, with emulator tests.

Done when: a second phone joins by code, and a third account that has not joined is refused by the rules.

## Stage 3: Products

Build categories and subcategories with the starter set, the product list, product detail, add and edit, thumbnails, units, location, notes, comments, change history, duplicate check, delete with undo, recycle bin with the owner's days setting, merge, favourites, archive, sorting, recent items, search everywhere, the not-synced marker and the activity log.

Done when: a change on one phone appears on the other within seconds, works offline, and two phones tapping plus at once both count.

## Stage 4: Buy list

Build the shops list, mark to buy, needed quantity, urgent flag, grouping by shop, I'll get this, the Finished it button, templates, dishes and meal to list, shopping mode, and share to WhatsApp.

Done when: a full shopping trip can be planned and ticked off between two phones.

## Stage 5: Fast input

Build voice add, bulk add, receiving shared text from other apps into bulk add, CSV import with preview, and CSV export. Tell me the CSV column layout.

Done when: a list pasted or shared from WhatsApp becomes items in one step.

## Stage 6: Bills

Build the bill scan from the brief: camera capture with multiple photos, text recognition, the parser, the matcher, the review screen, learned matches, the duplicate warning, the batched save, purchases without a bill, purchase history, undo of a whole purchase, the trip summary, and Scan label on the add product screen. Parser and matcher must be pure Kotlin with unit tests. I will give you text from real bills to tune against.

Done when: three real bills from different shops scan, review and update stock correctly.

## Stage 7: Money

Build price history, price per unit, shop comparison, biggest price rises, paid more than last time, MRP versus paid, monthly spending by category and by planned versus not planned, the monthly budget with warnings, the running total in shopping mode, and the cheaper pack calculator with Scan label.

Done when: a month of test purchases produces figures that match a hand calculation.

## Stage 8: Trackers and extras

Build refills, appliances and lent and borrowed with local reminders, the home dashboard, the home screen widget with its household setting, fingerprint lock, the app log viewer, the storage usage line, the first-run tour, and the clean-up job for old activity entries and expired recycle bin items.

Done when: reminders fire on time and the widget follows the chosen household.

## Stage 9: Backup and release

Build the backup format, local zip backup through the share sheet, restore from a zip, Microsoft sign-in, OneDrive upload to the app folder, the daily schedule, the backup list with retention of ten, restore with confirmation and safety backup, the update checker, and delete my account. Then review `firestore.rules` end to end against the brief and list anything not covered.

Done when: a household is backed up, wiped and restored without loss with members unchanged, and an older APK is told about the update.
