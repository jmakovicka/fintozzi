# Financisto → Fintozzi Porting Reference Guide

This document is the primary architectural and functional reference for porting [Financisto](../../financisto) to **Fintozzi** (a modern Kotlin, Jetpack Compose, Material 3, Room 3, Hilt, and Navigation 3 rewrite).

> **Assumption:** A checkout of the original Financisto repository is always available alongside this repository at `../financisto` (relative to project root; `../../financisto` from this `doc/` folder). This guide **does not duplicate** string tables, enums, icons, SQL views, or utility formulas that can be lifted directly from there—follow the source links when implementing individual features.

---

## Table of Contents

1. [Porting Scope & Current Fintozzi Status](#1-porting-scope--current-fintozzi-status)
2. [Original Application Architecture & Control Flow](#2-original-application-architecture--control-flow)
3. [Core Preserved Features](#3-core-preserved-features)
   - [3.1 Accounts Screen & Account Workflows](#31-accounts-screen--account-workflows)
   - [3.2 Blotter, Filtering, Search & Templates](#32-blotter-filtering-search--templates)
   - [3.3 Transaction, Transfer & Split Editors](#33-transaction-transfer--split-editors)
   - [3.4 Mass Operations](#34-mass-operations)
   - [3.5 Entity Editors & Management](#35-entity-editors--management)
   - [3.6 Backup, Restore & Import/Export](#36-backup-restore--importexport)
   - [3.7 Preferences Screen (Inventory & Simplification Plan)](#37-preferences-screen-inventory--simplification-plan)
4. [Features to Reimplement Differently](#4-features-to-reimplement-differently)
   - [4.1 Budgets](#41-budgets)
   - [4.2 Reports](#42-reports)
   - [4.3 Scheduled Transactions & Planner](#43-scheduled-transactions--planner)
5. [Dropped Features & Legacy Patterns](#5-dropped-features--legacy-patterns)
6. [Essential Bookkeeping Invariants & Porting Gotchas](#6-essential-bookkeeping-invariants--porting-gotchas)

---

## 1. Porting Scope & Current Fintozzi Status

### 1.1 Feature Disposition Matrix

| Disposition | Feature Area | Porting Intent |
|---|---|---|
| **Preserve** | Accounts screen & account editor | Keep capabilities (types, credit card limits, close/reopen, balance update, delete with orphan-transfer preservation, totals breakdown) with modern Material 3 UI. *(Implemented)* |
| **Preserve** | Blotter & transactions / transfers / splits | Keep core workflows, filtering, templates, multi-currency, splits, statuses, running balance. Drop legacy photo attachments (potential future Android AICore receipt scanning). *(Implemented)* |
| **Preserve** | Budgets & budget editor | Replicate budget tracking (account/currency scope, multi-category/project filters, recurring series, budget blotter, totals breakdown, and editor) with full Financisto `.backup` compatibility. *(Implemented)* |
| **Preserve** | Preferences screen | Preserve useful behavioral settings; heavily simplify and drop obsolete legacy options (see [§3.7](#37-preferences-screen-inventory--simplification-plan)). |
| **Preserve** | Entity editors | Currencies, Exchange Rates, Categories (tree) & Attributes, Payees, Projects. *(Locations dropped)* |
| **Preserve** | Import / Export & Backup | Must import original Financisto `.backup` files cleanly; modern SAF file picker; CSV import/export (QIF dropped). *(`.backup` implemented; CSV pending)* |
| **Preserve** | Mass operations | Filtered multi-select Clear / Reconcile / Delete. |
| **Redesign** | Reports | Likely completely rewritten with modern Compose charts & Room aggregate queries. |
| **Redesign** | Scheduled transactions & Planner | Can be redesigned using `WorkManager` and modern recurrence/planning UI. |
| **Drop** | Homebrew ORM (`orb`), `DatabaseHelper`, `WhereFilter` | Replaced by **Room 3** + typed DAOs. |
| **Drop** | Locations (`locations`, `LocationsListActivity`, `LocationActivity`) | Completely dropped (mostly unused GPS fields; overlaps with Payee). Legacy `locations` table and `location_id` / `last_location_id` references are discarded on `.backup` import. |
| **Drop** | SMS processing (`SmsReceiver`, `SmsTemplate*`) | Completely dropped. |
| **Drop** | Home screen widgets (`AccountWidget*`) | Completely dropped. |
| **Drop** | QIF import / export (`export/qif/*`) | Completely dropped (CSV + `.backup` preserved). |
| **Drop** | Credit card statements & Monthly view (`MonthlyViewActivity`, `ccard_closing_date`) | Completely dropped. |
| **Drop** | App lock (`PinProtection`, `PinActivity`, biometric lock) | Completely dropped. |

### 1.2 Already Implemented in Fintozzi

- **Room 3 Database & Bookkeeping** ([`MainDatabase.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/MainDatabase.kt)):
  - Entities: `Account`, `Attribute`, `Budget`, `BudgetCategory`, `BudgetProject`, `Category`, `CategoryAttribute`, `Currency`, `CurrencyExchangeRate`, `Payee`, `Project`, `RunningBalance`, `Transaction`, `TransactionAttribute` with type-safe value-class IDs ([`EntityId.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/EntityId.kt)).
  - Core bookkeeping DAOs, pure-Kotlin calculators, and repositories with unit + instrumented tests: [`TransactionDao.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/TransactionDao.kt), [`TransactionSummaryDao.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/TransactionSummaryDao.kt), [`BlotterDao.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/BlotterDao.kt), [`AccountDao.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/AccountDao.kt), [`BudgetDao.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/BudgetDao.kt), [`TransactionRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/TransactionRepository.kt), [`BlotterRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BlotterRepository.kt), [`AccountRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/AccountRepository.kt), [`BudgetRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BudgetRepository.kt), [`AccountTotalCalculator.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/account/AccountTotalCalculator.kt), [`BudgetCalculator.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetCalculator.kt), [`BudgetRecurrence.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetRecurrence.kt), [`TransactionEditorMath.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/transaction/TransactionEditorMath.kt), and [`CurrencyTotalsBreakdown.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/totals/CurrencyTotalsBreakdown.kt).
  - Monetary scale & formatting: [`Currency.MAX_DECIMALS`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Currency.kt) / `MINOR_UNIT_MULTIPLIER` and [`MoneyFormatter.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/format/MoneyFormatter.kt).
- **Backup & Restore (`.backup`)**:
  - Full legacy & native `.backup` stream codec, parser, serializer, and post-restore balance rebuilder ([`BackupStreamCodec.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupStreamCodec.kt), [`BackupParser.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupParser.kt), [`BackupSerializer.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupSerializer.kt), [`AccountBalanceRebuilder.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/AccountBalanceRebuilder.kt), [`BackupRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BackupRepository.kt)), wired to SAF file pickers in [`MenuScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/menu/impl/MenuScreen.kt).
- **App Shell, Shared Components & Implemented Screens**:
  - Hilt DI ([`AppModule.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/di/AppModule.kt), [`DatabaseModule.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/di/DatabaseModule.kt)), Navigation 3 adaptive shell ([`MainActivity.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/MainActivity.kt), [`TopNavKey.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/navigation/TopNavKey.kt), [`NavigationState.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/navigation/NavigationState.kt), [`Navigator.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/navigation/Navigator.kt)), and shared UI components ([`TotalsBreakdownScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/common/TotalsBreakdownScreen.kt), [`CalculatorSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/common/CalculatorSheet.kt), [`PickerSearchField.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/common/PickerSearchField.kt), [`FuzzySearchMatcher.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/common/FuzzySearchMatcher.kt)).
  - **Accounts**: [`AccountScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/account/impl/AccountScreen.kt) (compact rows, credit card limit bar, home-currency total pill → [`AccountTotalsViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/account/impl/AccountTotalsViewModel.kt)), [`AccountActionsSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/account/impl/AccountActionsSheet.kt) (header with currency name & note; all actions wired: New transaction, New transfer, Update balance, Edit, Close/Reopen, Delete with orphan-transfer preservation), and [`AccountEditScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/account/impl/AccountEditScreen.kt).
  - **Blotter & Transaction Editor**: [`BlotterScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/BlotterScreen.kt) (Paging 3 global blotter + dedicated Account Blotter + totals pill → [`BlotterTotalsViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/BlotterTotalsViewModel.kt)), [`BlotterFilterSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/BlotterFilterSheet.kt), [`BlotterActionsSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/BlotterActionsSheet.kt) (transaction info header + all actions wired: Edit, Duplicate, Save as template, Clear, Reconcile, Delete), [`SelectTemplateSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/SelectTemplateSheet.kt) (New from template, without multiplier stepper), and unified [`TransactionEditScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/TransactionEditScreen.kt) / [`TransactionEditViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/TransactionEditViewModel.kt) / [`TransactionEditPickers.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/TransactionEditPickers.kt) (Transactions, Transfers, Splits, Multi-currency with exchange rates, Update Balance, Templates, Category Attributes, calculator sheet; hides Payee/Project fields when empty).
  - **Budgets**: [`BudgetsScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetsScreen.kt) (period filter + sort sheet [`BudgetFilterSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetFilterSheet.kt), totals pill → [`BudgetTotalsViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetTotalsViewModel.kt), [`BudgetActionsSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetActionsSheet.kt) with single/all recurring delete), [`BudgetBlotterScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetBlotterScreen.kt) (matching transactions + summary header), and [`BudgetEditScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetEditScreen.kt) / [`BudgetEditViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetEditViewModel.kt) / [`BudgetEditPickers.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetEditPickers.kt) (currency/account scope, multi-select categories/projects, calculator-backed amount, period & recurrence sheet, options switches).
  - **Menu & Pending Areas**: [`MenuScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/menu/impl/MenuScreen.kt) (Backup/Restore wired; Entity editors, Preferences, Mass operations, Scheduled/Planner, CSV import/export, Integrity Fix, and About remain pending). Reports tab is currently a placeholder.

### 1.3 Intentional Schema Divergences (Financisto vs. Fintozzi)

Keep these structural improvements in mind whenever porting screens or writing backup importers:

| Concept | Original Financisto | Fintozzi (Room 3) |
|---|---|---|
| Sentinel "None" / "Split" rows | Stored in DB with `_id = 0` (`NO_CATEGORY`, `NO_PROJECT`, `CURRENT_LOCATION`) and `_id = -1` (`SPLIT_CATEGORY`, `DELETE_AFTER_EXPIRED` attr). | **No sentinel rows.** Nullable FKs (`categoryId: CategoryId?`, `projectId: ProjectId?`, etc.) and `Transaction.isSplitParent: Boolean`. |
| Category hierarchy | Nested set (`left`, `right`) maintained manually in `CategoryTree` + `DatabaseAdapter`. | Adjacency list (`Category.parentId: CategoryId?`) + `sortOrder`. |
| Budget categories & projects | Comma-separated ID strings (`budget.category_id`, `budget.project_id`). | Normalized join tables (`BudgetCategory`, `BudgetProject`) with `ON DELETE CASCADE`, copied onto every materialized recurring period row. |
| Transaction kind | `is_template` integer (`0` = regular, `1` = template, `2` = scheduled). | `Transaction.type: TransactionType` (`REGULAR`, `TEMPLATE`, `SCHEDULED`). |
| Account `cardIssuer` | Hardcoded `CardIssuer` / `ElectronicPaymentType` enum string in `account.card_issuer`. | **Dropped.** `Account.issuer` is used for bank, card issuer, and electronic provider names; [`AccountType`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/AccountType.kt) capability flags drive conditional fields. |
| Legacy Flowzr, `Location` & `Transaction` columns | `locations` table, `location_id` / `last_location_id`, dead inline GPS columns (`provider`, `accuracy`, `latitude`, `longitude`), `attached_picture`, `is_ccard_payment`, `blob_key` on `transactions`, and `remote_key` across all entities. | **Dropped from Room entities.** Safely discarded by [`BackupParser`](../app/src/main/java/dev/jmakovicka/fintozzi/data/backup/BackupParser.kt) when importing legacy `.backup` files. |
| Foreign keys | Unenforced SQLite integer columns (`0` means unset). | Real Room `@ForeignKey` constraints (`CASCADE` / `SET_NULL` / `RESTRICT`). |
| Timestamps | Raw epoch-ms `Long` columns (`creation_date`, `last_transaction_date`, `datetime`, `updated_on`). | `kotlin.time.Instant` / `LocalDate` via `@ColumnTypeConverters`. |

---

## 2. Original Application Architecture & Control Flow

### 2.1 High-Level Design

Financisto is a classic single-module Android app built on legacy Android APIs (many dating to Android 2.x–4.x):

- **Shell:** [`MainActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/MainActivity.java) extends deprecated `TabActivity`, hosting 5 child Activities as tabs: `accounts`, `blotter`, `budgets`, `reports`, `menu`. The default startup tab is configurable via `MyPreferences.getStartupScreen`.
- **Base Activity Pattern:**
  - List screens inherit from [`AbstractListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AbstractListActivity.java) (`ListActivity` + `Cursor` + `ResourceCursorAdapter` + manual `recreateCursor()` on `onActivityResult` and tab switches).
  - Form/editor screens inherit from [`AbstractActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AbstractActivity.java) (`FragmentActivity`) and dynamically build rows programmatically via [`ActivityLayout.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ActivityLayout.java) + [`NodeInflater.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/view/NodeInflater.java).
- **UI Refresh & Events:** Tab switches call `RefreshSupportedActivity.recreateCursor()` and `integrityCheck()`. Cross-screen events use a single `MutableLiveData<Object>` in [`MainBus.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/bus/MainBus.java) (`RefreshCurrentTab`, `SwitchToMenuTabEvent`). **In Fintozzi**, reactive Room `Flow` queries + ViewModel `StateFlow` eliminate manual cursor requerying and `MainBus`.
- **Startup Initialization** ([`MainActivity.initialLoad()`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/MainActivity.java)):
  1. Updates localized titles of sentinel rows (not needed in Fintozzi).
  2. Sets a default home currency if needed.
  3. Initializes in-memory `CurrencyCache`.
  4. Runs one-time migrations if preference flags are set (rebuild running balances, update accounts' last transaction dates).
  5. Checks app version to show "What's New" dialog.
- **PIN & Biometric Protection *(dropped in Fintozzi)*:** [`PinProtection.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/PinProtection.java) + [`PinActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PinActivity.java) are wired into every Financisto Activity's `onPause()`/`onResume()`. Do **not** port these hooks.
- **Background Jobs & Receivers** (see [`AndroidManifest.xml`](../../financisto/app/src/main/AndroidManifest.xml)):
  - [`FinancistoService.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/service/FinancistoService.java) (`JobIntentService`) handles scheduled transactions (`SCHEDULE_ONE`, `SCHEDULE_ALL`) and daily auto-backup (`ACTION_SCHEDULE_AUTO_BACKUP`, `ACTION_AUTO_BACKUP`).
  - [`ScheduledAlarmReceiver.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ScheduledAlarmReceiver.java) and [`PackageReplaceReceiver.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PackageReplaceReceiver.java) reschedule alarms on boot and app update.
  - **Home Screen Widgets *(dropped in Fintozzi)*:** [`AccountWidget.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AccountWidget.java) (2x1, 3x1, 4x1) is updated after every mutation via `AccountWidget.updateWidgets(context)` in original Financisto; omit all widget code and update calls in Fintozzi.

### 2.2 Global Navigation & Control Flow Map

```mermaid
flowchart TD
    Main["MainActivity (5 Tabs)"]
    Main --> AccTab["Accounts Tab\n(AccountListActivity)"]
    Main --> BlotTab["Blotter Tab\n(BlotterActivity)"]
    Main --> BudTab["Budgets Tab\n(BudgetListActivity)"]
    Main --> RepTab["Reports Tab\n(ReportsListActivity)"]
    Main --> MenuTab["Menu Tab\n(MenuListActivity)"]

    %% Accounts flows
    AccTab -->|"+ Add / Edit"| AccEdit["AccountActivity"]
    AccTab -->|"Tap / Blotter action"| AccBlotter["BlotterActivity\n(Account Mode)"]
    AccTab -->|"Info"| AccInfo["AccountInfoDialog"]
    AccTab -->|"Totals bar"| AccTotals["AccountListTotalsDetailsActivity"]
    AccTab -->|"New Tx / Update Balance"| TxEdit["TransactionActivity"]
    AccTab -->|"New Transfer"| TrEdit["TransferActivity"]
    AccTab -->|"Purge Old Tx"| Purge["PurgeAccountActivity"]

    %% Blotter flows
    BlotTab -->|"+ Add / Edit Tx"| TxEdit
    BlotTab -->|"Transfer"| TrEdit
    BlotTab -->|"Template"| SelTpl["SelectTemplateActivity"]
    SelTpl -->|"Edit Templates"| TplList["TemplatesListActivity"]
    BlotTab -->|"Filter"| BFilter["BlotterFilterActivity"]
    BFilter --> DFilter["DateFilterActivity"]
    BFilter --> NFilter["NoteFilterActivity"]
    BlotTab -->|"Tap / Info"| TxInfo["TransactionInfoDialog"]
    BlotTab -->|"Totals bar"| BTotals["BlotterTotalsDetailsActivity"]
    AccBlotter -->|"Menu: Monthly / CCard Bill (dropped)"| Monthly["MonthlyViewActivity (dropped)"]

    %% Transaction sub-flows
    TxEdit -->|"Split Tx"| SplitTx["SplitTransactionActivity"]
    TxEdit -->|"Split Transfer"| SplitTr["SplitTransferActivity"]
    TxEdit & TrEdit -->|"Category"| CatSel["CategorySelectorActivity"]
    TxEdit & TrEdit -->|"Scheduled: Recurrence"| RecurEdit["RecurrenceActivity"]
    TxEdit & TrEdit -->|"Scheduled: Notification"| NotifEdit["NotificationOptionsActivity"]

    %% Menu hub flows
    MenuTab --> Prefs["PreferencesActivity"]
    MenuTab --> Entities["Entities Picker Dialog"]
    Entities --> CurrList["CurrencyListActivity → CurrencyActivity"]
    Entities --> RateList["ExchangeRatesListActivity → ExchangeRateActivity"]
    Entities --> CatList["CategoryListActivity2 → CategoryActivity"]
    CatList --> AttrList["AttributeListActivity → AttributeActivity"]
    Entities --> SimpleEnt["Payee / Project / Location\nList & Edit Activities"]
    MenuTab --> Backup["Backup / Restore (.backup)"]
    MenuTab --> ImpExp["CSV Import & Export (QIF dropped)"]
    MenuTab --> MassOp["MassOpActivity"]
    MenuTab --> SchedList["ScheduledListActivity"]
    MenuTab --> Planner["PlannerActivity"]
    MenuTab --> Integrity["IntegrityFix"]
    MenuTab --> About["AboutActivity"]

    %% Budgets & Reports
    BudTab --> BudEdit["BudgetActivity → RecurActivity"]
    BudTab --> BudBlot["BudgetBlotterActivity"]
    BudTab --> BudTotals["BudgetListTotalsDetailsActivity"]
    RepTab --> RepBar["ReportActivity → SplitsBlotterActivity"]
    RepTab --> Rep2D["Report2DChartActivity"]
```

---

## 3. Core Preserved Features

### 3.1 Accounts Screen & Account Workflows

**Original Sources:**
- List & actions: [`AccountListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AccountListActivity.java), [`AccountListAdapter2.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/adapter/AccountListAdapter2.java), [`res/layout/account_list.xml`](../../financisto/app/src/main/res/layout/account_list.xml), [`res/layout/account_list_item.xml`](../../financisto/app/src/main/res/layout/account_list_item.xml)
- Editor & info: [`AccountActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AccountActivity.java), [`AccountInfoDialog.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/dialog/AccountInfoDialog.java)
- Totals & maintenance: [`AccountListTotalsDetailsActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AccountListTotalsDetailsActivity.java), [`AbstractTotalsDetailsActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AbstractTotalsDetailsActivity.java), [`PurgeAccountActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PurgeAccountActivity.java)
- Models: [`AccountType.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/AccountType.java), [`CardIssuer.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/CardIssuer.java), [`ElectronicPaymentType.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/ElectronicPaymentType.java)

#### Screen Contents (`AccountListActivity`)
1. **Integrity Warning Banner (conditional):** Shown if auto-backup hasn't succeeded in >7 days ([`IntegrityCheckAutobackup.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/IntegrityCheckAutobackup.java)); tapping dismisses.
2. **Account List Rows (`AccountListAdapter2`):**
   - **Icon:** Resolved dynamically from `AccountType`: if `type.isCard` uses `CardIssuer.iconId`; if `type.isElectronic` uses `ElectronicPaymentType.iconId`; otherwise `type.iconId`. Note that `account.cardIssuer` stores *either* a `CardIssuer` or `ElectronicPaymentType` enum name.
   - **Closed Indicator:** If `!account.isActive`, icon alpha dims (`0x77`) and a lock overlay (`active_icon`) is shown. Closed accounts can be hidden globally via preference (`hide_closed_accounts`).
   - **Top Subtitle:** `issuer` + `" #" + number` (falls back to localized `AccountType` title if both are empty).
   - **Center Title:** `account.title`.
   - **Bottom Date:** `lastTransactionDate` (if `show_account_last_transaction_date` pref is enabled and >0), else `creationDate`.
   - **Amount / Credit Card Limit:**
     - Normal accounts: displays `totalAmount` colored by sign (positive/negative/zero).
     - Credit cards with `limitAmount != 0`: `limitAmount` is stored negative (`-abs`). Displays **remaining available credit** (`abs(limitAmount) + totalAmount`) as the main figure, actual `totalAmount` as secondary text, and a horizontal progress bar (`10000 * available / abs(limitAmount)`).
   - **Sorting:** Configurable via `sort_accounts` preference (`NAME`, `SORT_ORDER_ASC`, `SORT_ORDER_DESC`, `LAST_TRANSACTION_ASC`, `LAST_TRANSACTION_DESC`).
3. **Bottom Bar:**
   - **Add (`+`)** button → opens `AccountActivity` to create a new account.
   - **Total in Home Currency** (`TextView`): computed asynchronously across all active accounts where `isIncludeIntoTotals = true`. Tapping opens `AccountListTotalsDetailsActivity`, which breaks down sums per currency and shows the converted home-currency total (or missing-exchange-rate errors).
   - **Optional Menu button** (`show_menu_button_on_accounts_screen`): popup with quick *Backup* and *Go to Menu*.

#### Interactions & Control Flow
- **Tap vs Long-Press:** If `quick_menu_account_enabled` is true, tap opens the 9-item Quick Action Grid; otherwise tap opens Account Blotter directly and long-press opens the Quick Action Grid. *(Modern Compose recommendation: tap opens Account Blotter; long-press or trailing overflow menu opens a ModalBottomSheet with actions.)*
- **Account Quick Actions (Fintozzi `AccountActionsBottomSheet`):**
  - **Header** replaces Financisto's `AccountInfoDialog`: shows account icon, title, subtitle, balance, full currency name (right-aligned under balance), and optional note.
  - **Included actions:** *New transaction*, *New transfer*, *Update balance* (for active accounts), *Edit account*, *Close / Reopen account*, and *Delete account*.
  - **Omitted in Fintozzi:** *Account info* (moved into sheet header), *Blotter* (redundant with tapping the account row), and *Delete old transactions / Purge* (dropped as unneeded).

#### Account Editor (`AccountActivity` → `AccountEditScreen`)
- **Fields** driven by [`AccountType`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/AccountType.kt) capability flags (`hasIssuer`, `hasNumber`, `hasCreditLimit`):
  - `CASH`, `ASSET`, `LIABILITY`, `OTHER`: title, currency, note, sort order, include in totals.
  - `BANK`, `ELECTRONIC`: adds `issuer` (`Account.cardIssuer` is dropped in Fintozzi; `issuer` covers banks, card issuers, and electronic providers).
  - `DEBIT_CARD`: adds `issuer`, `number` (last 4 digits).
  - `CREDIT_CARD`: adds `issuer`, `number`, `totalLimit` (stored as `-abs(amount)`). *(Legacy `closingDay`/`paymentDay` fields drove credit card statement generation, which is dropped in Fintozzi; columns remain in Room for `.backup` tolerance only.)*
  - `title` (required).
  - `currency` selector.
  - `openingAmount` (**create mode only**): if non-zero on save, inserts an initial transaction (`categoryId = null`, `fromAmount = amount`, note `"Opening amount (<title>)"`).
  - `note`, `sortOrder` (0–999), `isIncludeIntoTotals` (default `true`).
- **Validation:** Currency selected, title non-empty.

---

### 3.2 Blotter, Filtering, Search & Templates

**Original Sources:**
- Screen & adapters: [`BlotterActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BlotterActivity.java), [`BlotterListAdapter.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/adapter/BlotterListAdapter.java), [`TransactionsListAdapter.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/adapter/TransactionsListAdapter.java), [`BlotterOperations.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BlotterOperations.java)
- Filtering & totals: [`BlotterFilterActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BlotterFilterActivity.java), [`FilterAbstractActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/FilterAbstractActivity.java), [`DateFilterActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/DateFilterActivity.java), [`NoteFilterActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/NoteFilterActivity.java), [`PeriodType.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/datetime/PeriodType.java), [`BlotterTotalsDetailsActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BlotterTotalsDetailsActivity.java)
- Details & templates: [`TransactionInfoDialog.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/dialog/TransactionInfoDialog.java), [`TransactionTitleUtils.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/TransactionTitleUtils.java), [`TemplatesListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/TemplatesListActivity.java), [`SelectTemplateActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/SelectTemplateActivity.java)

#### Two Distinct Modes of Blotter
1. **Global Blotter (Blotter Tab):**
   - Persists its active filter in preferences (`SAVE_FILTER = true`).
   - Uses `BlotterListAdapter`:
     - **Unfiltered:** shows top-level transactions (parents only, hiding split children; Fintozzi equivalent: `BlotterDao.getAllTransactionsExcludeSplits()`).
     - **Filtered:** queries flat splits (`v_blotter_flatsplits`) so filtering by a category/project/payee finds matching split children.
   - Transfers appear once as `From Account » To Account`, with transfer icon and both amounts/balances if multi-currency.
   - Bottom action bar: Add Transaction, Add Transfer, Create from Template (or collapsed into a single `+` Quick Action button when `collapse_blotter_buttons` is true), Filter button (highlighted when filter is active), Search toggle, Total bar.
2. **Account Blotter (opened from an Account):**
   - Locked to `FROM_ACCOUNT_ID = accountId` (`IS_ACCOUNT_FILTER = true`). In Fintozzi, the filter button is hidden, its `BlotterViewModel` is isolated from the Global Blotter filter, and the bottom navigation bar remains visible with **no** tab highlighted (`AccountBlotterNavKey : NavigationSuiteNavKey`).
   - Uses `TransactionsListAdapter`:
     - Shows transactions where `from_account_id = accountId` AND incoming transfers (`to_account_id = accountId`, projected with negated sign / swapped perspective as in `v_blotter_for_account_with_splits` — already modeled in Fintozzi's [`BlotterDao.V_BLOTTER`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/BlotterDao.kt)).
     - Transfers render directionally: `OtherAccount »` for incoming (`fromAmount > 0`), `« OtherAccount` for outgoing (`fromAmount < 0`).
     - Hides Add Transaction / Transfer buttons if the account is closed (`!isActive`).
     - Legacy overflow menu (**Monthly View** / **Credit Card Statement** via `MonthlyViewActivity`) is **dropped in Fintozzi**.

#### Transaction Row Anatomy
- **Left Status Strip:** Vertical color bar corresponding to [`TransactionStatus`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/TransactionStatus.java): `RS` (Restored), `PN` (Pending), `UR` (Unreconciled), `CL` (Cleared), `RC` (Reconciled).
- **Top Left:** Account title (or `"Transfer"` for transfers).
- **Center Title:** Formatted by [`TransactionTitleUtils.generateTransactionTitle()`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/TransactionTitleUtils.java):
  - Regular: `Category (Payee: Location: Note)` (omitting empty parts).
  - Split parent: `[Payee...] Location: Note` (or `[...] ...`).
  - Template: `templateName` in center, transaction summary in bottom line.
- **Bottom Left:** Formatted date & time (highlighted in `future_color` if `datetime > now`).
- **Right Side:**
  - Directional icon (Income arrow green, Expense arrow red, Transfer arrows blue, Split icon).
  - Primary amount (with `+` sign if positive). If `originalCurrencyId` is set: `originalAmount (accountAmount)`.
  - Running balance below amount (when `show_running_balance` is enabled; for transfers in global blotter shows `fromBalance » toBalance`).

#### Interactions & Operations (`BlotterOperations` → `BlotterActionsBottomSheet`)
- **Tap (`BlotterActionsBottomSheet`):** Merges Financisto's `TransactionInfoDialog`, Quick Action Grid, and Context Menu into one bottom sheet:
  - **Top Header:** Transaction info (type/category, date/time, amount, status dot + label, account or from/to accounts with amounts, original currency amount, payee, project, attributes, split breakdown, and note).
  - **Actions:** `Edit`, `Duplicate`, `Save as template`, `Clear`, `Reconcile`, and `Delete`.
- **Split-Child Redirect Rule:** In `BlotterOperations` (and Fintozzi's `BlotterRepository.getTransactionDetails`), if the tapped row is a split child (`parentId != null`), **all operations (Info, Edit, Delete, Duplicate, Clear, Reconcile) target the parent transaction**. Deleting a split child shows a warning that the parent transaction will be deleted.
- **Inline Search:** Clicking the search icon reveals an inline search box that live-updates a `NOTE LIKE '%...%'` criterion in the blotter filter.
- **Totals Bar:** Displays total for current filter (in account currency for Account Blotter, or converted to Home Currency for Global Blotter). Tapping opens `BlotterTotalsDetailsActivity` for per-currency breakdown.

#### Blotter Filter (`BlotterFilterActivity`)
Supports combining AND criteria across:
- **Period:** Preset [`PeriodType`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/datetime/PeriodType.java) (`TODAY`, `YESTERDAY`, `THIS_WEEK`, `THIS_MONTH`, `LAST_WEEK`, `LAST_MONTH`, `THIS_AND_LAST_WEEK`, `THIS_AND_LAST_MONTH`, `CUSTOM` date range).
- **Account** (locked in Account Blotter mode).
- **Currency** (`from_account_currency_id`).
- **Category** (single category or subtree match).
- **Payee**, **Project** (each supports clear/minus button; legacy **Location** filter is dropped in Fintozzi).
- **Note** (substring `LIKE`).
- **Transaction Status** (`RS`/`PN`/`UR`/`CL`/`RC`).
- **Sort Order:** Newer to Older (default, `datetime DESC`) vs Older to Newer (`datetime ASC`).
- **Reset All (`bNoFilter`):** Clears all criteria (keeping the account criterion in Account Blotter mode).

#### Templates (`TemplatesListActivity`, `SelectTemplateActivity` → `SelectTemplateSheet`)
- Templates are stored in the `transactions` table with `is_template = 1` (`TransactionType.TEMPLATE` in Fintozzi), `templateName` populated, and do **not** affect account balances or running balances.
- **Fintozzi implementation** ([`SelectTemplateSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/SelectTemplateSheet.kt)):
  - Fuzzy quick search (`PickerSearchField` + `FuzzySearchMatcher`) across `templateName`, category, payee, account, and note.
  - **Amount multiplier stepper dropped:** Unlike Financisto's `x1`/`x2`/`x3` spinner, Fintozzi intentionally omits the multiplier for a cleaner UX.
  - **Tap:** creates a regular transaction at `now` directly if the template has a non-zero amount (or opens the editor prefilled if `fromAmount == 0`); trailing edit button creates/opens the transaction in the editor for adjustment before saving.
  - **Save as template:** available directly from [`BlotterActionsSheet.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/BlotterActionsSheet.kt) (`TransactionRepository.saveAsTemplate`).
  - Standalone `TemplatesListActivity` management screen (via Menu) remains to be ported.

---

### 3.3 Transaction, Transfer & Split Editors

**Original Sources:**
- Base: [`AbstractTransactionActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AbstractTransactionActivity.java)
- Regular & Transfer: [`TransactionActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/TransactionActivity.java), [`TransferActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/TransferActivity.java)
- Splits: [`AbstractSplitActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AbstractSplitActivity.java), [`SplitTransactionActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/SplitTransactionActivity.java), [`SplitTransferActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/SplitTransferActivity.java), [`SplitAdjuster.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/SplitAdjuster.java)
- Input widgets: [`RateLayoutView.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/widget/RateLayoutView.java), [`RateNode.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/widget/RateNode.java), [`AmountInput.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/widget/AmountInput.java), [`CalculatorInput.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/widget/CalculatorInput.java)
- Selectors & attributes: [`CategorySelector.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CategorySelector.java), [`CategorySelectorActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CategorySelectorActivity.java), [`MyEntitySelector.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/MyEntitySelector.java), [`AttributeView.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/view/AttributeView.java)

#### Shared Form Structure (`AbstractTransactionActivity`)
- **Top Header Bar:** Status icon button (cycles/picks `TransactionStatus`), Date button (DatePicker), Time button (TimePicker). Date & Time are disabled for Templates (`TEMPLATE`) and for recurring Scheduled transactions (recurrence controls schedule date).
- **Template Name field:** Shown only when `type == TEMPLATE`.
- **Scheduled Fields** (shown only when `type == SCHEDULED`): Recurrence picker (`RecurrenceActivity`), Notification options (`NotificationOptionsActivity`), and system attribute `Delete after expired` checkbox.
- **Category Attributes Section:** Whenever a category is selected, dynamically renders input fields for all attributes attached to that category *and its ancestor categories* (Text, Number, List dropdown, Checkbox).
- **Common Optional Fields** (visibility & ordering configurable in legacy prefs; in Fintozzi's [`TransactionEditScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/blotter/impl/TransactionEditScreen.kt), **Payee and Project fields are automatically hidden when no selectable entities exist**, and legacy **Location** is dropped):
  - **Note** (multi-line text).
  - **Project** (hidden when Split category is selected because each split carries its own project, or when no projects exist).
  - **Credit Card Payment checkbox (`isCCardPayment`):** *Dropped in Fintozzi* (only used by dropped credit card statements; column dropped from `Transaction` and ignored on legacy `.backup` import).
  - **Photo Attachment (`attachedPicture`/`blobKey`):** *Dropped in Fintozzi* (already broken/stubbed in upstream `AbstractTransactionActivity.requestImage()`; columns dropped from `Transaction`). Future hook: Android AICore receipt scanning to pre-fill payee/amount/date/splits.
- **Bottom Buttons:**
  - Create mode: **Save** (saves & closes) and **Save & New** (saves and immediately reopens a fresh form preserving the previously chosen `dateTime` for rapid batch entry).
  - Edit mode: **Save** and **Cancel**.
- **Remember-Last Cascade (new transactions):**
  - `remember_last_account` → pre-selects last used `fromAccountId` (and in `TransferActivity`, pre-selects `account.lastAccountId` as destination).
  - `remember_last_category` → selecting a Payee auto-selects `payee.lastCategoryId` (or if Payee field is hidden, selecting an Account auto-selects `account.lastCategoryId`).
  - `remember_last_location` / `remember_last_project` → selecting a Category auto-selects `category.lastLocationId` / `category.lastProjectId`.
- **Auto-Create Entities on Save:** If the user typed free text into the Payee, Location, or Project autocomplete box without picking an existing item, `checkSelectedEntities()` calls `findOrInsertEntityByTitle` on save!

#### Transaction Editor (`TransactionActivity`)
- **Fields:** Account → Payee → Category (with quick Split toggle button & `+` add category) → Original Currency (default `"As account"`) → Amount (`RateLayoutView`) → Splits section (when Split selected) → Category Attributes → Common fields.
- **Income/Expense Sign Logic:** Selecting an Income category flips the `+/-` sign button to Income (`+`); selecting an Expense category flips it to Expense (`-`). Users can still manually toggle `+/-`.
- **Multi-Currency Transaction (`originalCurrencyId != account.currencyId`):**
  - `RateLayoutView` reveals a second amount field (Account Currency) and a `RateNode` row displaying bidirectional rate (`1 EUR = 25.00000 CZK, 1 CZK = 0.04000 EUR`), an editable rate input, a calculator button, and a download-rate button.
  - Pre-fills rate from the latest DB exchange rate for the pair if available.
  - Editing `fromAmount` or `rate` recalculates `toAmount`; editing `toAmount` recalculates `rate`.
  - Saved as: `originalCurrencyId = selectedCurrency`, `originalFromAmount = amountInOriginalCurrency`, `fromAmount = convertedAmountInAccountCurrency`.
- **Update Balance Mode (`CURRENT_BALANCE_EXTRA`):**
  - Pre-fills amount input with `currentBalance`, shows a live **Difference** info row (`newAmount - currentBalance`), hides currency picker & splits, and saves `transaction.fromAmount = newAmount - currentBalance`.
- **Split Transactions:**
  - Triggered by selecting Split (`isSplitParent = true` in Fintozzi; `categoryId = -1` in Financisto).
  - Displays an **Unsplit Amount** bar (`parentAmount - sum(split.fromAmount)`) with quick actions:
    1. **Add Split Transaction** → `SplitTransactionActivity` (Category, Amount, Category Attributes, Note, Project; pre-filled with remaining unsplit amount).
    2. **Add Split Transfer** → `SplitTransferActivity` (Destination Account, `RateLayoutView`, Note, Project; disabled/warned when parent uses a foreign original currency).
    3. **Adjust Transaction Amount** → sets parent amount = sum of splits.
    4. **Adjust Evenly** → distributes `unsplitAmount` evenly across existing splits ([`SplitAdjuster.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/SplitAdjuster.java)).
    5. **Adjust Last Split** → adds `unsplitAmount` to the most recently added split.
  - **Save Validation:** Blocked if `unsplitAmount != 0`. (Note: Fintozzi's [`TransactionDao.checkSplits()`](../app/src/main/java/dev/jmakovicka/fintozzi/db/dao/TransactionDao.kt) already enforces split sum consistency at the DB layer.)

#### Transfer Editor (`TransferActivity`)
- **Fields:** From Account → To Account → `RateLayoutView` (`Amount From` is stored negative, `Amount To` is stored positive; both `+/-` switchers are disabled) → Optional Payee (`ntsl_show_payee_in_transfers`) → Optional Category (`ntsl_show_category_in_transfer`, split excluded) → Category Attributes → Common fields.
- **Validation:** Both accounts must be selected and `fromAccountId != toAccountId`.
- **Same Currency Shortcut:** When `fromAccount.currencyId == toAccount.currencyId`, `RateLayoutView` hides `Amount To` and `RateNode`, automatically setting `toAmount = -fromAmount`.

#### Amount Input Ergonomics (`AmountInput` & `CalculatorInput`)
- Supports quick sign toggle (`+`/`-`), typing `.` or `,` to jump to decimals, typing `+`/`-` on keyboard to switch sign, and an embedded arithmetic calculator dialog (`CalculatorInput`) + quick wheel picker (`QuickAmountInput`).

---

### 3.4 Mass Operations

**Original Source:** [`MassOpActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/MassOpActivity.java), [`res/layout/blotter_mass_op.xml`](../../financisto/app/src/main/res/layout/blotter_mass_op.xml)

- **UI Contents:**
  - Subclasses `BlotterActivity` with checkboxes on each row (`blotter_mass_op_list_item`).
  - Top/bottom toolbar: **Filter** (opens `BlotterFilterActivity`), **Check All**, **Uncheck All**, **Operation Picker**, and **Proceed** button.
  - Note: By default `BlotterListAdapter` initializes `allChecked = true` (all filtered items checked, storing unchecked exceptions in a map so Check All on thousands of rows is O(1)).
  - Checked split children resolve to their `parentId`.
- **Supported Operations (`MassOp` enum):**
  1. **Clear** → sets `status = CL` on selected transactions.
  2. **Reconcile** → sets `status = RC` on selected transactions.
  3. **Delete** → deletes selected transactions (and their splits/attributes) and **rebuilds running balances** (and recalculates account balances).
- **Flow:** Checks `checkedCount > 0` → confirmation dialog showing operation name and count → executes in DB → unchecks all & refreshes list.

---

### 3.5 Entity Editors & Management

Accessed via **Menu → Entities** ([`MenuListItem.MenuEntities`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/MenuListItem.java)). (Drop `SMS_TEMPLATES` from this list.)

| Entity | List Activity | Edit Activity | Key UI & Behavior |
|---|---|---|---|
| **Currencies** | [`CurrencyListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CurrencyListActivity.java) | [`CurrencyActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CurrencyActivity.java) + [`CurrencySelector`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CurrencySelector.java) | Add opens preset currency list (or "New" custom). Fields: Title, ISO Code (max 3 chars), Symbol (max 3 chars), Is Default (home currency — auto-checked if first currency; setting default clears previous default), Decimals (0–2), Decimal Separator, Group Separator, Symbol Format (`RS`, `R`, `L`, `LS`). Context menu: **Make Default**. Delete blocked if referenced by accounts/transactions. Toolbar shortcut to **Exchange Rates**. |
| **Exchange Rates** | [`ExchangeRatesListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ExchangeRatesListActivity.java) | [`ExchangeRateActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ExchangeRateActivity.java) | Pair selector (`From` / `To` spinners + **Flip** button) + **Refresh All Rates** online download button. Lists historical rates for the pair ordered by date desc. Editor sets Date (stored at midnight) + `RateNode` (rate input, calculator, download single rate). Storing `(A→B, rate)` replaces existing rate on that date (and reciprocal is handled on lookup). Legacy downloaders in [`rates/`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/rates) can be replaced using Fintozzi's Retrofit + `kotlinx.serialization` setup against the free ECB-backed [Frankfurter API](https://frankfurter.dev/) (`https://api.frankfurter.dev/v1/latest` and time-series `GET /v1/{startDate}..{endDate}?from=USD&to=CZK`, returning `rates: Map<String, Map<String, Double>>`). |
| **Categories** | [`CategoryListActivity2`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CategoryListActivity2.java) | [`CategoryActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/CategoryActivity.java) | Indented collapsible tree showing income/expense color bar & attached attribute summary. Toolbar: **Add**, **Attributes**, **Collapse All**, **Expand All**, **Sort by Title**, **Fix/Reindex**. Tapping a category opens position-reordering menu (Move Top / Up / Down / Bottom / Sort Children). Editor: Parent selector (excludes own subtree to prevent cycles), Title, Income/Expense toggle (**disabled & inherited from parent** when a parent is selected), Own Attributes list (pick existing or create new), read-only Parent Attributes list. *(Drop SMS Templates section in `CategoryActivity`.)* |
| **Attributes** | [`AttributeListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AttributeListActivity.java) | [`AttributeActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/AttributeActivity.java) | Reusable custom fields attached to categories. Fields: Name, Type (`TEXT = 1`, `NUMBER = 2`, `LIST = 3`, `CHECKBOX = 4`), Values (semicolon-separated list options for `LIST`, or `checked;unchecked` labels for `CHECKBOX`), Default Value (text or checkbox). |
| **Payees** | [`PayeeListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PayeeListActivity.java) | [`PayeeActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PayeeActivity.java) | Standard `MyEntityListActivity` (with live search filter & active/inactive visual state) + `MyEntityActivity` (Title + `isActive` checkbox). |
| **Projects** | [`ProjectListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ProjectListActivity.java) | [`ProjectActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ProjectActivity.java) | Same `MyEntityListActivity` / `MyEntityActivity` (Title + `isActive`). |
| **Locations** | [`LocationsListActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/LocationsListActivity.java) | [`LocationActivity`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/LocationActivity.java) | **Dropped in Fintozzi** (legacy GPS coordinates/resolvedAddress were mostly unused and overlapped with Payees; discarded on `.backup` import). |

---

### 3.6 Backup, Restore & Import/Export

**Original Sources:**
- Native Backup/Restore: [`Backup.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/backup/Backup.java), [`DatabaseExport.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/backup/DatabaseExport.java), [`DatabaseImport.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/backup/DatabaseImport.java), [`FullDatabaseImport.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/backup/FullDatabaseImport.java), [`IntegrityFix.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/IntegrityFix.java)
- Legacy restore alter scripts: [`20100114_1158_alter_accounts_types.sql`](../../financisto/app/src/main/assets/database/alter/20100114_1158_alter_accounts_types.sql), [`20110903_0129_alter_template_splits.sql`](../../financisto/app/src/main/assets/database/alter/20110903_0129_alter_template_splits.sql), [`20171230_1852_alter_electronic_account_type.sql`](../../financisto/app/src/main/assets/database/alter/20171230_1852_alter_electronic_account_type.sql)
- CSV: [`export/csv/`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/export/csv) *(QIF in `export/qif/` is dropped)*
- Sample backup in this repo: [`backup.example.txt`](../backup.example.txt)

#### Native Financisto `.backup` Format Specification
1. **Transport:** UTF-8 plain text OR GZIP-compressed UTF-8 text. Importer MUST auto-detect GZIP via the first 2 bytes (`GZIPInputStream.GZIP_MAGIC = 0x8b1f`, see `DatabaseImport.decompressStream`).
2. **Structure:**
   ```text
   PACKAGE:ru.orangesoftware.financisto
   VERSION_CODE:...
   VERSION_NAME:...
   DATABASE_VERSION:217
   #START
   $ENTITY:<table_name>
   _id:1
   column_name:value (newlines replaced with spaces on export)
   $$
   ...
   #END
   ```
3. **Exported Tables** (`Backup.BACKUP_TABLES`): `account`, `attributes`, `category_attribute`, `transaction_attribute`, `budget`, `category`, `currency`, `locations`, `project`, `transactions`, `payee`, `ccard_closing_date`, `sms_template`, `split` (unused), `currency_exchange_rate`.
   - `running_balance` is **never** backed up; it is always recomputed after restore.
   - System sentinel rows (`_id <= 0`) are excluded on export and ignored on import.

#### Critical Compatibility Rules for Importing Financisto `.backup` into Fintozzi Room 3

Because Fintozzi uses Room 3 with **enforced Foreign Keys, Kotlin `Instant`/`LocalDate`, adjacency-list `Category`, and no `_id <= 0` sentinel rows**, the Fintozzi backup importer cannot blindly stream rows directly into SQLite as Financisto did. It MUST stage/transform entities as follows:

1. **Skip Dropped/Unused Tables:** Ignore `locations`, `location`, `sms_template`, `split`, and `ccard_closing_date`. Ignore any row with `_id <= 0`.
2. **Legacy Column & Enum Normalization** (from `DatabaseImport.cleanupValues` and `Backup.RESTORE_SCRIPTS`):
   - `attributes`: rename `name` → `title`.
   - `account`:
     - Legacy `type` in `{VISA, VISA_ELECTRON, MASTERCARD, MAESTRO, AMEX}` → set `type = "DEBIT_CARD"` (and populate `issuer` from legacy `card_issuer` only if `issuer` is blank; `card_issuer` itself is dropped).
     - Legacy `type == "PAYPAL"` → set `type = "ELECTRONIC"` (using `issuer` if blank).
     - Map column names: `creation_date` → `creationDatetime`, `last_transaction_date` → `lastTransactionDatetime`, `updated_on` → `updateDatetime`.
     - `last_category_id: 0` → `null`. (Note: `last_account_id` is currently not on Fintozzi's `Account` entity.)
   - `category`:
     - Financisto exports `left` and `right` (nested set), **not** `parent_id`!
     - **Conversion algorithm:** Sort all imported categories by `left ASC`. Maintain a stack of active ancestor intervals `(id, right)`: while stack top has `top.right < curr.left`, pop. The stack top (if non-empty) is `curr.parentId`; push `(curr.id, curr.right)`. Assign sibling `sortOrder` sequentially.
     - Preserve `last_project_id = 0` → `null`; discard legacy `last_location_id`.
   - `transactions`:
     - Map `is_template` (`0`/`1`/`2`) → `type: TransactionType` (`REGULAR`/`TEMPLATE`/`SCHEDULED`).
     - Normalize `isSplitParent` from actual split children (any transaction referenced by a child's `parentId` has `isSplitParent = true`, and childless transactions have `isSplitParent = false`, rather than trusting `category_id == -1` alone).
     - On export (`BackupSerializer`), emit transactions chronologically with each parent's split children immediately following their parent.
     - Convert sentinel zeros to `null` for all nullable FKs: `to_account_id`, `category_id`, `project_id`, `payee_id`, `parent_id`, `original_currency_id` (and discard legacy `location_id`).
     - **Legacy split-template fix** (`20110903_0129_alter_template_splits.sql`): propagate parent's `type` (`TEMPLATE` / `SCHEDULED`) onto its split children (`parentId == parent.id`).
     - Map `updated_on` → `updateDatetime`.
   - `currency`:
     - Note that `decimal_separator` and `group_separator` in Financisto backups are often single-quoted strings like `'.'` and `','` (see [`Currency.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/Currency.java)). Handle both quoted and unquoted forms when formatting.
   - `currency_exchange_rate`:
     - `rate_date` is epoch milliseconds at midnight → convert via `DateConverter` (`LocalDate`).
   - `budget`:
     - In Financisto `.backup`, `budget.category_id` and `budget.project_id` are **comma-separated ID strings** (e.g., `"12,15"` or `""`), and `currency_id` can be `0` or `-1` when the budget targets an account via `budget_account_id`.
     - Map `currency_id <= 0` → `null` on [`Budget.currencyId`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Budget.kt), split `category_id` into [`BudgetCategory`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/BudgetCategory.kt) rows, and split `project_id` into [`BudgetProject`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/BudgetProject.kt) rows (skipping any missing referenced IDs).
3. **Topological Insertion Order (for Room FK integrity):**
   Inside a single database transaction (after clearing existing tables in reverse order):
   1. `Currency`
   2. `Project`
   3. `Category` (in `left ASC` order so every parent exists before its children; update `lastProjectId` safely only if target ID exists)
   4. `Payee` (clear dangling `lastCategoryId` if missing)
   5. `Account` (clear dangling `lastCategoryId` if missing)
   6. `Attribute`
   7. `CategoryAttribute` (skip rows referencing missing category or attribute)
   8. `Transaction` — **parents first (`parentId == null`), then split children (`parentId != null`)**
   9. `TransactionAttribute` (skip system attributes like `attributeId == -1` if `Attribute` doesn't have `-1`, or handle separately)
   10. `CurrencyExchangeRate`
   11. `Budget` (parents `parentBudgetId == null` before children)
   12. `BudgetCategory`, `BudgetProject` (skip rows referencing missing budget, category, or project)
4. **Post-Import Rebuild (`IntegrityFix` equivalent):**
   - Recalculate `account.totalAmount` and `account.lastTransactionDatetime` from imported `REGULAR` transactions.
   - Rebuild the entire `running_balance` table.
   - Re-schedule background workers for scheduled transactions (if implemented).

#### CSV Import/Export *(QIF Dropped)*
- **CSV Export** ([`CsvExport.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/export/csv/CsvExport.java)): UTF-8 (with BOM), configurable separator (`,` / `;` / `\t`), optional header (`date,time,account,amount,currency,original amount,original currency,category,parent,payee,location,project,note,status`), optional split expansion, respects active `BlotterFilter`.
- **CSV Import** ([`CsvImport.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/export/csv/CsvImport.java)): targets a selected account, configurable date format, separator, currency format, and header-based column mapping; auto-creates missing categories/payees/projects.
- **Storage Access:** Replace legacy `FolderBrowser` / direct filesystem paths with Android Storage Access Framework (`ActivityResultContracts.OpenDocument` / `CreateDocument` / `OpenDocumentTree`).

---

### 3.7 Preferences Screen (Inventory & Simplification Plan)

Original definition: [`res/xml/preferences.xml`](../../financisto/app/src/main/res/xml/preferences.xml), [`PreferencesActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PreferencesActivity.java), [`MyPreferences.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/MyPreferences.java).

Fintozzi should store settings in **Jetpack DataStore** (Preferences DataStore) and present a clean, flat Material 3 Compose Settings screen.

| Legacy Section | Legacy Preference Keys | Porting Recommendation |
|---|---|---|
| **General UI** | `ui_language` | **Modernize:** Use Android 13+ Per-App Language API (`AppCompatDelegate.setApplicationLocales`). |
| | `startup_screen` (`ACCOUNTS`/`BLOTTER`/`BUDGETS`/`REPORTS`) | **Keep** (simple dropdown). |
| **Accounts Screen** | `sort_accounts`, `hide_closed_accounts`, `show_account_last_transaction_date` | **Keep** (or move sort/hide directly into Account screen filter/sort chips!). |
| | `quick_menu_account_enabled`, `show_menu_button_on_accounts_screen`, `alternate_account_rows` | **Drop:** Replace with standard Material 3 list styling & tap/overflow UX. |
| **Blotter Screen** | `show_running_balance` | **Keep.** |
| | `quick_menu_transaction_enabled`, `collapse_blotter_buttons`, `alternate_blotter_rows` | **Drop:** Standardize on clean Material 3 FAB / expandable FAB + tap/overflow UX. |
| **Transaction Screen** | `remember_last_account`, `remember_last_category`, `remember_last_location`, `remember_last_project` | **Keep** (possibly simplify into 1–2 toggles). |
| | `ntsl_show_payee`, `ntsl_show_location`, `ntsl_show_project`, `ntsl_show_note`, `ntsl_show_currency`, `ntsl_show_category_in_transfer`, `ntsl_show_payee_in_transfers` | **Simplify:** Keep only high-value toggles (or collapse optional fields into a "More fields" expandable section instead of 15 checkboxes). |
| | `ntsl_show_is_ccard_payment`, `ntsl_use_fixed_layout`, `ntsl_show_*_order`, `ntsl_show_picture`, `ntsl_enter_currency_decimal_places`, `ntsl_open_calculator_for_template_transactions`, `ntsl_set_focus_on_amount_field`, `use_hierarchical_category_selector`, `hierarchical_category_selector_*` | **Drop:** Credit card statements are dropped, and a modern Compose transaction form + searchable hierarchical category bottom sheet makes the layout/input prefs obsolete. |
| **Protection** | `pin_protection`, `pin`, `pin_protection_use_fingerprint`, `pin_protection_use_fingerprint_fallback_to_pin`, `pin_protection_lock_transaction`, `pin_protection_lock_time`, `pin_protection_haptic_feedback` | **Drop:** App lock (PIN and biometric) is dropped. |
| | `enable_widget` | **Drop:** Home screen widgets are dropped. |
| **Home Screen Shortcuts** | `shortcut_new_transaction`, `shortcut_new_transfer` | **Modernize:** Static/pinned `ShortcutManagerCompat` shortcuts in `shortcuts.xml` instead of legacy `INSTALL_SHORTCUT` broadcast. |
| **Database Backup** | `database_backup_folder`, `auto_backup_enabled`, `auto_backup_time`, `auto_backup_reminder_enabled`, `auto_backup_warning_enabled` | **Modernize:** Use SAF `OpenDocumentTree` URI + `WorkManager` periodic auto-backup. |
| **Google Drive Backup** | `google_drive_*`, `backup_folder` | **Drop / Defer:** Commented-out/broken in upstream Financisto; SAF already works with Drive/Nextcloud/local storage providers. |
| **Exchange Rates** | `exchange_rate_provider`, `openexchangerates_app_id` | **Simplify / Update:** Use a working free API via Retrofit (e.g., ECB/Frankfurter) + optional API key if needed. |
| **Entity Selectors & Sort Orders** | `payee_selector`, `location_selector`, `project_selector`, `sort_locations`, `sort_templates`, `sort_budgets` | **Drop:** Always provide combined search-and-pick sheets; put sort controls directly in list screens if needed. |
| **Other** | `include_transfers_into_reports`, `restore_missed_scheduled_transactions` | **Keep** (if Reports & Scheduled Transactions are implemented). |

---

## 4. Features to Reimplement Differently

### 4.1 Budgets *(Implemented)*

**Original Sources:** [`BudgetListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BudgetListActivity.java), [`BudgetActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BudgetActivity.java), [`BudgetBlotterActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/BudgetBlotterActivity.java), [`BudgetsTotalCalculator.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/db/BudgetsTotalCalculator.java), [`Budget.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/model/Budget.java), [`RecurUtils.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/RecurUtils.java)

- **Behavior & Fintozzi Implementation** ([`BudgetsScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetsScreen.kt), [`BudgetBlotterScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetBlotterScreen.kt), [`BudgetEditScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetEditScreen.kt), [`BudgetCalculator.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetCalculator.kt), [`BudgetRecurrence.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetRecurrence.kt), [`BudgetRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BudgetRepository.kt)):
  - A budget targets either a **specific Account** (`budgetAccountId`) OR **all accounts in a Currency** (`budgetCurrencyId`), filtered by zero or more Categories (optionally including subcategories) and zero or more Projects, over a period or recurrence.
  - **Sign Convention:** Positive `amount` = spending limit; negative `amount` = saving/income goal (`isSavingBudget`).
  - **Options:** `includeSubcategories` (expand selected categories via subtree), `expanded` (**Ease conditions**: match transactions in selected categories **OR** selected projects instead of requiring both AND), and `includeCredit` (whether income/refunds offset expenses in the budget total).
  - **Recurring Budgets:** For full round-trip `.backup` compatibility with Financisto, Fintozzi preserves Financisto's `budget.recur` wire format ([`BudgetRecurrence`](../app/src/main/java/dev/jmakovicka/fintozzi/data/budget/BudgetRecurrence.kt)) and materializes recurring periods as child rows linked via `parentBudgetId` (`recurNum = 0..n-1`), copying `BudgetCategory` and `BudgetProject` join rows onto **every** materialized period row. Editing any child entry resolves to the root budget and atomically replaces the series; deleting a recurring child prompts for *This entry* vs *All entries*.
  - Tapping a budget opens [`BudgetBlotterScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetBlotterScreen.kt) showing the summary card and matching regular leaf transactions; tapping the top-bar total pill opens the shared [`TotalsBreakdownScreen.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/common/TotalsBreakdownScreen.kt) via [`BudgetTotalsViewModel.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/ui/budgets/impl/BudgetTotalsViewModel.kt).
  - The editor hides the Projects selector (and Ease conditions toggle, unless already enabled) when no active projects exist.

### 4.2 Reports

**Original Sources:** [`ReportsListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ReportsListActivity.java), [`ReportType.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/report/ReportType.java), [`ReportActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ReportActivity.java), [`Report2DChartActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/Report2DChartActivity.java), [`report/`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/report)

- **Original 11 Report Types (`ReportType`):**
  - **6 Categorical Bar/Pie Reports** (support toggling Income / Expense / Both / Summary via [`IncomeExpense.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/report/IncomeExpense.java), filtering via `ReportFilterActivity`, and drill-down into `SplitsBlotterActivity` or `SubCategoryReport`):
    1. By Period
    2. By Category (top-level rollup)
    3. By Sub-Category (drill-down)
    4. By Payee
    5. By Location
    6. By Project
  - **5 2D Time-Series Line Charts** (`Report2DChartActivity` + custom Canvas `Report2DChartView`, plotting monthly/period history for a chosen entity):
    7. Account by Period
    8. Category by Period
    9. Payee by Period
    10. Location by Period
    11. Project by Period
- **Redesign Notes:**
  - Completely rewrite using Room aggregate queries + Compose Canvas / modern charting library (drop `achartengine` and legacy `v_report_*` views).
  - Preserve **multi-currency conversion to Home Currency** (reusing Fintozzi's rate-lookup logic in `BlotterDao`) and **drill-down to filtered transactions** (using flat splits so split transactions attribute to their child categories).

### 4.3 Scheduled Transactions & Planner

**Original Sources:** [`ScheduledListActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/ScheduledListActivity.java), [`PlannerActivity.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/activity/PlannerActivity.java), [`RecurrenceScheduler.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/service/RecurrenceScheduler.java), [`FuturePlanner.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/FuturePlanner.java), [`recur/`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/recur)

- **Original Behavior:**
  - Stored in `transactions` with `is_template = 2` (`TransactionType.SCHEDULED`), `recurrence` string (frequency/pattern/until), `notification_options` string, `last_recurrence` timestamp, and optional system attribute `DELETE_AFTER_EXPIRED` (`attribute_id = -1`).
  - `RecurrenceScheduler` sets `AlarmManager` alarms per scheduled transaction; when triggered, `FinancistoService` duplicates the template into a real transaction, posts a notification, reschedules the next occurrence, or deletes the schedule if expired.
  - On reboot or backup restore, `restoreMissedSchedules()` catches up missed occurrences (capped at 1000) and notifies the user with a deep link to `MassOpActivity` filtered to `status = RS`.
  - `PlannerActivity` projects upcoming regular future transactions + expanded scheduled recurrences over a future `PeriodType` (`THIS_MONTH`, `NEXT_MONTH`, `NEXT_3_MONTHS`, etc.) with projected totals.
- **Redesign Notes:**
  - Replace `AlarmManager` + `JobIntentService` + `BOOT_COMPLETED` receiver with **`WorkManager`** (periodic/expedited check + notification channel).
  - Keep compatibility with Financisto's `recurrence` string format (documented in [`Recurrence.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/recur/Recurrence.java) and [`RecurrencePattern.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/recur/RecurrencePattern.java)) if imported backups contain scheduled transactions.

---

## 5. Dropped Features & Legacy Patterns

Do **not** port any of the following:
- **Homebrew ORM & Query Builders:** `ru.orangesoftware.orb.*`, `DatabaseHelper`, `DatabaseAdapter`, `MyEntityManager`, `WhereFilter`, `Criteria` raw SQL concatenation. Use Room 3 DAOs and typed filter data classes.
- **SMS Processing:** `SmsReceiver`, `SmsTransactionProcessor`, `SmsTemplate`, `SmsDragListActivity`, `SmsTemplateActivity`, `RECEIVE_SMS` permission, and the SMS Templates section inside `CategoryActivity`.
- **Home Screen Widgets:** `AccountWidget`, `AccountWidget3x1`, `AccountWidget4x1`, and all `AccountWidget.updateWidgets()` calls.
- **QIF Import/Export:** `export/qif/*`, `QifExportActivity`, `QifImportActivity` (preserve CSV + native `.backup` only).
- **Credit Card Statements & Monthly View:** `MonthlyViewActivity`, `CCardStatementClosingDayActivity`, `ccard_closing_date` table, `isCCardPayment` transaction checkbox (dropped from `Transaction`), and `closingDay`/`paymentDay` statement logic.
- **App Lock (PIN / Biometric):** `PinProtection`, `PinActivity`, `PinDialogPreference`, and `pin_protection_*` preferences.
- **Legacy Photo Attachments:** `attached_picture` / `blob_key` file handling (`PicturesUtil`) — columns dropped from `Transaction` and ignored by `BackupParser` on legacy `.backup` import.
- **Deprecated Android Infrastructure:** `TabActivity`, `ListActivity`, `PreferenceActivity`, `AsyncTask`, `CursorAdapter`/`startManagingCursor`, `ProgressDialog`, `JobIntentService`, `GreenDroid QuickActionGrid`, `FolderBrowser`, `achartengine`, legacy Google Drive v3/Dropbox upload hooks.

---

## 6. Essential Bookkeeping Invariants & Porting Gotchas

These domain rules are critical to keeping financial data accurate and compatible with Financisto:

1. **Fixed-Scale Monetary Amounts (`Currency.MAX_DECIMALS` / `Currency.MINOR_UNIT_MULTIPLIER`):**
   - Every monetary `Long` (`fromAmount`, `toAmount`, `originalFromAmount`, `totalAmount`, `totalLimit`, `balance`, `Budget.amount`) is stored at fixed scale [`Currency.MAX_DECIMALS`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Currency.kt) (`2`, i.e. `amount / Currency.MINOR_UNIT_MULTIPLIER`), **regardless of `Currency.decimals`** (see [`Utils.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/utils/Utils.java) and [`AmountInput.java`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/widget/AmountInput.java)). `Currency.decimals` only affects display formatting via [`MoneyFormatter`](../app/src/main/java/dev/jmakovicka/fintozzi/data/format/MoneyFormatter.kt).
   - Sign conventions:
     - Expense: `fromAmount < 0`, `toAccountId == null`.
     - Income: `fromAmount > 0`, `toAccountId == null`.
     - Transfer: `fromAmount < 0` (out of `fromAccountId`), `toAmount > 0` (into `toAccountId`).
     - Credit card limit: `totalLimit <= 0` (stored negative); available credit = `abs(totalLimit) + totalAmount`.

2. **Account Deletion — Orphan Transfer Preservation (CRITICAL Fintozzi Gotcha — implemented in [`AccountRepository.deleteAccount`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/AccountRepository.kt)):**
   - In Fintozzi's [`Transaction.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/db/entities/Transaction.kt), both `fromAccountId` and `toAccountId` have `onDelete = ForeignKey.CASCADE`.
   - **Never call `accountDao.delete(account)` directly!** Doing so would silently cascade-delete incoming transfers and corrupt the *other* account's balance!
   - Instead, replicate [`DatabaseAdapter.deleteAccount()`](../../financisto/app/src/main/java/ru/orangesoftware/financisto/db/DatabaseAdapter.java) inside a single Room transaction **before** deleting the account:
     1. Transfers *into* the deleted account (`toAccountId = id`) → convert to plain expenses on `fromAccountId` (`toAccountId = null, toAmount = 0`).
     2. Transfers *out of* the deleted account (`fromAccountId = id AND toAccountId != null`) → convert to plain incomes on `toAccountId` (`fromAccountId = toAccountId, fromAmount = toAmount, toAccountId = null, toAmount = 0, parentId = null`).
     3. Delete remaining transactions with `fromAccountId = id`, then delete the account.

3. **Split Transaction Invariants:**
   - A split parent has `isSplitParent = true`, `categoryId = null`, and `toAccountId = null`.
   - Each split child has `parentId = parent.id`, `fromAccountId = parent.fromAccountId`, `datetime = parent.datetime`, `type = parent.type`.
   - Sum of children's `fromAmount` must equal parent's `fromAmount` (already checked in `TransactionDao.checkSplits`).
   - Account balance & running balance updates apply to **the parent** (for `fromAccountId`) and to **split transfer children** (for their `toAccountId` only — never double-counting `fromAccountId`!).
   - Editing, deleting, clearing, reconciling, or duplicating a split child in the UI always resolves to its parent.
   - **Note:** `Transaction.parentId` has `onDelete = ForeignKey.RESTRICT`, so split children must always be deleted before the parent (already handled by `TransactionDao.deleteTransaction`).

4. **Templates & Scheduled Rows Do Not Affect Balances:**
   - Only `TransactionType.REGULAR` (`is_template = 0`) affects `account.totalAmount`, `account.lastTransactionDatetime`, and `running_balance`.
   - Duplicating a template/transaction copies splits and `TransactionAttribute`s, resets `datetime = now`, and clears `recurrence`/`notificationOptions` when creating a regular transaction (implemented in [`TransactionRepository.kt`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/TransactionRepository.kt); Fintozzi drops Financisto's template amount multiplier spinner).

5. **Category Tree Invariants:**
   - Every child category inherits its `CategoryType` (`INCOME` vs `EXPENSE`) from its root ancestor. Changing a category's parent or root type must propagate `type` to its entire subtree.
   - Deleting a category deletes its entire descendant subtree; transactions referencing deleted categories have `categoryId` reset to `null` (already enforced via `ForeignKey.SET_NULL` in Fintozzi, though subtree deletion must be handled recursively or via CTE since `Category.parentId` uses `SET_NULL`, not `CASCADE`).
   - Prevent circular parent assignments by excluding the edited category and all its descendants from the Parent Category picker.

6. **Budget Materialization & Matching Invariants:**
   - Budget transaction matching operates strictly on regular leaf transactions (`type == REGULAR && !isSplitParent`) so split parents are never double-counted alongside their split children.
   - Positive `Budget.amount` represents a spending budget; negative represents a saving goal. `Budget.expanded = true` enables **Ease conditions** (match Category **OR** Project instead of AND).
   - Because `BudgetCategory` and `BudgetProject` are normalized per `budgetId`, every materialized period row in a recurring budget series must have its own join rows inserted (handled atomically in [`BudgetRepository.saveBudget`](../app/src/main/java/dev/jmakovicka/fintozzi/data/repository/BudgetRepository.kt)). Editing any entry in a recurring series always resolves to `parentBudgetId ?: id`.

7. **Running Balance & Integrity Repair:**
   - Maintain a user-accessible **Integrity Fix** action in the Menu screen (just like Financisto's `MenuListItem.MENU_INTEGRITY_FIX`) that recalculates all accounts' `totalAmount` & `lastTransactionDatetime` and rebuilds `running_balance` from scratch—invaluable after backup restore, mass delete, or future data migrations.
