# Fintozzi Contributor Guide

This project aims at rewriting of [Financisto](https://github.com/dsolonenko/financisto) personal
finance tracker to Android of today.

This file contains the main points for new contributors and AI assistants

## Repository Overview
-   **Porting Reference Guide**: [`doc/financisto-porting-guide.md`](./doc/financisto-porting-guide.md) documents the original Financisto architecture, UI screens, control flow, backup import compatibility rules, and bookkeeping invariants, with links into the sibling `../financisto` checkout. **Consult this guide before porting or designing any screen or feature.**
-   **Source Code**: `app/src/main/java/dev/jmakovicka/fintozzi/` contains the primary application source code, organized by layer and feature:
    -   `db/` — Room 3 database, entities, DAOs (`suspend` and `Flow`), views, and type converters.
    -   `data/` — Pure-Kotlin domain logic, calculators, formatters, and backup codecs (`account/`, `backup/`, `blotter/`, `budget/`, `format/`, `totals/`, `transaction/`) kept free of Android dependencies for fast JVM unit testing.
    -   `data/repository/` — Repositories encapsulating multi-DAO orchestration, transactional writes, and reactive `Flow` composition.
    -   `ui/common/` — Shared reusable Compose components and helpers (`TopBar`, `FloatingBottomBar`, `TotalsBreakdownScreen`, `CalculatorBottomSheet`, `CalculatorEngine`, `PickerSearchField`, `FuzzySearchMatcher`, `ScrollAwareVisibility`).
    -   `ui/navigation/` — Navigation 3 `NavigationState`, `Navigator`, and `TopNavKey`/`AppDestination` definitions.
    -   `ui/<feature>/api/` and `ui/<feature>/impl/` — Public `@Serializable` navigation keys (`api`) and `internal` Compose screens, ViewModels, and Hilt entry-provider bindings (`impl`).
-   **Unit Tests**: `app/src/test/` contains **JUnit 5 (Jupiter)** unit tests (`org.junit.jupiter.api.*`) that run on the local JVM (`./gradlew testDebugUnitTest`). These cover pure-Kotlin logic that doesn't require an Android device, such as calculators, recurrence, formatting, validation, navigation, serialization, and converters.
-   **Android Tests**: `app/src/androidTest/` contains **JUnit 4 (`AndroidJUnit4`)** instrumented tests that run on an Android device or emulator (`./gradlew connectedDebugAndroidTest`). Use these for Room database integration tests, DAO/repository transactions, and Compose UI tests.
-   **AI Conversation History**: `doc/ai` archives conversations with AI assistants for reference on project decisions and code generation. This is for historical context and is not part of the main application.


## Code Style & Architecture Conventions

To maintain consistency, we adhere to the official Kotlin and Android coding conventions (enforced via [`.editorconfig`](./.editorconfig)):

-   Please follow the [official Kotlin style guide](https://kotlinlang.org/docs/coding-conventions.html).
-   Adhere to the best practices recommended for [Jetpack Compose](https://developer.android.com/jetpack/compose/documentation#best-practices).
-   Keep user-facing strings in `app/src/main/res/values/strings.xml` rather than hardcoding them in Compose UI.
-   **Monetary scale & precision**: Never hardcode the maximum decimal digits (`2`), minor-unit multiplier (`100`), or fixed-precision placeholders (such as `"0.00"`). Always use the single source of truth in `Currency`'s companion object (`Currency.MAX_DECIMALS`, `Currency.MINOR_UNIT_MULTIPLIER`, `Currency.clampDecimals(...)`) and `MoneyFormatter` for formatting and parsing amounts.
-   **Compose & Material 3 (1.5.0) conventions**:
    -   Use the non-deprecated `ListItem(onClick = ..., leadingContent = ...) { Text(...) }` overload instead of `headlineContent` + `Modifier.clickable`.
    -   Use `rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))` for `ModalBottomSheet` (avoid deprecated `skipPartiallyExpanded`).
    -   Pass `windowInsets = WindowInsets(0)` on screen-level `TopAppBar` composables because `MainActivity`'s outer `Scaffold` already applies system bar padding to `NavDisplay`.
    -   Use `LocalResources.current.getString(...)` instead of `LocalContext.current.getString(...)` (which fails Compose lint's `LocalContextGetResourceValueCall`).
    -   Use `fontFeatureSettings = "tnum"` for monetary amounts and balances, and keep list rows compact.
    -   For row/entity actions, merge Financisto's Quick Action Grid, Context Menu, and Info Dialog into a single `ModalBottomSheet` with the info summary in the top header and grouped actions separated by hairline dividers below (see `AccountActionsSheet.kt`, `BlotterActionsSheet.kt`, and `BudgetActionsSheet.kt`).
    -   Reuse `TotalsBreakdownScreen` (`CurrencyTotalsBreakdown`) for per-currency totals breakdowns opened from `TopBarTotalPill`, and `CalculatorBottomSheet` for calculator-assisted monetary/rate fields.
    -   In editors, hide optional entity selector fields (such as Payee, Location, or Project) when no selectable entities exist (matching `TransactionEditScreen` and `BudgetEditScreen`).
    -   **Compose Preview note:** Avoid constructing `kotlin.time.Instant` directly inside `@Preview` functions when possible, as the IDE's single-file preview compiler can hit an IR value-class lowering error (`computeValueClassRepresentation`) on `Instant` literals.
-   **Quick search & picker filtering**: All quick search widgets and searchable entity/option pickers must use `PickerSearchField` paired with `FuzzySearchMatcher.filterAndRank(...)` from `ui/common/` (accent/diacritic-insensitive, case-insensitive, typo-tolerant, and relevance-ranked) rather than plain `.contains(..., ignoreCase = true)`.
-   **Navigation 3 & Hilt assisted ViewModels**:
    -   Implement `TopNavKey` for top-level tabs (bottom nav shown, tab highlighted), `NavigationSuiteNavKey` for secondary screens that keep bottom nav visible with no tab highlighted (e.g., `AccountBlotterNavKey`, `BudgetBlotterNavKey`), and plain `NavKey` for full-screen flows/editors that hide bottom nav (e.g., `AccountEditNavKey`, `TransactionEditNavKey`, `BudgetEditNavKey`, `*TotalsNavKey`).
    -   For parameterized destinations, use `@HiltViewModel(assistedFactory = ...)` instantiated via `hiltViewModel<Vm, Vm.Factory> { it.create(...) }` inside the feature's `*EntryProvider.kt`.
-   **Room 3 patterns**:
    -   Run multi-DAO write transactions with `database.useWriterConnection { it.immediateTransaction { ... } }` (Room 3 replaces Room 2's `withTransaction`).
    -   For entity editors, prefer explicit column-targeted `UPDATE` queries (like `AccountDao.updateEditableFields`) over `@Update` on full entities so calculated/metadata columns (`totalAmount`, `lastTransactionDatetime`, `isActive`, legacy columns) are never overwritten.
    -   Never pass an empty collection to SQL `IN (:ids)` in a `@Query`; guard it with a boolean parameter (`:hasFilter = 0 OR col IN (:ids)`) and a non-empty sentinel list, and chunk large `IN (:ids)` lists (e.g. `SQLITE_BIND_CHUNK_SIZE = 500`).
-   **Formatting & verification**: Run the Android Studio formatter (`Code -> Reformat Code`) and verify with Gradle before committing. Note: run compilation tasks (`./gradlew :app:assembleDebug :app:compileDebugAndroidTestKotlin`) and test/lint tasks (`./gradlew :app:testDebugUnitTest :app:lintDebug`) in separate invocations to avoid intermittent KSP/Lint races in `lintAnalyzeDebugAndroidTest`.


## Libraries and tools used
-   [**Kotlin**](https://kotlinlang.org/) for Android code and build scripts
-   [**Jetpack Compose**](https://developer.android.com/compose) and [**Navigation 3**](https://developer.android.com/guide/navigation/navigation-3) for Android UI
-   [**Room 3**](https://developer.android.com/training/data-storage/room) as the database abstraction layer
-   [**Hilt**](https://developer.android.com/training/dependency-injection/hilt-android) for dependency injection
-   [**Retrofit**](https://square.github.io/retrofit/) + [**kotlinx.serialization**](https://github.com/Kotlin/kotlinx.serialization) for REST API access and JSON serialization

Prefer libraries already available in Android, the Kotlin standard library, or third-party 
libraries we already depend on as seen in [`libs.versions.toml`](./gradle/libs.versions.toml).
