# Fintozzi

**Financisto, rewritten for the next decade.**

[![Unit Tests](https://github.com/jmakovicka/fintozzi/actions/workflows/unit_tests.yml/badge.svg)](https://github.com/jmakovicka/fintozzi/actions/workflows/unit_tests.yml)
[![Device Tests](https://github.com/jmakovicka/fintozzi/actions/workflows/device_tests.yml/badge.svg)](https://github.com/jmakovicka/fintozzi/actions/workflows/device_tests.yml)

Fintozzi is a local-first personal finance tracker for Android inspired by [Financisto](https://github.com/dsolonenko/financisto). It keeps the depth, multi-currency bookkeeping precision, and no-cloud ownership of the original—rebuilt from scratch with **Kotlin**, **Jetpack Compose**, **Material 3**, **Room 3**, **Navigation 3**, **Hilt**, and **WorkManager**.

## Testing the app
* Join the tester Google Group first (required to unlock Play Store access):
https://groups.google.com/g/fintozzi-testers/
* Opt in to the test:
  - On the web (recommended first): https://play.google.com/apps/testing/dev.jmakovicka.fintozzi
  - On Android: https://play.google.com/store/apps/details?id=dev.jmakovicka.fintozzi
* Optional: Download a [demo backup file](doc/demo.backup)

## Screenshots

<table>
  <tr>
    <td align="center">
      <img src="./doc/screenshots/accounts-dark.png" width="220" alt="Accounts screen in dark mode" /><br />
      <sub><strong>Accounts</strong></sub>
    </td>
    <td align="center">
      <img src="./doc/screenshots/blotter-dark.png" width="220" alt="Blotter screen in dark mode" /><br />
      <sub><strong>Blotter</strong></sub>
    </td>
    <td align="center">
      <img src="./doc/screenshots/budgets-dark.png" width="220" alt="Budgets screen in dark mode" /><br />
      <sub><strong>Budgets</strong></sub>
    </td>
  </tr>
  <tr>
    <td align="center">
      <img src="./doc/screenshots/net-worth-report-dark.png" width="220" alt="Net Worth report in dark mode" /><br />
      <sub><strong>Net Worth Report</strong></sub>
    </td>
    <td align="center">
      <img src="./doc/screenshots/category-report-dark.png" width="220" alt="Category report in dark mode" /><br />
      <sub><strong>Category Report</strong></sub>
    </td>
    <td align="center">
      <img src="./doc/screenshots/transaction-edit-dark.png" width="220" alt="Transaction editor in dark mode" /><br />
      <sub><strong>Transaction Editor</strong></sub>
    </td>
  </tr>
</table>

## Highlights

- **Accounts & Multi-Currency Bookkeeping**: Track cash, bank accounts, debit/credit cards (with limit progress), electronic wallets, assets, and liabilities, with home-currency totals and per-currency breakdowns.
- **Fast Blotter & Flexible Entries**: Record expenses, income, transfers (including multi-currency with custom rates), and split transactions with custom category attributes, templates, inline calculator, fuzzy search, multi-criteria filtering, and mass clear/reconcile/delete operations.
- **Budgets & Cash-Flow Planner**: Set recurring or one-off spending budgets and savings goals scoped by currency, account, category subtrees, or projects, and forecast upcoming balances in the Planner.
- **Reports & Net Worth Trends**: Inspect net worth over time with interactive charts and drill down into income/expense breakdowns by period, category, payee, or project.
- **Scheduled Transactions & Auto-Backups**: Automate recurring entries and scheduled notifications via `WorkManager`, plus automatic local backups using Android's Storage Access Framework (SAF).
- **Financisto `.backup` & CSV Compatible**: Restore existing Financisto `.backup` files directly (with running-balance rebuilds) and export or import transactions via CSV.
- **Local-First & Adaptive**: All data stays on your device in Room 3 with zero telemetry; network access is used solely when you fetch exchange rates. Adapts across phones and tablets with Material 3 light/dark themes.

## Tech Stack

- **UI**: Jetpack Compose, Material 3 (Adaptive Navigation Suite), Vico charts
- **Navigation**: Jetpack Navigation 3 (with Material 3 Adaptive)
- **Persistence**: Room 3 (with exported schemas & Paging 3)
- **DI & Background Work**: Hilt, WorkManager
- **Networking**: Retrofit + `kotlinx.serialization` (exchange rate providers)
- **On-Device Receipt Scanning**: Google ML Kit (Document Scanner, Text Recognition, GenAI Prompt API / Gemini Nano)
- **Testing**: JUnit 5 (Jupiter), Compose UI Tests, Truth, Compose Preview Screenshot Testing

## Documentation

- [Contributor Guide](./CONTRIBUTING.md)
