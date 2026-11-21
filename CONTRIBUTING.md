# Fintozzi Contributor Guide

This project aims at rewriting of [Financisto](https://github.com/dsolonenko/financisto) personal
finance tracker to Android of today.

This file contains the main points for new contributors and AI assistants

## Repository Overview
-   **Porting Reference Guide**: [`doc/financisto-porting-guide.md`](./doc/financisto-porting-guide.md) documents the original Financisto architecture, UI screens, control flow, backup import compatibility rules, and bookkeeping invariants, with links into the sibling `../financisto` checkout. **Consult this guide before porting or designing any screen or feature.**
-   **Source Code**: `app/src/main/` contains the primary application source code, organized by feature or layer.
-   **Unit Tests**: `app/src/test/` contains unit tests that run on the local JVM. These are for testing logic that doesn't require an Android device, such as ViewModels or utility functions.
-   **Android Tests**: `app/src/androidTest/` contains instrumented tests that run on an Android device or emulator. Use these for testing UI with Compose or database interactions with Room.
-   **AI Conversation History**: `doc/ai` archives conversations with AI assistants for reference on project decisions and code generation. This is for historical context and is not part of the main application.


## Code Style

To maintain consistency, we adhere to the official Kotlin and Android coding conventions.

-   Please follow the [official Kotlin style guide](https://kotlinlang.org/docs/coding-conventions.html).
-   Adhere to the best practices recommended for [Jetpack Compose](https://developer.android.com/jetpack/compose/documentation#best-practices).
-   Run the Android Studio formatter (`Code -> Reformat Code`) on your changed files before committing.


## Libraries and tools used
-   [**Kotlin**](https://kotlinlang.org/) for Android code and build scripts
-   [**Jetpack Compose**](https://developer.android.com/compose) for Android UI
-   [**Room**](https://developer.android.com/training/data-storage/room) as the database abstraction layer
-   [**Retrofit**](https://square.github.io/retrofit/) for REST API access 

Prefer libraries already available in Android, the Kotlin standard library, or third-party 
libraries we already depend on as seen in [`libs.versions.toml`](./gradle/libs.versions.toml).