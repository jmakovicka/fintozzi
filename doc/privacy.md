# Privacy Policy for Fintozzi

**Effective Date:** December 6, 2026  
**Developer:** Jindřich Makovička  
**Contact:** makovick@gmail.com  
**Application:** Fintozzi (`dev.jmakovicka.fintozzi`)

## 1. Overview
Fintozzi is a local-first personal finance application for Android. Your financial records are stored locally on your device. **The developer does not operate backend servers, require user accounts, collect your financial records, display advertisements, or sell or share your personal data.**

Certain optional features—such as downloading currency exchange rates or scanning receipts with on-device Google ML Kit and Gemini Nano—involve limited network requests or third-party SDK operational telemetry as described below.

## 2. Data Stored Locally on Your Device
* **Local Database and Preferences:** All financial records you enter or import into Fintozzi—including accounts, balances, transactions, split and scheduled transactions, categories, custom attributes, payees, tags, budgets, currencies, exchange rates, notification templates, and app settings—are stored locally in a private database and preferences store on your Android device.
* **No Developer Servers or Accounts:** Fintozzi does not require registration or sign-in, and the developer has no access to your financial data.
* **Manual and Automatic Backups & CSV Exports:** Fintozzi lets you export and import CSV files, manually create or restore `.backup` files, and optionally configure scheduled automatic backups to a folder you choose via Android's Storage Access Framework (SAF). Exported `.backup` files are GZIP-compressed and `.csv` files are plain text; **Fintozzi does not encrypt exported backup or CSV files**. Once written to a local folder or third-party storage provider you choose, those files are governed by the security and privacy practices of that storage location or provider.
* **Android System Backup and Device Transfer:** Fintozzi has Android's standard Auto Backup and device-to-device transfer enabled (`allowBackup="true"`). Depending on your Android device settings, the Android operating system may automatically back up Fintozzi's local database and preferences to your personal Google Account or transfer them during device setup. This process is managed by Android under your Google Account settings, and the developer cannot read or access those backups.

## 3. Optional Features and How They Process Data
* **Online Exchange Rate Downloads:** Only when you explicitly request exchange rate updates, Fintozzi connects over HTTPS directly from your device to the third-party provider you selected in Preferences:
  * **FreeCurrencyRates** (`freecurrencyrates.com`)
  * **Frankfurter** (`api.frankfurter.dev`)
  * **FloatRates** (`floatrates.com`)
  
  Fintozzi sends only standard ISO currency codes (and, where supported, a requested date)—never your balances, transaction amounts, or personal records. As with any HTTPS request, the chosen provider receives your IP address and standard HTTP request metadata subject to its own privacy policy.
* **On-Device Receipt Scanning:** When you choose to scan a receipt, Fintozzi uses Google Play Services' ML Kit Document Scanner so you can capture a receipt photo with your camera or pick an existing image from your device gallery. Text recognition (ML Kit Text Recognition) and structured transaction extraction (ML Kit GenAI Prompt API powered by Gemini Nano via Android AICore) run **entirely on your device**. Fintozzi does not upload receipt images or extracted text to external servers and does not store receipt images in its database. When first used, Google Play Services or Android AICore may download required on-device ML models over the network.
* **Automatic Transactions from Notifications:** If you explicitly grant Android **Notification Access** to Fintozzi, the app's `NotificationListenerService` reads incoming notification titles, text, and source app package names (such as from banking apps or Google Wallet) solely on your device to match your configured notification templates or enabled app specializations.
  * Active notifications are held only in temporary device memory (for deduplication and the Active Notifications inspector) and are cleared when dismissed or when the listener disconnects.
  * When a notification matches a rule, Fintozzi creates a local transaction in your database and, unless you turn off this setting in Preferences, saves the notification text in that transaction's note field.
  * Notification contents are never transmitted off your device. You can revoke Notification Access at any time in Android Settings.

