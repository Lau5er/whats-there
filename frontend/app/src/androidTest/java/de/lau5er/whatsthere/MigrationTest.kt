package de.lau5er.whatsthere

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.lau5er.whatsthere.data.local.AppDatabase
import de.lau5er.whatsthere.data.local.MIGRATIONS
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// App updates must keep local data, above all changes still waiting in the outbox.
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun migratesFrom7ToLatestKeepingUnsyncedChanges() {
        helper.createDatabase(DB, 7).apply {
            execSQL("INSERT INTO pending_ops (opId, type, entityId, json) VALUES ('op-1', 'pantry', 'p-1', '{\"quantityDelta\":-1}')")
            execSQL(
                "INSERT INTO pantry_items (id, householdId, customName, quantity, isDeleted, updatedAt) " +
                    "VALUES ('p-1', 'h-1', 'Milk', 2, 0, 0)"
            )
            close()
        }

        // Also checks the result matches the schema Room expects for the latest version.
        val db = helper.runMigrationsAndValidate(DB, LATEST, true, *MIGRATIONS)

        db.query("SELECT opId, json FROM pending_ops").use {
            it.moveToFirst()
            assertEquals("op-1", it.getString(0))
            assertEquals("{\"quantityDelta\":-1}", it.getString(1))
        }
        db.query("SELECT customName, quantity, location FROM pantry_items").use {
            it.moveToFirst()
            assertEquals("Milk", it.getString(0))
            assertEquals(2, it.getInt(1))
            assertEquals(true, it.isNull(2))
        }
    }

    private companion object {
        const val DB = "migration-test"
        const val LATEST = 8
    }
}
