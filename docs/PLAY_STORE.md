# Launching EMI Track

Package name: **`com.siddhantmallah.emitrack`** (`com.loanly.app` is already taken on Play).
Pro product ID: **`emitrack_pro`** (one-time, non-consumable).

## 1. Firebase (accounts and cloud backup)

1. In the Firebase console, open your project → **Add app → Android**.
   - Package name: `com.siddhantmallah.emitrack`
   - Debug SHA-1: `7D:E5:A1:74:FC:B0:99:5F:4E:5F:97:00:DC:0D:52:19:DE:EE:F5:D5`
   - Debug SHA-256: `EC:90:3B:F3:AB:7B:B4:E7:34:AA:AA:1C:E8:C9:B3:E7:12:57:B2:09:FA:A0:E1:90:18:71:17:C6:3B:AF:07:13`
   - Later add the **upload key** and the **Play app signing key** fingerprints (Play Console → Test and release → App integrity). Google sign-in and phone OTP fail on Play installs without them.
2. Download **`google-services.json`** into `app/`. The build picks it up automatically, and accounts turn on.
3. **Authentication → Sign-in method**: enable **Google**, **Email/Password** and **Phone**.
   - Phone sign-in also needs the **Play Integrity API** turned on in Google Cloud for the project.
   - Phone OTP is billed per SMS after the free quota. Add test numbers while developing.
4. **Analytics, Crashlytics, Performance**: nothing to set up beyond `google-services.json`. When the file is present, the build also applies the Crashlytics plugin so release crash reports are de-obfuscated. In the console, open Crashlytics once and launch a build so it starts receiving reports.
5. **Firestore Database → Create database** (production mode, region `asia-south1`), then publish the rules in [`firestore.rules`](../firestore.rules).

## 2. AdMob

1. Create an app in AdMob for `com.siddhantmallah.emitrack` and an **adaptive banner** ad unit.
2. Add the live IDs to `gradle.properties` (or `~/.gradle/gradle.properties`, to keep them out of git):
   ```
   emitrack.admobAppId=ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY
   emitrack.bannerAdUnit=ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ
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
- **In-app product**: Monetize → Products → In-app products → create `emitrack_pro`, set a price, and activate it.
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
  | Device or other IDs (advertising ID) | Yes | Yes (AdMob) | Advertising, analytics | No in the free tier |
  | App interactions, crash logs, diagnostics | Yes | No | Analytics, app performance | Yes (Settings switch; opt-in in EU/UK) |
  | Purchase history | Yes | No | App functionality | — |

  Data is encrypted in transit, and users can ask for deletion.
- **Financial features declaration**: the app is a *personal finance / budgeting* tool. It doesn't offer loans or connect users to lenders.
- **Content rating**: fill in the questionnaire (no objectionable content).
- **Target audience**: 18+.

## 5. Before each release

- Raise `versionCode` / `versionName` in `app/build.gradle.kts`.
- `./gradlew testDebugUnitTest lintRelease bundleRelease`
- Test the release build from an internal testing track: sign-in (all three methods), sync between two phones, the Pro purchase with a licence tester account, and ads with a test device.
