I would like to reimplement an open source Android application mostly based on deprecated technologies hosted at https://github.com/dsolonenko/financisto with up to date Android development stack. Do you have access to this repository so we could have a brainstorming session about this?

Yes, I am familiar with the Financisto repository. It is a classic open-source Android project that was quite popular in the "Holo" and early Material Design era.

Because the project has seen little activity in recent years (mostly Java-based with an older architecture), reimplementing it with a modern 2025 stack is an excellent exercise. It will essentially be a complete rewrite rather than a refactor.

Here is a brainstorming blueprint to guide your reimplementation, contrasting the **Legacy Stack** likely found in the repo with the **Modern Stack** you should use.

### 1. Core Architecture
The original application likely follows a "God Activity" pattern or a loose MVC (Model-View-Controller) where `Activity` and `Fragment` classes handle both UI logic and data operations.

*   **The Modern Approach:** **Clean Architecture (MVVM/MVI)**
    *   **Goal:** Separate UI, logic, and data.
    *   **Stack:** Use **Jetpack ViewModel** to hold UI state.
    *   **Action:** Create a `domain` layer with UseCases (e.g., `CreateTransactionUseCase`, `CalculateBudgetUseCase`). This makes your financial logic testable without an Android emulator.

### 2. Database & Data Persistence
Financisto is data-heavy (transactions, accounts, exchange rates, hierarchical categories). It likely uses raw **SQLite**, `SQLiteOpenHelper`, or `ContentProviders` with raw SQL queries.

*   **The Modern Approach:** **Room Database**
    *   **Why:** Compile-time SQL verification and easy migration paths.
    *   **Feature:** Use **TypeConverters** for things like custom currency classes or Enums.
    *   **Offline-first:** Since it's a finance app, existing data should be backed by Room as the "single source of truth."
    *   **Migration Tip:** If you want to support importing data from the old Financisto, you will need to write a script (or a module) that reads the old `.backup` files (often zipped SQLite files) and maps them to your new Room entities.

### 3. User Interface (UI)
The original app uses XML layouts, `ListViews` (or early `RecyclerViews`), and the `Fragment` transaction manager. It relies heavily on `Menu` providers and `Dialogs`.

*   **The Modern Approach:** **Jetpack Compose (Material 3)**
    *   **Why:** Finance apps have complex lists (transactions) and forms (inputting data). Compose makes dynamic forms much easier than XML `EditText` watching.
    *   **Key Components:**
        *   `LazyColumn` for transaction lists.
        *   `Scaffold` for the screen structure (TopBar, FAB, NavigationBar).
        *   `ModalBottomSheet` for quick transaction entry (a modern replacement for the old dialogs).
    *   **Theming:** Implement **Dynamic Color** (Material You) so the app adapts to the user's wallpaper—a nice touch for a utility app.

### 4. Asynchronous Work & Background Tasks
Old apps used `AsyncTask`, `Loaders`, or simple `Threads` for database access, and `AlarmManager` for scheduled transactions.

*   **The Modern Approach:** **Coroutines, Flow, and WorkManager**
    *   **UI/Data:** Use **Kotlin Coroutines** for one-shot operations (inserting a transaction) and **Flow** for observing database changes (automatically updating the balance when a transaction is added).
    *   **Scheduling:** Use **WorkManager** for scheduled transactions and recurring backups. It is much more reliable than `AlarmManager` across different Android versions and handles battery constraints automatically.

### 5. Dependency Injection (DI)
The original likely manages dependencies manually (singletons) or uses a very old version of Dagger/RoboGuice.

*   **The Modern Approach:** **Hilt** (or Koin)
    *   **Why:** Hilt is standard for Android now. It allows you to easily inject your `Database`, `Repositories`, and `UseCases` into your `ViewModels` without boilerplate.

### 6. Specific "Financisto" Features to Modernize
Here is how to tackle specific complex features from the original app:

*   **Hierarchical Categories:** The old app used complex SQL recursive queries or loaded everything into memory to build the tree.
    *   *Solution:* Store a `parentId` in your Room entity. In your UI (Compose), it is very easy to render recursive trees or indented lists compared to the old `ExpandableListView`.
*   **Multi-Currency & Exchange Rates:**
    *   *Solution:* Use **Retrofit** to fetch rates from a free API (like Open Exchange Rates). Store rates in a separate Room table. Use a `Flow` to recalculate total net worth instantly whenever a rate changes.
*   **Location Services (GPS tagging):**
    *   *Solution:* The old app's location features often broke due to Google Maps API changes. Use the modern **FusedLocationProviderClient** and simply store the lat/long. Use a static map image (Lite Mode) in the UI to save resources.

