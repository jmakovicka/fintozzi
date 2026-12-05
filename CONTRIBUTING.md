# Fintozzi Contributor Guide

This project aims at rewriting of [Financisto](https://github.com/dsolonenko/financisto) personal
finance tracker to Android of today.

This file contains the main points for new contributors and AI assistants

## Repository Overview
-   **Porting Reference Guide**: [`doc/financisto-porting-guide.md`](./doc/financisto-porting-guide.md) documents the original Financisto architecture, UI screens, control flow, backup import compatibility rules, and bookkeeping invariants, with links into the sibling `../financisto` checkout. **Consult this guide before porting or designing any screen or feature.**
-   **Source Code**: `app/src/main/java/dev/jmakovicka/fintozzi/` contains the primary application source code, organized by layer and feature:
    -   `db/` — Room 3 database, entities, DAOs (`suspend` and `Flow`), views, and type converters.
    -   `data/` — Pure-Kotlin domain logic, calculators, formatters, codecs, and rate clients (`account/`, `attribute/`, `backup/`, `blotter/`, `budget/`, `category/`, `common/`, `csv/`, `currency/`, `format/`, `preferences/`, `rates/`, `reports/`, `totals/`, `transaction/`) kept free of Android dependencies for fast JVM unit testing.
    -   `data/repository/` — `@Singleton` repositories encapsulating multi-DAO orchestration, transactional writes, and reactive `Flow` composition.
    -   `ui/common/` — Shared reusable Compose components and helpers (`TopBar`, `FloatingBottomBar`, `TotalsBreakdownScreen`, `BottomSheetComponents`, `EntitySelectorField`, `AmountInputRow`, `LabeledSwitchRow`, `NavigationMenuRow`, `EmptyStatePlaceholder`, `FintozziDatePickerDialog`, `PeriodSelector`, `CustomDateRangeSelector`, `FinancialUiHelpers`, `CalculatorBottomSheet`, `CalculatorEngine`, `PickerSearchField`, `FuzzySearchMatcher`, `ScrollAwareVisibility`, `LazyColumnFastScrollbar`).
    -   `ui/navigation/` — Navigation 3 `NavigationState`, `Navigator`, and `TopNavKey`/`AppDestination` definitions.
    -   `ui/<feature>/api/` and `ui/<feature>/impl/` — Public `@Serializable` navigation keys (`api`) and `internal` Compose screens, ViewModels, and Hilt entry-provider bindings (`impl`).
-   **Unit Tests**: `app/src/test/` contains **JUnit 5 (Jupiter)** unit tests (`org.junit.jupiter.api.*`) that run on the local JVM (`./gradlew testDebugUnitTest`). These cover pure-Kotlin logic that doesn't require an Android device, such as calculators, recurrence, formatting, validation, navigation, serialization, and converters.
-   **Android Tests**: `app/src/androidTest/` contains **JUnit 4 (`AndroidJUnit4`)** instrumented tests that run on an Android device or emulator (`./gradlew connectedDebugAndroidTest`). Use these for Room database integration tests, DAO/repository transactions, and Compose UI tests.


## Code Style & Architecture Conventions

To maintain consistency, we adhere to the official Kotlin and Android coding conventions (enforced via [`.editorconfig`](./.editorconfig)):

-   Please follow the [official Kotlin style guide](https://kotlinlang.org/docs/coding-conventions.html).
-   Adhere to the best practices recommended for [Jetpack Compose](https://developer.android.com/jetpack/compose/documentation#best-practices).
-   Keep user-facing strings in `app/src/main/res/values/strings.xml` rather than hardcoding them in Compose UI.
-   **Monetary scale & precision**: Represent monetary values with the `Amount` inline value class rather than raw `Long`. Each currency stores its `Amount` minor units at its own per-currency scale (`currency.storageDecimals == currency.displayDecimals == Currency.clampDecimals(currency.decimals)`, `0..Currency.MAX_DECIMALS`, currently capped at `3`). Never hardcode decimal digits (`2`), minor-unit multipliers (`100`), or fixed-precision placeholders (such as `"0.00"`); use `Currency.DEFAULT_DECIMALS` (`2`) — not `Currency.MAX_DECIMALS` — for null-currency fallbacks and new-currency defaults, derive scale from the currency (`currency.storageDecimals`, `currency.displayDecimals`, `Currency.storageDecimalsOf(...)`, `Currency.displayDecimalsOf(...)`, `Currency.minorUnitMultiplier(...)`), route all formatting, parsing, major-unit conversion, and rescaling through `MoneyFormatter` with an explicit `Currency` or `storageDecimals`, and route all cross-currency conversions and rate derivation through `ExchangeRateMath` with explicit source/target currencies or scales. When normalizing free-form decimal strings (such as receipt OCR amounts), consult the target currency's `storageDecimals` and separator settings so 3-decimal comma amounts (e.g. `12,345` KWD) are not misread as thousands separators. Editing a currency's `decimals` rescales all affected transactions, budgets, account limits, and rebuilt running balances atomically via `CurrencyAmountRescaler` (`CurrencyRepository.updateCurrency`); legacy Financisto backup restores (`BackupFormat.FINANCISTO`) rescale from `max(2, rawDecimals)` to `currency.storageDecimals`. In Compose UI, pass `LocalLocale.current.platformLocale` explicitly to `MoneyFormatter.formatAmount(...)` / `MoneyFormatter.formatMajorUnits(...)` so formatted numbers react to locale configuration changes.
-   **`Money` vs. `(Amount, Currency)`**:
    -   **Use `Money(amount, currency)` (`db/entities/Money.kt`)** whenever a monetary value is bound to a non-null `Currency`—in particular domain totals/summaries (`AccountsTotalResult.Value`, `BlotterTotalResult.Value`, `HomeTotalSummary.Value`, `CurrencyTotalEntry`, `TotalsReportUiState.netWorth`), multi-currency conversions and rate calculations (`ExchangeRateMath.convert`, `calculateTarget`, `calculateRate`), and parsing/formatting (`MoneyFormatter.parseMoney`, `MoneyFormatter.formatAmount(money)`, `BlotterFormatting`). Prefer `Money`'s currency- and scale-checked `+`, `-`, `compareTo`, `sumMoney`, and `sumOfMoney` helpers so cross-currency or cross-scale bugs fail fast.
    -   **Keep `Amount` separate from `Currency`** in: (1) Room entities, DAOs, and SQL projections (zero-overhead `@JvmInline` `Long` columns paired with `CurrencyId`), (2) homogeneous multi-amount containers that share a single currency (`BarReportData`/`ReportBarItem`, `TotalsChartData`/`BalancePoint`, `BudgetComputedItem`) so the currency reference is not duplicated per item and the shared-currency invariant stays explicit, and (3) nullable-currency fallback paths (`Currency?`, such as unloaded editor states or single-currency formatting falling back to `Currency.DEFAULT_DECIMALS`). Keep `Money.currency` strictly non-null; use `(Amount, Currency?)` overloads for fallback formatting or `Money?` when the whole value is optional.
-   **Locale-safe case conversions**: Always pass `Locale.ROOT` to `.uppercase(Locale.ROOT)` / `.lowercase(Locale.ROOT)` for ISO currency codes, HTTP/JSON keys, wire formats (recurrence rules, backups), and enum/storage-key parsers so Turkish/Azeri case mapping (`i` ↔ `İ`) never corrupts identifiers or requests.
-   **Coroutines & lifecycle**:
    -   Always rethrow `CancellationException` when catching `Exception` inside `suspend` functions or ViewModel coroutines so structured cancellation is never swallowed.
    -   Collect `StateFlow` in Compose using `collectAsStateWithLifecycle()` rather than `collectAsState()`.
-   **Shared data-layer utilities**:
    -   Annotate repositories with `@Singleton` when injected across ViewModels/screens.
    -   Reuse `TotalsCalculatorUtils` (`resolveHomeCurrency`, `resolveLatestRate`, `selectValidRate`, `convertAmount`, `resolveDisplayCurrency`), `HistoricalRateTable` (date-ordered historical exchange-rate lookup across multi-day ranges), and `CurrencyTotalsBreakdown.fromEntries(...)` in `data/totals/` for multi-currency totals and exchange-rate conversions instead of duplicating currency/rate lookup logic.
    -   Reuse `CategoryTreeHelper` in `data/category/` for category tree building, descendant subtree collection (`collectSubtreeIds`), and ancestor/inherited-attribute traversal.
    -   Reuse `AttributeValueCodec` in `data/attribute/` for parsing/formatting attribute list options, checkbox labels, and default/display values.
    -   Reuse `SerializedBlotterFilter` in `data/blotter/` for `@Serializable` blotter filter state shared across Navigation 3 keys and `SharedPreferences` persistence (`ReportFilterStore`, and follow the same pattern as `PlannerFilterStore` for persisted filter preferences).
    -   Reuse `EntityFilterUtils` (`filterVisibleAccounts`, `filterVisibleTags`, `ACCOUNT_COMPARATOR`, `TAG_COMPARATOR`) in `data/common/` when filtering active entities plus any currently selected inactive entity in editors, and **always** sort accounts for display in screens, selectors, filters, or repositories with `EntityFilterUtils.ACCOUNT_COMPARATOR` (`isActive` descending, `sortOrder` **descending** — higher `sortOrder` first, matching the Accounts screen and Financisto — then case-insensitive `title` ascending). Never write ad-hoc account comparators such as `compareBy { it.sortOrder }`.
-   **Compose & Material 3 (1.5.0) conventions**:
    -   Use the non-deprecated `ListItem(onClick = ..., leadingContent = ...) { Text(...) }` overload instead of `headlineContent` + `Modifier.clickable`.
    -   Use `ExpandedModalBottomSheet` from `ui/common/BottomSheetComponents.kt` for modal bottom sheets (wraps `rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))` and avoids deprecated `skipPartiallyExpanded`), and `SheetActionItem` for action-sheet menu rows. For `ListItem` rows rendered directly inside a modal bottom sheet, pass `colors = ListItemDefaults.colors(containerColor = Color.Transparent)` so row containers blend with the sheet surface.
    -   Reuse shared form, picker, hub, and display primitives from `ui/common/` rather than creating per-feature duplicates:
        -   `EntitySelectorField` for picker selector rows (with optional leading icon/content, error text, and clear button),
        -   `AmountInputRow` for monetary inputs (applies `tnum`, optional `+/-` sign toggle, and inline `CalculatorBottomSheet`),
        -   `LabeledSwitchRow` for labeled toggle rows (uses a single accessible `Modifier.toggleable(role = Role.Switch)` container with `Switch(onCheckedChange = null)`),
        -   `NavigationMenuRow` for hub navigation lists (leading primary-tinted icon, title, description, trailing chevron, and hairline divider),
        -   `EmptyStatePlaceholder` for centered empty states (icon, title, subtitle, and optional action button),
        -   `LocalDatePickerDialog` (`FintozziDatePickerDialog.kt`) for calendar date selection,
        -   `PeriodSelector` / `BlotterPeriodSelector` (`PeriodSelector.kt`, backed by `CustomDateRangeSelector`) for all period pickers (compact `FlowRow` of `FilterChip` pills with an optional "All" chip and an expandable inline custom From/To date range) rather than building per-screen radio lists or duplicated chip groups,
        -   `FinancialUiHelpers` (`AmountSign`, `amountColor`, `TransactionStatus.indicatorColor()`, `TransactionStatus.statusLabelRes()`, `PeriodPreset.labelRes()`, `ExchangeRateProvider.displayNameRes()`, `formatLocalDate`, `formatPeriodLabel`) for consistent amount signs/colors, status indicators/labels, provider/period labels, and localized dates,
        -   `TransactionUiComponents` (`TransactionEntryKind`, `TransactionKindIconBadge`, `TransactionInfoDetailRow`) for consistent transaction kind icons/colors and action-sheet detail rows.
    -   Pass `windowInsets = WindowInsets(0)` on screen-level `TopAppBar` composables because `MainActivity`'s outer `Scaffold` already applies system bar padding to `NavDisplay`.
    -   Use `LocalResources.current.getString(...)` instead of `LocalContext.current.getString(...)` (which fails Compose lint's `LocalContextGetResourceValueCall`).
    -   Use `fontFeatureSettings = "tnum"` for monetary amounts, balances, deltas, exchange rates, and numeric values, and keep list rows compact.
    -   For row/entity actions, merge Financisto's Quick Action Grid, Context Menu, and Info Dialog into a single `ExpandedModalBottomSheet` with the info summary in the top header and grouped `SheetActionItem` actions separated by hairline dividers below (see `AccountActionsSheet.kt`, `BlotterActionsSheet.kt`, and `BudgetActionsSheet.kt`).
    -   Reuse `TotalsBreakdownScreen` (`CurrencyTotalsBreakdown`) for per-currency totals breakdowns opened from `TopBarTotalPill`, and `CalculatorBottomSheet` for calculator-assisted monetary/rate fields.
    -   In editors, hide optional entity selector fields (such as Payee or Tags) when no selectable entities exist (matching `TransactionEditScreen` and `BudgetEditScreen`), guard update saves on `isEditing` rather than only `editingId != null`, and enforce domain invariants (such as keeping a default currency) both in repository transactions and in the UI. When switching currencies in multi-currency editor flows, clear stale derived/converted amounts together with `rateText` so auto-fetched rates recompute consistent values, and clear transient editor hints (such as `conversionTransferHint`) on Save & New resets.
    -   **Accessibility, touch targets & primitive state**: Wrap radio-style option lists and swatch/calendar grids in `Modifier.selectableGroup()` with `Role.RadioButton` + `selected` semantics (`Modifier.selectable(...)` or `semantics`), and keep interactive touch targets at least `48.dp` (wrapping smaller visual shapes such as color swatches or calendar day circles in a `48.dp` hit target rather than shrinking the clickable box). Prefer `mutableIntStateOf` / `mutableLongStateOf` / `mutableFloatStateOf` over `mutableStateOf` for primitive Compose state, and extract shared generic picker sheets (e.g. `SingleChoicePreferencePickerBottomSheet`) rather than duplicating radio-sheet boilerplate.
    -   **Optimistic reorder lists backed by Room `Flow`s**: Preserve the optimistic local order (tracking expected persisted IDs until Room emits the matching order, the item set changes, or reorder mode exits) rather than resetting from `Flow` state as soon as `isDragging` becomes `false`, which causes a visual snap-back before the async DB write commits (see `AccountScreen.kt`).
    -   **Compose Preview note:** Avoid constructing `kotlin.time.Instant` directly inside `@Preview` functions — hoist preview `Instant` values to top-level `private val` constants so the IDE's single-file preview compiler does not hit an IR value-class lowering error (`computeValueClassRepresentation`).
    -   **`LazyPagingItems` inside `LazyColumn`:** Never pass `pagingItems.itemCount` as a plain `Int` into a composable that hands it to `LazyColumn { items(count = ..., key = itemKey) }` alongside `pagingItems.itemKey { ... }`. Because `itemKey` reads `pagingItems.itemSnapshotList` inside `NearestRangeKeyIndexMap`'s `derivedStateOf`, shrinking the list (for example, deleting the last item) re-evaluates `itemKey` against the stale `count` before recomposition runs and throws `IndexOutOfBoundsException`. Always read `pagingItems.itemCount` (or an `itemCount: () -> Int` provider lambda) **inside** the `LazyColumn` scope so `intervalContentState` subscribes to `itemSnapshotList` in sync with `itemKey` (see `BlotterScreen.kt`).
-   **Quick search & picker filtering**: All quick search widgets and searchable entity/option pickers must use `PickerSearchField` paired with `FuzzySearchMatcher.filterAndRank(...)` from `ui/common/` (accent/diacritic-insensitive, case-insensitive, typo-tolerant, and relevance-ranked) rather than plain `.contains(..., ignoreCase = true)`, and display a centered "no matches" message when filtering yields no results.
-   **Navigation 3 & Hilt assisted ViewModels**:
    -   Implement `TopNavKey` for top-level tabs (bottom nav shown, tab highlighted), `NavigationSuiteNavKey` for secondary screens that keep bottom nav visible with no tab highlighted (e.g., `AccountBlotterNavKey`, `BudgetBlotterNavKey`), and plain `NavKey` for full-screen flows/editors that hide bottom nav (e.g., `AccountEditNavKey`, `TransactionEditNavKey`, `BudgetEditNavKey`, `*TotalsNavKey`).
    -   For parameterized destinations, use `@HiltViewModel(assistedFactory = ...)` instantiated via `hiltViewModel<Vm, Vm.Factory> { it.create(...) }` inside the feature's `*EntryProvider.kt`.
-   **Room 3 patterns**:
    -   Run multi-DAO write transactions with `database.useWriterConnection { it.immediateTransaction { ... } }` (Room 3 replaces Room 2's `withTransaction`), and batch multi-row inserts/upserts (such as downloaded exchange rates) in a single list `@Upsert` or transaction rather than looping per-item writes.
    -   For entity editors, prefer explicit column-targeted `UPDATE` queries (like `AccountDao.updateEditableFields`) over `@Update` on full entities so calculated/metadata columns (`totalAmount`, `lastTransactionDatetime`, `isActive`, legacy columns) are never overwritten.
    -   Never pass an empty collection to SQL `IN (:ids)` in a `@Query`; guard it with a boolean parameter (`:hasFilter = 0 OR col IN (:ids)`) and a non-empty sentinel list, and chunk large `IN (:ids)` lists (e.g. `SQLITE_BIND_CHUNK_SIZE = 500`).
    -   Avoid adding unconditional `LEFT OUTER JOIN`s to hot blotter/count/totals queries for rarely active optional filters (such as numeric amount search); keep optional metadata lookups inside short-circuited correlated primary-key subqueries or dedicated query paths so common unfiltered queries stay lean.
    -   Follow the [Database Schema Changes & Migrations](#database-schema-changes--migrations) workflow whenever modifying Room entities, indexes, or foreign keys.
-   **Formatting & verification**: Run the Android Studio formatter (`Code -> Reformat Code`) and verify with Gradle before committing. Note: run compilation tasks (`./gradlew :app:assembleDebug :app:compileDebugAndroidTestKotlin`) and test/lint tasks (`./gradlew :app:testDebugUnitTest :app:lintDebug`) in separate invocations to avoid intermittent KSP/Lint races in `lintAnalyzeDebugAndroidTest`.


## Database Schema Changes & Migrations

Fintozzi uses **Room 3** with schema export enabled (`ksp { arg("room.schemaLocation", "$projectDir/schemas") }` in `app/build.gradle.kts`). Exported schema snapshots live in `app/schemas/dev.jmakovicka.fintozzi.db.MainDatabase/<version>.json`.

Because this app stores personal financial history, **never enable destructive migrations** (`fallbackToDestructiveMigration*`) in `MainDatabase.build(...)`. Whenever you change an entity, column, index, or foreign key:

1. **Bump `MainDatabase.SCHEMA_VERSION` and keep prior schema JSONs immutable**:
   - Treat every committed `<version>.json` for a shipped schema version as immutable — never hand-edit older schema files.
   - Increment `MainDatabase.SCHEMA_VERSION`, run `./gradlew :app:assembleDebug` so KSP generates the new `<version>.json`, and commit the generated schema file together with the migration.
2. **Choose between `AutoMigration` and manual `Migration`**:
   - **Auto-migration (`androidx.room3.AutoMigration`)** — preferred for straightforward structural changes (adding a table, adding a nullable column or a column with `@ColumnInfo(defaultValue = ...)`, or renaming/deleting tables and columns):
     - Declare `autoMigrations = [AutoMigration(from = N, to = N + 1)]` on `@Database` in `MainDatabase.kt`.
     - For ambiguous renames or deletions, attach an `AutoMigrationSpec` (`spec = ...`) annotated with `@RenameColumn`, `@RenameTable`, `@DeleteColumn`, or `@DeleteTable`.
     - Both `<from>.json` and `<to>.json` must exist in `app/schemas/dev.jmakovicka.fintozzi.db.MainDatabase/`.
   - **Manual migration (`androidx.room3.migration.Migration`)** — required for data backfills, type/value conversions, foreign-key changes, or table rebuilds (create new table -> copy/transform rows -> drop old table -> rename -> recreate indexes):
     - Room 3 migrations operate on `SQLiteConnection` inside a `suspend` function (not Room 2's `SupportSQLiteDatabase`). Define them using `Migration(startVersion, endVersion) { connection -> connection.execSQL(...) }` (importing `androidx.room3.migration.Migration` and `androidx.sqlite.execSQL`).
     - Place migrations in `db/migrations/` (or `db/DatabaseMigrations.kt`) and register them in `MainDatabase.build(...)` via `.addMigrations(...)`.
     - Room runs `migrate(...)` inside a transaction; do not invoke generated DAOs from inside a migration.
     - If a manual migration recreates tables referenced by foreign keys, make sure all rows remain referentially valid (verify with `PRAGMA foreign_key_check`) and match Room's exact generated DDL/index definitions from the exported `<to>.json`.
3. **Update backup and restore compatibility (`data/backup/`)**:
   - Update `BackupFormat.kt`, `BackupSerializer.kt`, `BackupParser.kt`, `BackupDao.kt`, and `BackupCodecAndParserTest.kt` for any added, renamed, or removed tables/columns.
   - Preserve backward compatibility when restoring older Fintozzi or legacy Financisto `.backup` files: supply defaults for new columns and ignore dropped tables/columns gracefully.
4. **Add a migration test**:
   - Add an instrumented migration test in `app/src/androidTest/java/dev/jmakovicka/fintozzi/db/` (adding `androidx.room3:room3-testing` / `MigrationTestHelper` to `libs.versions.toml` and `app/build.gradle.kts` if not yet present) that creates the database at version `N` from its exported schema JSON, inserts representative rows, runs the migration to `N + 1`, and verifies both schema integrity and migrated data.


## Libraries and tools used
-   [**Kotlin**](https://kotlinlang.org/) for Android code and build scripts
-   [**Jetpack Compose**](https://developer.android.com/compose) and [**Navigation 3**](https://developer.android.com/guide/navigation/navigation-3) for Android UI
-   [**Room 3**](https://developer.android.com/training/data-storage/room) as the database abstraction layer
-   [**Hilt**](https://developer.android.com/training/dependency-injection/hilt-android) for dependency injection
-   [**Retrofit**](https://square.github.io/retrofit/) + [**kotlinx.serialization**](https://github.com/Kotlin/kotlinx.serialization) for REST API access and JSON serialization

Prefer libraries already available in Android, the Kotlin standard library, or third-party 
libraries we already depend on as seen in [`libs.versions.toml`](./gradle/libs.versions.toml).
