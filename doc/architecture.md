# Fintozzi Architecture & Domain Reference

This document describes the architecture, data model, bookkeeping invariants, and major subsystems of **Fintozzi**—a modern Android personal finance tracker built with Kotlin, Jetpack Compose, Material 3, Navigation 3, Room 3, Hilt, and WorkManager.

---

## Table of Contents

1. [High-Level Architecture & Package Layout](#1-high-level-architecture--package-layout)
2. [App Shell, Navigation & Deep Links](#2-app-shell-navigation--deep-links)
3. [Database Schema & Data Model](#3-database-schema--data-model)
4. [Domain & Bookkeeping Invariants](#4-domain--bookkeeping-invariants)
5. [Backup, Restore & Legacy Financisto Compatibility](#5-backup-restore--legacy-financisto-compatibility)
6. [Subsystems & Background Processing](#6-subsystems--background-processing)

---

## 1. High-Level Architecture & Package Layout

Fintozzi is a single-module Android application organized into three primary layers (`ui/`, `data/`, `db/`) wired together with Hilt (`di/`):

```mermaid
flowchart TD
    subgraph UI["UI Layer (Jetpack Compose + Material 3 + Navigation 3)"]
        Shell["MainActivity / FintozziApp\nNavigationSuiteScaffold + NavDisplay"]
        Features["ui/<feature>/api (NavKeys)\nui/<feature>/impl (Screens, ViewModels, EntryProviders)"]
        Common["ui/common (Shared components, calculators, pickers)"]
    end

    subgraph Data["Data & Domain Layer"]
        Repos["data/repository/*\n@Singleton Repositories (multi-DAO transactions, Flows)"]
        Domain["Pure-Kotlin Domain Logic\naccount/, attribute/, backup/, blotter/, budget/, category/,\ncsv/, currency/, format/, planner/, reports/, scheduled/,\ntotals/, transaction/"]
        Prefs["data/preferences/*\nAppPreferencesStore (SharedPreferences)"]
    end

    subgraph DB["Persistence Layer (Room 3)"]
        MainDB["MainDatabase (SQLite, schema v4)"]
        DAOs["db/dao/* (suspend & Flow DAOs)"]
        Entities["db/entities/* & db/views/*"]
    end

    subgraph Platform["Background & Platform Integrations"]
        Work["WorkManager\nScheduledTransactionWorker, AutoBackupWorker"]
        Notif["FintozziNotificationListenerService\nNotificationTemplateMatcher + Processor"]
        Net["Retrofit + kotlinx.serialization\nFrankfurter, FloatRates, FreeCurrency APIs"]
        ML["ML Kit Document Scanner + OCR\n+ Gemini Nano (AICore) Receipt Scanner"]
    end

    Shell --> Features
    Features --> Common
    Features --> Repos
    Features --> Prefs
    Features --> ML
    Repos --> Domain
    Repos --> DAOs
    Repos --> Net
    DAOs --> MainDB
    MainDB --> Entities
    Work --> Repos
    Work --> Prefs
    Notif --> Repos
```

### Package Overview (`app/src/main/java/dev/jmakovicka/fintozzi/`)

| Package | Responsibility |
|---|---|
| Root (`FintozziApplication`, `MainActivity`, `LauncherShortcutDeepLink`) | Application initialization (`HiltWorkerFactory`, startup sync of auto-backup and scheduled transactions), edge-to-edge Compose host, and deep-link routing. |
| `di/` | Hilt modules (`AppModule`, `DatabaseModule`, `NetworkModule`, `NotificationModule`, `ReceiptModule`). |
| `db/` | Room 3 `MainDatabase`, entities (`db/entities/`), DAOs (`db/dao/`), SQL views/projections (`db/views/`), and type converters (`db/converters/`). |
| `data/repository/` | `@Singleton` repositories coordinating multi-DAO atomic writes (`immediateTransaction`), balance rebuilds, and reactive `Flow` composition. |
| `data/<domain>/` | Pure-Kotlin calculators, parsers, codecs, formatters, recurrence engines, and remote API clients kept free of Android dependencies wherever possible for fast JUnit 5 JVM testing. |
| `ui/navigation/` | Navigation 3 `NavigationState`, `Navigator`, and `TopNavKey` / `NavigationSuiteNavKey` abstractions. |
| `ui/common/` | Reusable Compose primitives (`TopBar`, `FloatingBottomBar`, `TotalsBreakdownScreen`, `ExpandedModalBottomSheet`, `CalculatorSheet`, `EntitySelectorField`, `AmountInputRow`, `LabeledSwitchRow`, `PeriodSelector`, `PickerSearchField`, `FuzzySearchMatcher`, `SetupBootstrapGuide`, etc.). |
| `ui/<feature>/api/` & `impl/` | Feature slices (`account`, `blotter`, `budgets`, `reports`, `menu`, `entities`, `scheduled`, `planner`, `csvexport`, `csvimport`, `preferences`, `about`). `api/` exposes `@Serializable` `NavKey`s; `impl/` holds `internal` Compose screens, ViewModels, and Hilt-multibound `EntryProviderInstaller`s. |

---

## 2. App Shell, Navigation & Deep Links

- **Adaptive Navigation Shell:** [`MainActivity`](../app/src/main/java/dev/jmakovicka/fintozzi/MainActivity.kt) hosts a Material 3 Adaptive `NavigationSuiteScaffold` (bottom navigation bar on compact screens, navigation rail on wider screens) over a Navigation 3 `NavDisplay`.
- **Entry Provider Multibinding:** Each feature binds an `EntryProviderInstaller` into `Set<EntryProviderInstaller>` via Hilt, keeping feature screens decoupled from `MainActivity`. Parameterized screens use `@HiltViewModel(assistedFactory = ...)`.
- **Destination Tiers** ([`TopNavKey.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/navigation/TopNavKey.kt)):
  - **`TopNavKey`** (top-level tabs; navigation suite shown and active tab highlighted):
    - `AccountNavKey` (Accounts)
    - `BlotterNavKey` (Blotter)
    - `BudgetsNavKey` (Budgets)
    - `ReportsNavKey` (Reports)
    - `MenuNavKey` (Menu hub)
  - **`NavigationSuiteNavKey`** (secondary screens; navigation suite stays visible with no tab highlighted): e.g. `AccountBlotterNavKey`, `BudgetBlotterNavKey`.
  - **Plain `NavKey`** (full-screen flows and editors; navigation suite hidden): e.g. `AccountEditNavKey`, `TransactionEditNavKey`, `FilteredBlotterNavKey`, `MassOperationsNavKey`, `BudgetEditNavKey`, `TotalsReportNavKey`, `BarReportNavKey`, `*TotalsNavKey`, `EntitiesNavKey` and entity list/edit screens, `ScheduledListNavKey`, `PlannerNavKey`, `CsvExportNavKey`, `CsvImportNavKey`, `PreferencesNavKey`, `AboutNavKey`.
- **Deep Links:**
  - **Home screen launcher shortcuts** (`res/xml/shortcuts.xml` → [`LauncherShortcutDeepLink`](../app/src/main/java/dev/jmakovicka/fintozzi/LauncherShortcutDeepLink.kt)): static shortcuts for *New transaction* and *New transfer* opening `TransactionEditNavKey`.
  - **Scheduled & notification deep links** ([`ScheduledNotificationDeepLink`](../app/src/main/java/dev/jmakovicka/fintozzi/data/scheduled/ScheduledNotificationDeepLink.kt)): open a created transaction in `TransactionEditNavKey` or open `MassOperationsNavKey` pre-filtered to `RESTORED` transactions.
- **First-Run Setup:** When no currencies or accounts exist, `SetupBootstrapGuide` (`SetupBootstrapRepository` / `SetupBootstrapViewModel`) guides the user through choosing a default currency, creating an initial account, or restoring a `.backup` file.

---

## 3. Database Schema & Data Model

Fintozzi uses **Room 3** ([`MainDatabase`](../app/src/main/java/dev/jmakovicka/fintozzi/db/MainDatabase.kt), currently `SCHEMA_VERSION = 4`) with exported schema JSONs in `app/schemas/dev.jmakovicka.fintozzi.db.MainDatabase/` and strictly non-destructive migrations (`MIGRATION_1_2`, `MIGRATION_2_3`, `MIGRATION_3_4`).

### Core Modeling Choices
- **Type-safe IDs & Money:** `@JvmInline value class` wrappers in [`EntityId.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/EntityId.kt) (`AccountId`, `TransactionId`, `CategoryId`, `CurrencyId`, `PayeeId`, `TagId`, `AttributeId`, `BudgetId`, `NotificationTemplateId`), [`Amount`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Amount.kt) for minor-unit integer storage, and [`Money`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Money.kt) for currency-bound domain arithmetic.
- **No Sentinel Rows:** Unlike legacy Financisto (`_id = 0` / `_id = -1` rows), Fintozzi uses nullable foreign keys (`categoryId`, `payeeId`, `parentId`, `toAccountId`, `originalCurrencyId`) and explicit booleans (`Transaction.isSplitParent`, `Transaction.deleteAfterExpired`).
- **Enforced Foreign Keys:** Room `@ForeignKey` constraints (`CASCADE`, `SET_NULL`, `RESTRICT`) enforce referential integrity at the SQLite level.
- **Time Types:** Timestamps are stored as `kotlin.time.Instant` (epoch ms) and calendar dates as `kotlinx.datetime.LocalDate` via `@ColumnTypeConverters`.

### Entities

| Group | Entities | Notes |
|---|---|---|
| **Currencies & Rates** | `Currency`, `CurrencyExchangeRate` | `Currency` stores per-currency decimal scale (`0..3`), separators, symbol format, and `isDefault` (home currency). `CurrencyExchangeRate` stores dated pairs `(fromCurrencyId, toCurrencyId, rateDate, rate)`. |
| **Accounts & Balances** | `Account`, `RunningBalance` | `Account` tracks `type` (`AccountType` capability flags), `totalAmount`, `totalLimit`, `sortOrder`, `isActive`, `isIncludeIntoTotals`, `isIncludeIntoReports`, `lastTransactionDatetime`. `RunningBalance` caches per-account running balances keyed by `(accountId, transactionId)`. |
| **Transactions** | `Transaction` | Unified table for `REGULAR`, `TEMPLATE`, and `SCHEDULED` entries (`TransactionType`), transfers (`toAccountId != null`), multi-currency expenses (`originalCurrencyId`, `originalFromAmount`), splits (`isSplitParent`, `parentId`), statuses (`TransactionStatus`), and scheduling metadata (`recurrence`, `notificationOptions`, `lastRecurrence`, `deleteAfterExpired`). |
| **Classification & Metadata** | `Category`, `Attribute`, `CategoryAttribute`, `TransactionAttribute`, `Payee`, `Tag`, `TransactionTag` | `Category` is an adjacency-list tree (`parentId`, `sortOrder`, `CategoryType`). `Attribute` defines typed custom fields (`TEXT`, `NUMBER`, `LIST`, `CHECKBOX`) attached to categories and inherited by descendants. `Payee` supports comma/newline `aliases` for notification/receipt matching. `Tag` is many-to-many via `TransactionTag`. |
| **Budgets** | `Budget`, `BudgetCategory`, `BudgetTag` | Targets either an account (`budgetAccountId`) or a currency (`budgetCurrencyId`), scoped to categories and tags via normalized join tables; recurring series materialize child period rows linked by `parentBudgetId`. |
| **Automation** | `NotificationTemplate` | Regex/placeholder patterns matching incoming Android notifications to create or suggest transactions. |

---

## 4. Domain & Bookkeeping Invariants

These invariants must be preserved across all repositories, DAOs, editors, importers, and migrations:

1. **Per-Currency Monetary Scale & Precision:**
   - Every stored `Amount` uses its currency's own minor-unit scale: `currency.storageDecimals == currency.displayDecimals == Currency.clampDecimals(currency.decimals)` (`0..Currency.MAX_DECIMALS`, currently `0..3`).
   - Never hardcode `2` decimals or a `100` multiplier; route formatting/parsing through [`MoneyFormatter`](../app/src/main/java/dev/jmakovicka/fintozzi/data/format/MoneyFormatter.kt) and cross-currency math through [`ExchangeRateMath`](../app/src/main/java/dev/jmakovicka/fintozzi/data/transaction/TransactionEditorMath.kt).
   - Changing a currency's `decimals` must atomically rescale all affected transactions, budgets, account limits, and rebuilt running balances via [`CurrencyAmountRescaler`](../app/src/main/java/dev/jmakovicka/fintozzi/data/currency/CurrencyAmountRescaler.kt) inside `CurrencyRepository.updateCurrency`.

2. **Sign Conventions:**
   - **Expense:** `fromAmount < 0`, `toAccountId == null`.
   - **Income:** `fromAmount > 0`, `toAccountId == null`.
   - **Transfer:** `fromAmount < 0` (out of `fromAccountId`), `toAmount > 0` (into `toAccountId`).
   - **Credit card limit:** `Account.totalLimit <= 0` (stored negative); remaining available credit = `abs(totalLimit) + totalAmount`.
   - **Budgets:** Positive `Budget.amount` = spending limit; negative `Budget.amount` = saving/income goal (`isSavingBudget`).

3. **Account Deletion — Orphan Transfer Preservation (`CASCADE` Trap):**
   - Both `Transaction.fromAccountId` and `Transaction.toAccountId` declare `onDelete = ForeignKey.CASCADE`.
   - **Never call `accountDao.delete(...)` directly**—doing so cascade-deletes transfers and corrupts the counterparty account's balance.
   - Always delete accounts through [`AccountRepository.deleteAccount`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/AccountRepository.kt), which inside a single `immediateTransaction`:
     1. Converts transfers *into* the deleted account (`toAccountId = id`) into plain expenses on `fromAccountId` (`toAccountId = null`, `toAmount = 0`).
     2. Converts transfers *out of* the deleted account (`fromAccountId = id AND toAccountId != null`) into plain incomes on `toAccountId` (`fromAccountId = toAccountId`, `fromAmount = toAmount`, `toAccountId = null`, `toAmount = 0`, `parentId = null`).
     3. Deletes remaining transactions with `fromAccountId = id`, then deletes the account.

4. **Split Transaction Invariants:**
   - A split parent has `isSplitParent = true`, `categoryId = null`, and `toAccountId = null`.
   - Each split child has `parentId = parent.id`, `fromAccountId = parent.fromAccountId`, `datetime = parent.datetime`, and `type = parent.type`.
   - The sum of children's `fromAmount` must equal the parent's `fromAmount` (enforced by `TransactionDao.checkSplits` and editor validation).
   - `Transaction.parentId` uses `onDelete = ForeignKey.RESTRICT`, so **split children must always be deleted before their parent**.
   - Account balance and `RunningBalance` updates apply to **the parent** (for `fromAccountId`) and to **split-transfer children** (for their `toAccountId` only—never double-counting `fromAccountId`).
   - UI operations (info, edit, duplicate, clear, reconcile, delete) triggered on a split child row always redirect to the parent transaction.

5. **Non-Balance Transaction Types (`TEMPLATE` & `SCHEDULED`):**
   - Only `TransactionType.REGULAR` rows affect `Account.totalAmount`, `Account.lastTransactionDatetime`, and `RunningBalance`.
   - `TEMPLATE` and `SCHEDULED` rows (including their split children) never alter account balances.
   - When materializing or duplicating into a `REGULAR` transaction, [`TransactionCopyHelper`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/TransactionCopyHelper.kt) copies splits, tags, and attributes while clearing `templateName`, `recurrence`, `notificationOptions`, `lastRecurrence`, and `deleteAfterExpired`.

6. **Category Tree Invariants:**
   - Every child category inherits its `CategoryType` (`INCOME` vs `EXPENSE`) from its root ancestor; changing a category's parent or root type must propagate `type` to its entire descendant subtree.
   - `Category.parentId` uses `ForeignKey.SET_NULL` (not `CASCADE`), so deleting a category must explicitly collect and delete its entire descendant subtree in [`CategoryRepository`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/CategoryRepository.kt) (`CategoryTreeHelper.collectSubtreeIds`).
   - The parent category picker must exclude the edited category and all of its descendants to prevent cycles.

7. **Budget Materialization & Matching Invariants:**
   - Budget calculations and budget blotters match **regular leaf transactions only** (`type == REGULAR && !isSplitParent`) so split parents are never double-counted alongside their split children.
   - `Budget.expanded = true` enables **Ease conditions** (match selected categories **OR** selected tags instead of requiring both AND). `Budget.includeSubcategories` expands selected categories via subtree IDs; `Budget.includeCredit` controls whether income offsets expenses.
   - Recurring budgets preserve Financisto's `budget.recur` wire format ([`BudgetRecurrence`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetRecurrence.kt)) and materialize period rows linked via `parentBudgetId` (`recurNum = 0..n-1`). Because `BudgetCategory` and `BudgetTag` are normalized per `budgetId`, every materialized period row must receive its own join rows (`BudgetRepository.saveBudget`). Editing any child entry resolves to `parentBudgetId ?: id`.

8. **Account Display Ordering:**
   - All screens, selectors, filters, and repositories sort accounts with `EntityFilterUtils.ACCOUNT_COMPARATOR`: `isActive` descending, `sortOrder` **descending** (higher `sortOrder` first), then case-insensitive `title` ascending.

9. **Deterministic Balance Rebuild:**
   - [`AccountBalanceRebuilder`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/AccountBalanceRebuilder.kt) / [`AccountBalanceRebuildHelper`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/AccountBalanceRebuildHelper.kt) recomputes all accounts' `totalAmount`, `lastTransactionDatetime`, and `RunningBalance` rows from scratch after backup restore, CSV import, mass delete, and currency decimal rescaling.

---

## 5. Backup, Restore & Legacy Financisto Compatibility

Backup and restore live in `data/backup/` ([`BackupStreamCodec`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupStreamCodec.kt), [`BackupFormat`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupFormat.kt), [`BackupSerializer`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupSerializer.kt), [`BackupParser`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupParser.kt), [`BackupRepository`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BackupRepository.kt)) and use Android Storage Access Framework (SAF).

### Wire Format & Auto-Detection
- **Transport:** UTF-8 plain text or GZIP-compressed UTF-8 text; [`BackupStreamCodec`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupStreamCodec.kt) auto-detects GZIP via the first two bytes (`GZIPInputStream.GZIP_MAGIC = 0x8b1f`).
- **Format Detection:** `BackupHeader.detectFormat()` distinguishes native `BackupFormat.FINTOZZI` (`PACKAGE:dev.jmakovicka.fintozzi`) from legacy `BackupFormat.FINANCISTO` (`PACKAGE:ru.orangesoftware.financisto`). `BackupSerializer` always writes native `FINTOZZI` format (with `ESCAPED_NEWLINES:1` and `DATABASE_VERSION:<MainDatabase.SCHEMA_VERSION>`).
- `RunningBalance` is **never** exported; it is always recomputed on restore.
- A sample native backup used in tests lives at [`doc/demo.backup`](./demo.backup) (verified by `DemoBackupTest`).

### Legacy Financisto (`.backup`) Import Rules in `BackupParser`
Because Fintozzi uses enforced foreign keys, per-currency decimal scaling, adjacency-list categories, `Tag`s, and `NotificationTemplate`s, [`BackupParser`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupParser.kt) normalizes legacy Financisto backups as follows:

1. **Dropped tables & sentinel rows:**
   - Ignores `locations`/`location`, `ccard_closing_date`, and `split`.
   - Ignores entity rows with `_id <= 0` and system `transaction_attribute` rows (`attribute_id <= 0`), **except** `attribute_id == -1` with a truthy `value`, which maps to `Transaction.deleteAfterExpired = true` on top-level `SCHEDULED` transactions.
2. **Categories (`left`/`right` nested set → `parentId` adjacency list):**
   - Sorts legacy categories by `left ASC` and reconstructs `parentId` using an active ancestor interval stack `(id, right)`, assigning sequential sibling `sortOrder`.
3. **Projects → Tags:**
   - Converts legacy `project` rows into `Tag` entities (deduplicating against any existing tags), maps `transactions.project_id` to `TransactionTag`, and maps `budget.project_id` to `BudgetTag`.
4. **SMS Templates → Notification Templates:**
   - Maps legacy `sms_template` rows to `NotificationTemplate`.
5. **Accounts & Currencies:**
   - Normalizes legacy account types (`VISA`, `VISA_ELECTRON`, `MASTERCARD`, `MAESTRO`, `AMEX` → `DEBIT_CARD`; `PAYPAL` → `ELECTRONIC`), folds legacy `card_issuer` into `issuer` if `issuer` is blank, and discards dropped columns (`closing_day`, `payment_day`, `last_category_id`, `last_account_id`, `remote_key`).
   - Strips single-quoted separators (`'.'`, `','`) on legacy `currency` records.
   - Rescales legacy monetary amounts from Financisto's fixed `max(2, rawDecimals)` storage scale to each currency's `storageDecimals` via `CurrencyAmountRescaler`.
6. **Transactions & Attributes:**
   - Maps `attributes.name` → `Attribute.title`.
   - Maps `is_template` (`0`/`1`/`2`) → `TransactionType` (`REGULAR`/`TEMPLATE`/`SCHEDULED`); converts sentinel `0` FKs to `null`; discards dropped legacy columns (`location_id`, `provider`, `accuracy`, `latitude`, `longitude`, `attached_picture`, `blob_key`, `is_ccard_payment`, `remote_key`).
   - Derives `isSplitParent` from actual split children rather than trusting `category_id == -1` alone, and propagates parent `type` (`TEMPLATE`/`SCHEDULED`) onto split children.
7. **Budgets:**
   - Maps `currency_id <= 0` → `null` and splits comma-separated `category_id` and `project_id` strings into `BudgetCategory` and `BudgetTag` rows (skipping dangling IDs).

### Topological Restore & Rebuild (`BackupRepository` + `BackupDao`)
Inside a single `immediateTransaction`, existing tables are cleared in reverse dependency order and restored in strict FK order:
1. `Currency`
2. `Tag`
3. `Category` (parents before children)
4. `Payee`
5. `Account`
6. `Attribute`
7. `CategoryAttribute`
8. `Transaction` (parents `parentId == null` first, then split children `parentId != null`)
9. `TransactionTag`, `TransactionAttribute`
10. `CurrencyExchangeRate`
11. `Budget` (parents `parentBudgetId == null` before children)
12. `BudgetCategory`, `BudgetTag`
13. `NotificationTemplate`

After insertion, `AccountBalanceRebuilder` recalculates `Account.totalAmount`, `Account.lastTransactionDatetime`, and `RunningBalance`, and `ScheduledTransactionScheduler` resyncs scheduled work (using `RESTORE_MISSED` mode).

---

## 6. Subsystems & Background Processing

- **Blotter, Filtering & Mass Operations:**
  - `BlotterDao` + `BlotterRepository` power Paging 3 lists for Global Blotter, Account Blotter (directional transfer projection), Filtered Blotter (report drill-downs), and Mass Operations (Clear, Reconcile, Delete with balance rebuild).
  - `BlotterFilterCriteria` / `SerializedBlotterFilter` support period presets/custom ranges, multi-select accounts/currencies/categories/payees/tags/statuses, note substring search, numeric amount search, and chronological sort order (`DESC` / `ASC`).
- **Scheduled Transactions & Planner:**
  - `ScheduledRecurrence` parses/serializes Financisto-compatible recurrence rules (including `GEEKY` RRULEs) and exposes `canExpire`.
  - `ScheduledExecutionCalculator` + `ScheduledTransactionRepository` atomically materialize due occurrences, update `lastRecurrence`, and auto-delete expired schedules (splits before parents) when `deleteAfterExpired` is enabled.
  - `ScheduledTransactionScheduler` schedules `ScheduledTransactionWorker` via WorkManager; `FintozziApplication.onCreate` enqueues a startup sync. `ScheduledTransactionNotifier` posts execution/missed-restore notifications with deep links.
  - `PlannerCalculator` / `PlannerRepository` project future regular transactions and expanded scheduled recurrences over a configurable `PlannerPeriod`.
- **Auto-Backup:**
  - `AutoBackupScheduler` + `AutoBackupWorker` run periodic WorkManager backups to a SAF `OpenDocumentTree` URI, using `BackupContentComparator` to avoid redundant writes when data hasn't changed, and recording status in `AppPreferencesStore` (surfaced as startup failure/staleness notices in `MainActivity`).
- **Exchange Rates & Multi-Currency Totals:**
  - `ExchangeRateRemoteClient` + `ExchangeRateDownloadService` fetch latest and historical rates via Retrofit (`FrankfurterApi`, `FloatRatesApi`, `FreeCurrencyApi`).
  - `TotalsCalculatorUtils`, `HistoricalRateTable`, and `CurrencyTotalsBreakdown` provide shared home-currency conversion and per-currency breakdown logic across Accounts, Blotter, Budgets, and Reports.
- **Reports:**
  - `ReportCalculator` + `ReportRepository` compute categorical bar breakdowns (By Period, Category with subcategory drill-down, Payee, Tag) with drill-down into `FilteredBlotterNavKey`.
  - `TotalsTimeSeriesCalculator` + `TotalsReportScreen` plot Net Worth and Single-Account balance history using Vico Compose charts.
- **CSV Import & Export:**
  - `CsvTransactionExporter` / `CsvExportRepository` export filtered transactions (with optional split expansion) via SAF.
  - `CsvTransactionImportParser` + `CsvTransferMatcher` + `CsvImportRepository` parse configurable CSV files, auto-create missing entities, match cross-account transfers, and rebuild account balances.
- **Notification Transaction Capture:**
  - `FintozziNotificationListenerService` listens to incoming notifications, caches recent notifications (`NotificationCache`), matches them against active `NotificationTemplate`s (`NotificationTemplateMatcher` + specializations such as Google Wallet), resolves payee aliases and last-used categories (`NotificationTransactionProcessor`), and creates/notifies transactions (`NotificationTransactionNotifier`).
- **On-Device Receipt Scanning:**
  - Combines ML Kit Document Scanner + Text Recognition (`OcrLineLayoutFormatter`) with optional on-device Gemini Nano structured extraction (`ReceiptPromptBuilder`, `ReceiptScannerService`, `ReceiptAutofillMapper`) to pre-fill the transaction editor.
- **Preferences:**
  - `AppPreferencesStore` (backed by `SharedPreferences`) manages exchange-rate provider configuration, first day of week, fiscal year start, auto-backup settings, and default blotter/report/planner filter stores (`ReportFilterStore`, `PlannerFilterStore`).
