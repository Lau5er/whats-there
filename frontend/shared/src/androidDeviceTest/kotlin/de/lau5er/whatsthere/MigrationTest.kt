package de.lau5er.whatsthere

import java.io.File
import org.junit.Before
import androidx.room3.testing.MigrationTestHelper
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.MIGRATIONS
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// App updates must keep local data, above all changes still waiting in the outbox.
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val helper = MigrationTestHelper(
        instrumentation = instrumentation,
        file = instrumentation.targetContext.getDatabasePath(DB),
        driver = AndroidSQLiteDriver(),
        databaseClass = AppDatabase::class
    )

    // A run that was cut short leaves its database behind; the helper must start from nothing.
    @Before
    fun deleteOldDatabase() {
        val file = instrumentation.targetContext.getDatabasePath(DB)
        listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }

    @Test
    fun migratesFrom7ToLatestKeepingUnsyncedChanges() = runBlocking {
        helper.createDatabase(7).apply {
            execSQL("INSERT INTO pending_ops (opId, type, entityId, json) VALUES ('op-1', 'pantry', 'p-1', '{\"quantityDelta\":-1}')")
            execSQL(
                "INSERT INTO pantry_items (id, householdId, customName, quantity, isDeleted, updatedAt) " +
                    "VALUES ('p-1', 'h-1', 'Milk', 2, 0, 0)"
            )
            close()
        }

        // Also checks the result matches the schema Room expects for the latest version.
        val db = helper.runMigrationsAndValidate(LATEST, MIGRATIONS.toList())

        db.prepare("SELECT opId, json FROM pending_ops").use {
            it.step()
            assertEquals("op-1", it.getText(0))
            assertEquals("{\"quantityDelta\":-1}", it.getText(1))
        }
        db.prepare("SELECT customName, quantity, location, groupName FROM pantry_items").use {
            it.step()
            assertEquals("Milk", it.getText(0))
            assertEquals(2L, it.getLong(1))
            assertEquals(true, it.isNull(2))
            assertEquals(true, it.isNull(3))
        }
        db.close()
    }

    private companion object {
        const val DB = "migration-test"
        const val LATEST = 10
    }
}
