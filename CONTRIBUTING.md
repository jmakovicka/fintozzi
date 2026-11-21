# Fintozzi Contributor Guide

This project aims at rewriting of [Financisto](https://github.com/dsolonenko/financisto) personal
finance tracker to Android of today.

This file contains the main points for new contributors and AI assistants

## Repository Overview
-   **Porting Reference Guide**: [`doc/financisto-porting-guide.md`](./doc/financisto-porting-guide.md) documents the original Financisto architecture, UI screens, control flow, backup import compatibility rules, and bookkeeping invariants, with links into the sibling `../financisto` checkout. **Consult this guide before porting or designing any screen or feature.**
-   **Source Code**: `app/src/main/java/dev/jmakovicka/fintozzi/` contains the primary application source code, organized by layer and feature:
    -   `db/` — Room 3 database, entities, DAOs (`suspend` and `Flow`), and type converters.
    -   `data/repository/` — Repositories encapsulating multi-DAO orchestration, rate caching, and business logic.
    -   `ui/navigation/` — Navigation 3 `NavigationState`, `Navigator`, and `TopNavKey`/`AppDestination` definitions.
    -   `ui/<feature>/api/` and `ui/<feature>/impl/` — Public `@Serializable` navigation keys (`api`) and `internal` Compose screens, ViewModels, and Hilt entry-provider bindings (`impl`).
-   **Unit Tests**: `app/src/test/` contains JUnit Jupiter unit tests that run on the local JVM (`./gradlew testDebugUnitTest`). These cover logic that doesn't require an Android device, such as navigation, serialization, converters, and ViewModels.
-   **Android Tests**: `app/src/androidTest/` contains instrumented tests that run on an Android device or emulator (`./gradlew connectedDebugAndroidTest`). Use these for Room database integration tests and Compose UI tests.
-   **AI Conversation History**: `doc/ai` archives conversations with AI assistants for reference on project decisions and code generation. This is for historical context and is not part of the main application.


## Code Style

To maintain consistency, we adhere to the official Kotlin and Android coding conventions (enforced via [`.editorconfig`](./.editorconfig)):

-   Please follow the [official Kotlin style guide](https://kotlinlang.org/docs/coding-conventions.html).
-   Adhere to the best practices recommended for [Jetpack Compose](https://developer.android.com/jetpack/compose/documentation#best-practices).
-   Keep user-facing strings in `app/src/main/res/values/strings.xml` rather than hardcoding them in Compose UI.
-   **Monetary scale & precision**: Never hardcode the maximum decimal digits (`2`), minor-unit multiplier (`100`), or fixed-precision placeholders (such as `"0.00"`). Always use the single source of truth in `Currency`'s companion object (`Currency.MAX_DECIMALS`, `Currency.MINOR_UNIT_MULTIPLIER`, `Currency.clampDecimals(...)`) and `MoneyFormatter` for formatting and parsing amounts.
-   Run the Android Studio formatter (`Code -> Reformat Code`) and `./gradlew testDebugUnitTest lintDebug` on your changes before committing.


## Libraries and tools used
-   [**Kotlin**](https://kotlinlang.org/) for Android code and build scripts
-   [**Jetpack Compose**](https://developer.android.com/compose) and [**Navigation 3**](https://developer.android.com/guide/navigation/navigation-3) for Android UI
-   [**Room 3**](https://developer.android.com/training/data-storage/room) as the database abstraction layer
-   [**Hilt**](https://developer.android.com/training/dependency-injection/hilt-android) for dependency injection
-   [**Retrofit**](https://square.github.io/retrofit/) + [**kotlinx.serialization**](https://github.com/Kotlin/kotlinx.serialization) for REST API access and JSON serialization

Prefer libraries already available in Android, the Kotlin standard library, or third-party 
libraries we already depend on as seen in [`libs.versions.toml`](./gradle/libs.versions.toml).
