# CBE Money Tracker

An offline-first native Android personal finance application built with **Kotlin**, **Jetpack Compose**, **Material 3**, and **Room**, tailored for **Commercial Bank of Ethiopia (CBE)** customers.

## Core Capabilities

- **Automatic CBE SMS Transaction Tracking**: Parses incoming and outgoing CBE/CBE Birr SMS alerts locally (`CbeSmsParser` + `CbeSmsReceiver`), ignores failed/declined transfers and OTPs, prevents duplicates via reference numbers + SHA-256 hashes, preserves timestamps, and includes a zero-permission Manual SMS Paste & Sample Tester fallback.
- **Smart Expense Reason Notifications & Smart Reason Memory**: Immediately notifies on outgoing CBE transfers with one-tap suggestion confirmation, inline quick reply, and detailed category selection. Dismissing a notification never loses the transaction (stored as `PENDING_REASON`). Remembers multiple reasons per recipient ranked by frequency and recency.
- **Unified Expense Categories & Predefined Subcategories**: Ships with the 8 default categories (merging legacy `የጧት ዳቦ` and `የምሳና የራት ዳቦ` into `የምግብ`) and the 10 predefined subcategories under `አንዳንድ ወጪዎች`.
- **Income & Rental Income Management**: Tracks default income streams (`የቤት ኪራይ`, `ደመወዝ`, `የደሴው ቤት`) plus custom sources, and provides a full Ethiopian-calendar rental register with tenants, expected rent, full/partial/unpaid/overdue tracking, and yearly reports.
- **Ethiopian & Gregorian Calendar Engine**: Exact Julian Day Number bidirectional conversion supporting leap years (Pagume 5/6 days) and historical years (e.g., 2019 & 2020 E.C.).
- **Financial Dashboard & Advanced Analytics**: Explicitly separates Calculated Tracked Balance from the latest CBE SMS Account Balance, renders native Compose charts, supports 14+ timeframes + custom date ranges + granular filters + side-by-side 2-period comparison.
- **Offline Styled Excel (.xlsx) Export & Original Workbook Import**: Pure-Kotlin OOXML engine exporting up to 8 formatted worksheets (navy/blue headers, ETB formatting, frozen headers, auto-filters, Excel formulas, conditional formatting, and native charts) and importing the 4-sheet original Excel workbook (`የቤት ኪራይ መመዝገቢያ`, `ገቢና ወጪ`, `አንዳንድ ወጪዎች`, `summary of years`) with preview & confirmation.
- **Privacy First**: 100% offline Room SQLite storage, zero internet permission, zero external AI/cloud uploads, local JSON backup & restore via Android Storage Access Framework.

## Build & Test Commands

```bash
# Run all unit and Robolectric tests
./gradlew :app:testDebugUnitTest

# Build Debug APK
./gradlew :app:assembleDebug

# Build Release APK (requires upload keystore environment variables)
./gradlew :app:assembleRelease
```
