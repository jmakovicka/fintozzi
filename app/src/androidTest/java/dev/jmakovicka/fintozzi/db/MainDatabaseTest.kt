package dev.jmakovicka.fintozzi.db

import dev.jmakovicka.fintozzi.db.MainDatabase

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainDatabaseTest {
    @Test
    fun createDatabase() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext

        MainDatabase.build(appContext)
    }
}