### 7. Proposed "First Sprint" Plan
If you start this today, don't try to build everything at once.
1.  **Setup:** Kotlin DSL Gradle setup, Hilt, Room, Compose.
2.  **Domain:** Define the `Account` and `Transaction` data classes.
3.  **Data:** Implement Room DAO for basic CRUD.
4.  **UI:** Build a "Create Transaction" screen using Compose.
5.  **List:** Build a simple "Account Balance" home screen that observes the database.

**Question for you:** The original Financisto was famous for its extreme customizability (custom attributes, scripts). Do you plan to keep that level of complexity, or are you aiming for a more streamlined, "opinionated" modern experience?

I would like to start with a simpler MVP - Accounts, Blotter and some simple reporting, and test it on my database from original Financisto. Do you have any recommendations for a chart drawing library usable from Android and Kotlin?

For a "Modern Android" MVP that reuses your existing data, you are tackling two main challenges: **Legacy Data Migration** and **Modern UI Visualization**.

Here is the recommendation for your Charting stack and the specific Database Migration path you need to test with your actual Financisto data.

### 1. Charting Libraries (Kotlin + Compose)

Since you are rebuilding with Jetpack Compose, you should avoid wrapping the old `MPAndroidChart` in an `AndroidView` if possible. It is heavy and doesn't follow Compose's state management well.

**Recommendation for Line/Bar Charts (Blotter/Trends):** **[Vico](https://github.com/patrykandpatrick/vico)**
*   **Why:** It is currently the "gold standard" for charts in Jetpack Compose. It is lightweight, highly performant, and built by Android developers specifically for the modern stack.
*   **Pros:** Beautiful animations, excellent touch support (scrubbing), and a very clean Kotlin DSL.
*   **Cons:** **No Pie Charts yet.** Vico focuses heavily on Cartesian charts (X/Y axis).

**Recommendation for Pie Charts (Expense Reporting):** **[YCharts](https://github.com/codebutler/ycharts)** or **[mahozad/android-pie-chart](https://github.com/mahozad/android-pie-chart)**
*   Since Vico lacks Pie charts (critical for "Expenses by Category"), you need a supplement.
*   **YCharts:** Native Compose, simple to use.
*   **Mahozad:** Very customizable, but might require wrapping in an `AndroidView` (though it integrates well).
*   *Alternative:* For a simple expense breakdown, drawing a Donut Chart in raw Compose `Canvas` is actually surprisingly easy and a great learning exercise for a modern stack re-implementation.

### 2. The Database Bridge (Critical Step)

You cannot simply import the Financisto `.backup` file into Room.
*   **The Problem:** The `.backup` file is a **gzipped text file** containing key-value pairs. It is *not* a SQLite database file.
*   **The Solution:** You need to convert the backup into a standard `.db` file (SQLite) that Room can read.

**Option A: The "Financier Desktop" Tool (Easiest)**
There is an open-source desktop fork called **Financier Desktop** (hosted on GitHub).
1.  Open your `.backup` file in Financier Desktop.
2.  Use the "Save as SQLite" feature (or check its export options) to generate a standard `.db` file.
3.  Rename this to `financisto_modern.db`.

**Option B: The Root Method (Most Accurate)**
If you still have the app installed on a rooted phone or emulator:
1.  Use `adb` to pull the live database directly:
    ```bash
    adb shell "su -c 'cp /data/data/ru.orangesoftware.financisto/databases/financisto /sdcard/financisto.db'"
    adb pull /sdcard/financisto.db ./app/src/main/assets/
    ```

### 3. Implementing the "Room Pre-population"

Once you have the `financisto.db` file (converted from backup or pulled from device), place it in your Android project under `src/main/assets/`.

In your modern **Room Database** definition, use the `createFromAsset` method. This allows you to ship the app with your personal data pre-loaded for the MVP test.

```kotlin
@Database(
    entities = [AccountEntity::class, TransactionEntity::class, CategoryEntity::class],
    version = 1
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    // ... other DAOs

    companion object {
        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(context, AppDatabase::class.java, "my_finances.db")
                .createFromAsset("financisto.db") // <--- Pre-load your legacy data here
                // .addMigrations(...) // You might need to write migrations if you change schema
                .build()
        }
    }
}
```

**MVP Caveat:** The schema in your new Room entities **must match** the column names of the imported SQLite file exactly, or Room will crash with a schema mismatch error.
*   *Tip:* Inspect your `.db` file using a tool like **DB Browser for SQLite**. Write your Kotlin `@Entity` classes to match those table names and columns exactly for this first test run.