## 4. Third-Party Services, Telemetry, and Advertising
* **No Advertising or Developer Analytics:** Fintozzi contains no advertisements and does not include ad networks, behavioral tracking, or developer-operated analytics or crash-reporting SDKs.
* **Google ML Kit & Google Play Services Telemetry:** To provide on-device receipt scanning, Fintozzi integrates Google ML Kit SDKs (Document Scanner, Text Recognition, and GenAI Prompt API) via Google Play Services and Android AICore. Although receipt images, OCR text, and prompts remain on your device and are not sent to Google, Google's ML Kit SDK collects limited operational and diagnostic telemetry over HTTPS—including device model and OS version, ML hardware accelerator availability, app package name and version, API configuration, inference latency, input/output sizes, lifecycle events and error codes, and device or per-installation identifiers—to maintain, debug, and improve ML Kit APIs and prevent abuse. Google's processing of this telemetry is governed by [Google's Privacy Policy](https://policies.google.com/privacy) and the [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms). According to Google's ML Kit documentation, ML Kit does not transfer this data to third parties.
* **Google Play Store:** If you install Fintozzi from the Google Play Store, Google Play may collect standard installation, crash, and diagnostic telemetry in accordance with [Google's Privacy Policy](https://policies.google.com/privacy) and your device's diagnostic settings.

## 5. Permissions
Fintozzi uses only the permissions needed for the features you use:
* **Internet & Network State (`INTERNET`, `ACCESS_NETWORK_STATE`):** Used when you download exchange rates and by Google Play Services / ML Kit to download on-device models and send SDK diagnostic telemetry.
* **Notifications (`POST_NOTIFICATIONS`, optional):** Used to show reminders for scheduled transactions and alerts when a transaction is automatically created from a matched notification.
* **Notification Access (`BIND_NOTIFICATION_LISTENER_SERVICE`, optional):** Enabled manually in Android Settings only if you choose to parse notifications from other apps into transactions.
* **Storage Access Framework (SAF, user-initiated):** Used when you select a file or folder for manual backups, scheduled automatic backups (using persistable folder access), or CSV import/export. Fintozzi does not request broad device storage permissions.
* **Camera & Gallery Access (optional, via ML Kit Document Scanner):** Used only when you initiate a receipt scan.
* **Background Scheduling (`RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`):** Used by Android's WorkManager to run scheduled transactions and automatic local backups reliably across device restarts.

## 6. Data Security
* Your financial database and settings are stored inside Android's private application sandbox, protected by Android's OS-level isolation and your device's lock screen and encryption.
* Network requests made by Fintozzi (to exchange rate providers) and by Google ML Kit use HTTPS encryption in transit.
* Exported `.backup` and `.csv` files are **not encrypted by Fintozzi**; please store and transfer exported files only in locations you trust.

## 7. Data Retention and Deletion
Because all financial records are stored locally on your device, you retain full control over them:
* You can edit or delete individual accounts, transactions, categories, payees, tags, budgets, and notification templates directly within the app.
* To delete all local app data, use Android Settings (**Apps → Fintozzi → Storage → Clear storage**) or uninstall Fintozzi.
* Clearing app data or uninstalling Fintozzi removes the local database and preferences from your device, but does not delete `.backup` or `.csv` files you exported to external folders or cloud storage, nor any backup stored in your personal Google Account via Android Backup; those must be deleted directly from those locations.

## 8. Children's Privacy
Fintozzi is a personal finance utility intended for adults (18 years of age and older) and is not directed to children or minors. We do not knowingly collect personal information from anyone under 18 (or the applicable age of digital consent in your jurisdiction).

## 9. Changes to This Privacy Policy
If future updates to Fintozzi change how data is handled, this Privacy Policy will be updated before those changes take effect, and the revised version will be posted at this URL with an updated effective date.

## 10. Contact
If you have any questions about this Privacy Policy or Fintozzi's data practices, please contact:  
**Jindřich Makovička**  
Email: makovick@gmail.com
