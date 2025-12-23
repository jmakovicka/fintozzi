# Fintozzi Contributor Guide

This project aims at rewriting of [Financisto](https://github.com/dsolonenko/financisto) personal
finance tracker to Android of today.

This file contains the main points for new contributors and AI assistants

## Repository overview
- **Source code**: `app/src` contains the main application code.
- **Documentation**: `doc/ai` contains history of AI conversations for reference.
- **Tests**: `app/src/test/` for unit test running on the build host.
- **Android Tests**: `app/src/androidTest/` for unit test running on the device.

## Libraries and tools used
- [**Kotlin**](https://kotlinlang.org/) for Android code and build scripts
- [**Jetpack Compose**](https://developer.android.com/compose) for Android UI
- [**Room**](https://developer.android.com/training/data-storage/room) as the database abstraction
  layer
- [**Retrofit**](https://square.github.io/retrofit/) for REST API access 

Prefer libraries already available in Android, the Kotlin standard library, or third-party 
libraries we already depend on as seen in [`libs.versions.toml`](./gradle/libs.versions.toml).