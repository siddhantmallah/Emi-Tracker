# Launching Budgee

Package name: **`com.siddhantmallah.budgee`** (`com.loanly.app` is already taken on Play).
Pro product ID: **`budgee_pro`** (one-time, non-consumable).

## 1. Firebase (accounts and cloud backup)

1. Firebase project: **Budgee** (`budgee-b9592`). The Android app is registered with the fingerprints below.
   - Package name: `com.siddhantmallah.budgee`
   - Debug SHA-1: `7D:E5:A1:74:FC:B0:99:5F:4E:5F:97:00:DC:0D:52:19:DE:EE:F5:D5`
   - Debug SHA-256: `EC:90:3B:F3:AB:7B:B4:E7:34:AA:AA:1C:E8:C9:B3:E7:12:57:B2:09:FA:A0:E1:90:18:71:17:C6:3B:AF:07:13`
   - Upload key SHA-1: `C4:1A:A3:29:FF:F8:D3:09:79:96:89:F8:76:71:1C:56:48:B8:3A:30`
   - Upload key SHA-256: `20:A6:02:93:02:7C:4A:83:9C:57:D9:E4:C4:8E:FF:7C:04:14:FA:19:21:24:F2:0E:1B:0B:85:CF:B8:F6:58:B6`
   - After the first upload, also add the **Play app signing key** fingerprints (Play Console → Test and release → App integrity). Google sign-in fails on Play installs without them.
2. Download **`google-services.json`** into `app/`. The build picks it up automatically, and accounts turn on.
3. **Authentication → Sign-in method**: enable **Google**. It's the only way in, and sign-in is required to use the app. Set the support email shown on Google's consent screen.
4. **Analytics, Crashlytics, Performance**: nothing to set up beyond `google-services.json`. When the file is present, the build also applies the Crashlytics plugin so release crash reports are de-obfuscated. In the console, open Crashlytics once and launch a build so it starts receiving reports.
5. **AI Logic → Get started** with the **Gemini Developer API** (no billing needed). The app uses Gemini in the cloud (`gemini-3.8-flash`, see `PatternLearner.CLOUD_MODEL`) to learn shop names on phones without Gemini Nano. AI Logic enforces **App Check**. The app installs Play Integrity in release builds and the debug provider in debug builds (`AppCheckSetup.kt`). After the first Play upload, register the app under **App Check → Apps → Play Integrity** with the Play app signing SHA-256; for debug builds, add the token the app logs (tag `DebugAppCheckProvider`) under **Manage debug tokens**.
6. **Firestore Database → Create database** (production mode, region `asia-south1`), then publish the rules in [`firestore.rules`](../firestore.rules).

## 2. AdMob

1. Create an app in AdMob for `com.siddhantmallah.budgee` and an **adaptive banner** ad unit.
2. Add the live IDs to `gradle.properties` (or `~/.gradle/gradle.properties`, to keep them out of git):
   ```
   budgee.admobAppId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
   budgee.bannerAdUnit=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
   ```
   Debug builds always use Google's test IDs. Never tap live ads on your own phone.
3. In AdMob → **Privacy & messaging**, create a **GDPR** message (and a US states message if you'll publish there). The app shows it through Google's consent SDK.
4. Publish an `app-ads.txt` on the developer website you list in Play.

## 3. Release signing

```
keytool -genkeypair -v -keystore emitrack-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Create `keystore.properties` in the project root (it's in `.gitignore`):

```
storeFile=emitrack-upload.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

Build the bundle with `./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`. Keep the keystore and its passwords backed up somewhere safe.

## 4. Play Console

- **Countries**: Production → Countries/regions → add **India, United Kingdom, United States** and the **EU member states** only. The app's region setting (₹ £ $ €) defaults from the phone's country. SMS auto-tracking only understands Indian bank messages.
- **In-app product**: Monetize → Products → In-app products → create `budgee_pro`, set a price, and activate it.
- **Privacy policy**: `https://siddhantmallah.github.io/Emi-Tracker/`, served by GitHub Pages from the `gh-pages` branch of this repo (the URL in `SettingsScreen.kt` → `PRIVACY_POLICY_URL`). When [`PRIVACY_POLICY.md`](PRIVACY_POLICY.md) changes, update `index.html` on `gh-pages` too.
- **Account deletion**: Play requires a web link as well as the in-app option: `https://siddhantmallah.github.io/Emi-Tracker/delete-account.html`.
- **Permissions declaration (SMS)**: READ_SMS / RECEIVE_SMS need the declaration form.
  - Core functionality: *SMS-based money management*. The app reads bank and lender SMS to track EMIs, loan dues and spending.
  - Attach a short video of the disclosure dialog → permission prompt → EMIs being ticked.
  - Google reviews this strictly. If it's rejected, ship without SMS (email notifications still work) and appeal.
- **Notification listener**: explain in the store listing and the declaration that it reads only email-app notifications to find bank emails. The in-app disclosure dialog covers this.
- **Data safety** (suggested answers, check them against your final build):

  | Data | Collected | Shared | Purpose | Optional |
  |---|---|---|---|---|
  | Email, name, phone (account) | Yes | No | Account management | Yes |
  | Financial info: loans, payments, expenses, income | Yes (only when signed in) | No | App functionality, backup | Yes |
  | SMS / emails | No (processed on device only) | No | — | — |
  | Credit card info: bank, card name, network, last 4 digits, limit and bill dates (never the full number, expiry or CVV) | Yes (only when signed in) | No | App functionality, backup | Yes |
  | Photos / camera (Scan card) | No (read in memory on device, never saved) | No | — | — |
  | Shop and payee names from bank SMS (no amounts, dates, accounts or people's names) | Yes, only on phones without Gemini Nano | Yes (Google, to classify them) | App functionality | Yes (Settings → Smart categories) |
  | Device or other IDs (advertising ID) | Yes | Yes (AdMob) | Advertising, analytics | No in the free tier |
  | App interactions, crash logs, diagnostics | Yes | No | Analytics, app performance | Yes (Settings switch; opt-in in EU/UK) |
  | Purchase history | Yes | No | App functionality | — |

  Data is encrypted in transit, and users can ask for deletion.
- **Financial features declaration**: the app is a *personal finance / budgeting* tool. It doesn't offer loans or connect users to lenders.
- **Content rating**: fill in the questionnaire (no objectionable content).
- **Target audience**: 18+.

## 5. Closed testing (beta)

1. Add `app/google-services.json` (section 1), then raise `versionCode` and build the bundle: `./gradlew testDebugUnitTest bundleRelease`.
2. Play Console → **Test and release → Testing → Closed testing → Create track** (or use *Alpha*).
   - **Testers**: an email list or a Google Group. Testers join through the opt-in link the track shows.
   - Upload `app/build/outputs/bundle/release/app-release.aab`, write release notes, and roll out.
3. Copy the **Play app signing** SHA-1 and SHA-256 into Firebase (section 1), or sign-in fails for testers.
4. The **SMS permissions declaration** and **Data safety** form must be submitted before any testing track goes out (section 4).
5. New personal developer accounts: production access needs a closed test with at least 12 testers opted in for 14 days in a row.

## 6. Before each release

- Raise `versionCode` / `versionName` in `app/build.gradle.kts`.
- `./gradlew testDebugUnitTest lintRelease bundleRelease`
- Test the release build from a testing track: Google sign-in, the first-run tour, smart categories (on a Gemini Nano phone and on one without), sync between two phones, the Pro purchase with a licence tester account, and ads with a test device.
