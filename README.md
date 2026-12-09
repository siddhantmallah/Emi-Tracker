# EMI Track

An Android app that tracks your loans, EMIs and recurring expenses, shows where your money goes, and builds a plan to make you debt-free sooner.

Built with Kotlin, Jetpack Compose (Material 3), Room, WorkManager, Firebase, AdMob and Play Billing. Without an account, all data stays on the device.

## What's new in 1.2

- **New look: Kinetic Bento.** Bone and ink tiles with a lime accent, a floating tab bar whose selected tab stretches open, spring presses and haptics, count-up numbers, animated bars and a turning health-score badge. Dark mode included.
- **New Home**: free cash with a money-flow chart, health score, debt-free date with progress, the top insight, and "Up next" with one-tap EMI ticks.
- **Regions**: India (₹, lakh/crore), UK (£), US ($) and EU (€), picked from the phone's country and changeable from Home or Settings.
- **Faster sign-in**: Google's one-tap sheet first, with email and phone a tap away. New users can restore a backup straight from the welcome screen.
- **Metrics**: Firebase Analytics, Crashlytics and Performance Monitoring. They're off until settings are read, opt-in in the EU and UK, and never record amounts, lenders or message text.

## What's new in 1.1

- **Accounts and cloud backup** (Firebase): sign in with Google, email + password or phone OTP. Loans, EMI ticks, expenses and income sync to your account and restore on another phone; SMS and email text never leave the device. In-app account deletion.
- **Look**: Lucide icons, Material You colours (Android 12+), glass cards over a soft backdrop with frosted top and bottom bars, and a System / Light / Dark setting.
- **App lock** with fingerprint, face or the phone's screen lock.
- **EMI calculator** with a two-offer comparison (interest and processing fee).
- **CSV export** of loans, EMI payments, expenses and income.
- **Card and credit-line bills** read from messages show in "Upcoming payments".
- **Ads** (AdMob, with Google's consent form) and a one-time **Pro** purchase that removes them.
- Play Store setup, privacy policy draft and data-safety answers: see [docs/PLAY_STORE.md](docs/PLAY_STORE.md).

## Features

**Loans & EMIs**
- Loan type, lender, principal, interest rate, tenure, EMI (auto-calculated if left blank), start date and EMI due day
- Optional "current outstanding" for loans you have already prepaid
- Shows EMIs paid, remaining tenure, outstanding balance, principal repaid %, next due date, closure date, interest paid so far and interest still to pay
- **EMI ticks**: every EMI has a checkbox. The outstanding balance, interest and closure date come from what is ticked. A missed EMI shows as overdue and keeps its interest on the balance. EMIs already due when you add a loan are ticked for you; untick any you missed
- Log prepayments and balance corrections, which lower the outstanding straight away
- Overdue EMIs show on the dashboard, the loans list, in insights and in the daily reminder; tick an EMI right from "Upcoming payments"
- Loan detail: "close it faster" scenarios, a prepayment simulator (lump sum, extra each month, yearly EMI step-up, extra EMI each year) and a year-by-year principal/interest table

**Cash flow**
- Monthly income from several sources
- Recurring expenses with category, amount, frequency (monthly, quarterly, half-yearly, yearly), due day, start date, optional tenure with remaining months, Need/Want/Saving type and an auto-debit flag
- Category breakdown, with non-monthly bills converted to a monthly equivalent

**Dashboard**
- Free cash per month, savings rate, income vs EMIs vs expenses
- Financial health score (0–100), based on savings rate, EMI-to-income (FOIR), the share of high-interest debt and lifestyle spending
- Debt-free date, total outstanding, interest left and weighted average rate
- A donut chart of where the money goes, upcoming payments for the next 30 days, and top insights

**Plan & insights**
- Payoff accelerator: pick an extra monthly amount and compare current path vs **Avalanche** (highest rate first) vs **Snowball** (smallest balance first), with freed EMIs rolled into the next loan. Shows the debt-free date, months saved, interest saved and payoff order
- "Where you can save": suggested cuts for each category, with tips and how much sooner you would be debt-free
- 50/30/20 budget check
- Rule-based insights, for example: overspending, low savings rate, high FOIR, costly debt and refinancing savings, a 0.5% rate negotiation, a 5% yearly EMI step-up, one extra EMI a year, loans and expenses that end soon (roll them over), term insurance cover, emergency fund target, subscription audit

**Auto-track from SMS** (Home → Auto-track, after you allow SMS access)
- Reads bank, NBFC and card SMS on the device: the last 6 months on first run, every new SMS as it arrives, and the inbox once a day
- EMI debits and lender receipts tick the matching EMI; a bounced or overdue EMI is unticked. Applied changes can be undone
- Plain bank debits count too: a debit of exactly a loan's EMI within 4 days of its due date, or a payment whose payee is the lender, ticks the EMI. A payment made while an EMI is overdue clears the oldest overdue EMI first. An EMI-sized transfer to a person is only suggested
- Penalty and charge alerts, bill reminders for credit lines (Freo, MoneyTap) and loan approvals or applications are recognised and kept apart from bounces and spending
- "Re-read all messages" undoes every tick change made from messages and reads the inbox again, e.g. after an update to the rules
- Matches messages to loans by lender (from the sender ID such as `VM-HDFCBK` or the text), EMI amount, loan type and the account's last digits
- Also catches EMI due reminders, outstanding-balance updates, interest-rate changes, disbursals, closures/NOCs and credit card bills. Balance, rate and EMI changes are suggested for review, not applied
- Debits (UPI, card, net banking) are grouped by merchant and category into "Spent this month" against your plan, and payees charged the same amount for 2+ months are offered as recurring expenses
- OTPs, promotions and loan offers are skipped. Nothing leaves the phone

**Bank emails** (Auto-track → Allow notification access)
- Reads new emails from the notifications of Gmail, Outlook, Yahoo, Samsung Email, Proton, Spark, Zoho, Rediffmail and other mail apps, using the same rules as SMS
- Sees each email's sender, subject and preview only. Emails that aren't about money are dropped without being stored, and emails from before access was given aren't read
- On Android 13+, a sideloaded APK may show "Restricted setting". Open App info → ⋮ → Allow restricted settings, then grant access

**Reminders**
- A daily background check sends a notification for overdue EMIs and for EMIs and bills due within 2 days

**Sample data**
- On the welcome screen, tap "Explore with sample data", or use ⋮ → "Add sample data" on the dashboard

## Build & run

Requirements: a recent Android Studio with JDK 17 and the Android 16 (API 36) SDK. Gradle 8.14, AGP 8.13, Kotlin 2.4.

1. In Android Studio, choose **File → Open** and select this folder.
2. Let Gradle sync. For accounts, put your Firebase `google-services.json` in `app/` (see [docs/PLAY_STORE.md](docs/PLAY_STORE.md)); the app builds without it.
3. Run the `app` configuration on an emulator or a device running Android 8.0 (API 26) or later.

Unit tests for the loan math, schedule and payoff planner are in `app/src/test`. Run them with:

```bash
./gradlew testDebugUnitTest
```

> `gradlew` / `gradle-wrapper.jar` are created the first time Android Studio syncs the project. You can also run `gradle wrapper` if Gradle is installed.

## Project layout

```
app/src/main/java/com/loanly/app/
├── data/        Room entities, DAOs, database, repository, sample data
├── domain/      LoanMath (amortisation), Status (due dates, remaining tenure),
│                FinanceSummary, PayoffPlanner (avalanche/snowball), InsightsEngine
├── reminders/   WorkManager worker + notifications
├── scan/        SMS reader and receiver, EmailNotificationListener (mail-app notifications), MessageParser (bank/lender SMS rules), Lenders,
│                MessageMatcher (message → loan → tick/untick/suggestion), SpendAnalysis
├── ui/          Navigation root, ViewModel, theme, shared components, screens
└── util/        Formatting helpers: ₹ with Indian grouping, lakh/crore short forms
```

## Assumptions

- Interest is calculated monthly on the reducing balance, which is standard for Indian bank loans.
- The first EMI falls on the due day on or after the start date. Months shorter than the due day use their last day.
- An EMI counts as paid only when it is ticked, by you or from an SMS. Upgrading from version 1 ticks every EMI that had fallen due, so existing loans keep their numbers.
- Entering a "current outstanding" on a loan adds a balance correction, so later ticks keep reducing it.
- SMS parsing is rule-based and tuned to Indian bank formats. Unusual formats may be missed or need review.
- `READ_SMS` / `RECEIVE_SMS` are restricted on Google Play: publishing there needs the SMS permissions declaration (the "SMS-based money management" use case). Sideloaded builds are not affected.
- Insights are guidance based on common personal-finance rules of thumb, not financial advice.
