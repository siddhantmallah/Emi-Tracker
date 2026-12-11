# Budgee – Privacy Policy

_Last updated: 11 December 2026_

Budgee ("the app") is published by **Siddhant Mallah, an independent developer** ("we"). This policy explains what the app collects, why, and the choices you have. Contact: open an issue at https://github.com/siddhantmallah/Emi-Tracker/issues.

## What stays on your phone

- **SMS messages.** If you allow SMS access, the app reads messages on your phone to find those from banks, lenders and card issuers. From them it reads EMI payments and bounces, due dates, loan balances, interest-rate changes, card bills and debit amounts. This happens only on your phone. Message text is never uploaded, shared, sold or used for advertising. OTPs and personal messages are skipped and not stored.
- **Email notifications.** If you allow notification access, the app reads the notifications of email apps (sender, subject and preview) to find bank emails, in the same way and for the same purpose. Emails that aren't about money are ignored and not stored. The app cannot open your mailbox.
- **Detected messages** (amount, date, lender and a short excerpt) are stored in the app's private database on your phone, so you can review and undo what the app did with them. If a message contains a full card number, it is masked to its last 4 digits before it is stored.
- **Camera.** If you choose **Scan card**, the app uses the camera to read the card in front of it. The picture is read on your phone, in memory, and never saved, uploaded or shared. The app keeps only the card's last 4 digits, its network (such as Visa or RuPay) and the bank and card name printed on it. Screenshots are blocked while the scanner is open.

You can turn these off at any time in your phone's settings.


## Smart categories (AI)

To sort your spending into groups like food or travel, the app works out what unfamiliar shops are with Google's Gemini AI. On phones that have **Gemini Nano**, this runs entirely on your phone. On other phones, the app sends **only the shop or payee name** (for example "Shree Sai Traders") to **Gemini through Google Firebase AI Logic**. Amounts, dates, account numbers, message text and names that look like people's are never sent. The answers are stored on your phone. You can turn this off in **Settings → Smart categories**, which also forgets what was learned.
## Your account

You sign in with your **Google account**, through **Google Firebase Authentication**. We receive your name, email address and a user ID from Google. Your loans, EMI payments, expenses, income and card bills are then stored in **Google Cloud Firestore** under your account, so you can restore them on another phone. Message text is never stored there.

You can delete your account and its cloud data at any time in **Settings → Delete account**, or by following the steps at https://siddhantmallah.github.io/Emi-Tracker/delete-account.html. We delete it within 30 days.

## Usage and crash reports

To find bugs and see which features are used, the app can send anonymous usage events (for example "a loan was saved" or "the Plan screen was opened"), crash reports and performance timings to **Google Firebase Analytics, Crashlytics and Performance Monitoring**. These include your device model, Android version, app version, a random installation ID, your chosen region and theme. They never include amounts, lender or loan names, message text, your email or your phone number.

In the EU and UK this is off until you agree to it. Elsewhere it's on by default. You can turn it off any time in **Settings → Usage & crash reports**.

## Advertising

The free version shows ads from **Google AdMob**. AdMob may use your device's advertising ID and collect usage data to show and measure ads, as described in Google's policy: https://policies.google.com/technologies/ads. Where required by law (for example in the EEA and UK), the app asks for your consent first, and you can change it in **Settings → Ad privacy choices**. Budgee Pro removes all ads.

## Purchases

The Pro purchase is processed by **Google Play**. We don't receive your payment details.

## Card details

Budgee tracks your credit-card bills; it does not make card payments. It never asks for, stores or uploads a full card number, the expiry date or the CVV. For each card it keeps only the bank, the card's name, its network, the **last 4 digits**, and the limit and dates you choose to enter, which is what the RBI's card-on-file rules allow an app to keep for tracking. Our cloud database refuses any card record that holds more than this.

## Security

Data on your phone is stored in the app's private storage, and you can protect the app with your fingerprint, face or screen lock. Data in your account is sent over encrypted connections and is readable only after signing in as you.

## Children

The app is not directed at children under 13 (or the minimum age in your country).

## Changes

We will update this page if this policy changes, and show the new date at the top.
