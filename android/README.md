# NEXA — Android app (1.0)

NEXA is now a full native app: bank SMS finance plus Goals, Tasks and Reminders from Nexa web, synced with the same account.

## What's in 1.0
- **Five tabs:** Home, Money, Goals, Tasks, Reminders. The + button adapts to the tab; on Home it offers Transaction, Task, Reminder or Goal.
- **Home:** current balance (latest bank balances) with a Today / This month / Last month / All time switch for money in and out; today's tasks and reminders; goals; accounts; recent transactions.
- **Money:** the SMS finance engine (transactions, analytics, accounts) with day-1 monthly periods in the Gregorian or Ethiopian calendar.
- **Goals:** savings goals (ETB target, update saved amount, or follow a bank account's balance) and life goals with steps.
- **Tasks:** Today / Upcoming / No date / Done, priority star, due dates.
- **Reminders:** phone notifications at the set time (with a Done button), daily/weekly repeats, kept after restart.
- **Sync:** sign in with email or Google (same Firebase project as https://nexa-mauve-pi.vercel.app). Goals, tasks and reminders sync both ways. Bank transactions and balances go to the web Budget (Settings → "Send bank transactions to Nexa web" can turn this off). Messages waiting for review are never sent.
- The Chrome-tab launcher is gone; `nexa-finance://open` still opens the app from the web Budget button.

## One-time setup for Google sign-in
Android only shows the Google account picker to registered apps. In the Firebase console (project **shebacine**) → Project settings → Your apps → Add app → Android: package `com.nexa.finance`, SHA-1 `C7:2E:3A:66:70:B1:14:FA:23:22:6D:BF:26:AD:6B:75:2B:9F:F6:63`. Email sign-in works without this.

All builds (local and CI) are signed with `signing/nexa.keystore`, a debug key kept in the repo so that SHA-1 never changes and updates install over each other. Use a separate private key before publishing anywhere.

## Firestore rules
`goals`, `tasks`, `reminders` and `transactions` use the existing per-user rules. To show account balances on the web, allow `financeAccounts` the same way:

```
match /financeAccounts/{id} {
  allow read, delete: if request.auth != null && resource.data.userId == request.auth.uid;
  allow create, update: if request.auth != null && request.resource.data.userId == request.auth.uid;
}
```

---

# Earlier notes (prototype 0.4)

On launch, NEXA opens the existing online productivity workspace at https://nexa-mauve-pi.vercel.app/ in a system browser Custom Tab. The Budget tab, spending shortcut and Quick Add finance action open the native private finance view through a fixed, data-free Android intent; an offline launcher is available by returning from the browser. Google/Firebase login stays browser-owned. The Android package retains no INTERNET permission and shares no finance data or credentials with the browser. Existing manual web budget records remain available in the ordinary web app but are not read in Android workspace mode. AI receives no private finance data.

The repository's Android debug-build workflow checks synthetic tests and publishes a debug APK when successful.

Native Kotlin + Jetpack Compose / Material 3 application with a Room/SQLite database. Dark violet NEXA styling mirrors the existing web design and uses the original GitHub favicon and wordmark. Four finance destinations, account brand icons, chronological transaction lists, and analytics operate offline. No reference image or financial screenshot is bundled.

## Build and install

Use the GitHub Actions debug build artifact or compile locally. Debug builds from separate runners may have different signing certificates; do not uninstall an older copy that contains private finance records without backing up. The original debug APK is not release-signed.

1. Install Android Studio from https://developer.android.com/studio and Android SDK Platform 35 through SDK Manager. Use JDK 17 and Gradle 8.9 (compatible with the pinned Android Gradle plugin 8.7.3).
2. Extract this ZIP and open the root directory (the one containing settings.gradle.kts) as an existing Android Studio project. Allow Gradle sync; the first sync downloads build dependencies. If necessary, select a locally installed Gradle 8.9 distribution in Android Studio, or in a terminal with Gradle 8.9 available run `gradle wrapper --gradle-version 8.9` to generate the wrapper.
3. Run `gradlew.bat testDebugUnitTest assembleRelease` (Windows) or `./gradlew testDebugUnitTest assembleRelease` (other systems). Use the release build for everyday use: the debug build is much slower. Alternatively use Android Studio's Build > Build APK(s).
4. The APK is at app/build/outputs/apk/release/app-release.apk (signed with the project key, so it updates earlier installs). Connect a test phone and use Android Studio Run or install the APK with the device's normal installer.
5. Open NEXA Finance. Use Settings > Allow SMS & import history. Android may grant one, both, or neither permission. Manual entry works without permission. Android marks READ_SMS and RECEIVE_SMS as hard-restricted; the installer must allowlist them. NEXA does not attempt to bypass permission restrictions.

Windows alternative: after installing Android Studio and SDK 35, run `.\BUILD-APK.ps1` in PowerShell from the project directory. It downloads the official Gradle 8.9 distribution into this project if needed, checks the SHA-256, runs the unit tests and assembles the debug APK, then copies the APK to `NEXA-Finance.apk` in the project directory. It needs normal internet access to Gradle and Google's Android dependency repositories. It does not read or transmit SMS or financial records.

## Implemented prototype

- Home: aggregate balance, Ethiopian and Gregorian date, accounts, loan due card, monthly income/outflow, fees and repayment totals, recent records.
- Transactions: date scopes, categories, search, review queue, manual edits, deletion, CSV and confirmation of own-account transfer candidates.
- Analytics: Ethiopian monthly periods, cash-flow summary, monthly bars, category breakdown/donut, biggest expenses, links to fees, loans and transfers.
- Accounts: detected providers or manual additions, balances, recent flows, fees and outstanding loan amount.
- Local-only historical SMS import and incoming SMS receiver. Includes all 32 institutions in the National Bank of Ethiopia's public bank directory as of December 4, 2026, plus telebirr, CBE Birr, Amole, M-PESA, HelloCash, Michu and E-Birr. Source: https://nbe.gov.et/financial-institutions/banks/ (all six directory pages). Bank names and common variants are built-in; variants are not guaranteed to be the actual verified sender IDs. CBE, telebirr and CBE Birr have modular entry points; remaining institutions use a conservative generic English transaction parser.
- Open Accounts > Add bank to search the directory, add another account or register any future institution by name, last 3–4 account digits and optional exact SMS sender ID. The mappings stay on the phone; no app update is required. Known sender with a transaction-like SMS creates an account as appropriate; an amount that cannot be confidently parsed goes into Review, not cash-flow totals. Unknown financial senders go to Review until an exact sender ID is registered. Import again after registering a sender to retry earlier review records without replacing already classified entries.
- Amounts are represented as integer centimes, not floating point.
- A transfer is suggested only when a unique equal principal debit and credit appear in different accounts within five minutes. The user must confirm. Transfer principal is excluded from external income/spending; charges remain expenses. Confirmed transfers can be undone.
- Latest reported SMS account balance is used as a checkpoint, plus later movements; otherwise an estimated opening balance plus recorded movements is used. Loan amounts and repayments are aggregate principal, not a bank-verified loan ledger. Due dates are manual.
- Privacy starts enabled. It masks displayed monetary amounts and charts; opening an edit form intentionally exposes its values. Explicit CSV export includes amounts and notes. The app has no INTERNET permission, no servers, analytics SDKs, message-body retention or background upload. Android backup and screenshots are disabled. The Room database resides in the Android application sandbox; it is not separately database-encrypted.

## Privacy and SMS validation

No real SMS templates were supplied. All test strings are invented, not verified bank formats. Sender names/short codes are provisional and not authenticated; sender spoofing is possible. Expense/income parsing and fee interpretation must be verified before treating totals as accurate. Messages in Amharic or templates with unfamiliar wording are routed to review when recognizable as financial, not automatically assigned amounts. OTP filtering rejects common English indicators; unknown non-financial texts are ignored and no raw text is persisted. Review records are intentionally sparse; inspect the original privately in the phone's messaging app.

For parser refinement, use a few manually redacted examples per bank for money in, money out, fee/VAT, transfer, cash withdrawal, loan and repayment. Replace personal names, full identifiers, transaction IDs and amounts consistently with synthetic values; do not provide OTPs, PINs or passwords.

## Test checklist

The JUnit source under app/src/test includes synthetic cases for all 32 banks, directory aliases, custom future bank registration matching, wallets, CBE, telebirr, CBE Birr, fees, balances, loans, OTP rejection, unknown messages, transfer ambiguity, accounting and CSV. Run them with the command above; they have not been run on this host.

On a test Android device/emulator, verify onboarding when each permission is granted/denied, empty state, manual creation, edit/delete, privacy, background receiving, importing twice, transfer pair/unpair, Ethiopian date conversion (including New Year/Pagume), receipt balance checkpoints, CSV and rotation/process restart. For SMS testing use synthetic messages on a test device, not a personal inbox. Android may block certain SMS access regardless of requesting permissions.

## Known limitations before personal production use

- Android build, instrumentation tests and UI rendering still require the SDK. Visual similarity is design-based rather than screenshot-verified.
- Exact bank templates, aliases, balance checkpoints, combined fees, account identity and loan semantics require real-template validation. Multiple accounts without distinguishable suffixes can be grouped. Incoming broadcast timestamp and inbox timestamp may differ; reference IDs or identical fingerprints deduplicate, so messages without IDs can occasionally duplicate. Deleting an imported record followed by re-import can recreate it.
- The receiver performs small local transactions; OS delivery can vary. The import is user-triggered and can be rerun after interruption. The app is not a bank and must not be used as the sole source of financial truth.
- Scope is a personal prototype; no remote backup, sync, bank integration, Play Store publication, or tested release signing.


## Publishing an update (in-app update prompt)

NEXA checks Firestore `appConfig/android` each time it opens. If a newer version is listed it shows
**Update / Later**; if the user's version is below `minVersionCode` it shows a full "Please update" screen.
The update downloads inside the app, is checked (must be NEXA, newer, and signed with the same key) and
Android's installer finishes it. Data is kept.

One-time setup in Firebase console → Firestore → Rules, add:

```
match /appConfig/{doc} {
  allow read: if true;     // everyone can see the latest version, even signed out
  allow write: if false;   // only you, from the Firebase console
}
```

Each release:

1. Raise `versionCode` / `versionName` in `app/build.gradle.kts` and build the release APK.
2. Upload it somewhere with a public https link. With the GitHub CLI:
   `scripts/publish-android-update.sh app/build/outputs/apk/release/app-release.apk "What's new"`
   (a private repo's release files need sign-in, so use a public repo or another host).
3. Firebase console → Firestore → collection `appConfig`, document `android`, fields:
   `latestVersionCode` (number), `latestVersionName` (string), `apkUrl` (string), `notes` (string),
   `minVersionCode` (number, 0 unless you must force everyone off an old version).

Every update must be signed with the same key as the installed app, or Android refuses it.
