package de.lau5er.whatsthere.data.local

import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [
        HouseholdEntity::class,
        HouseholdMemberEntity::class,
        ShoppingListEntity::class,
        ShoppingListItemEntity::class,
        PantryItemEntity::class,
        StoreChainEntity::class,
        StoreLocationEntity::class,
        CheckoffEventEntity::class,
        PendingOpEntity::class,
        SyncMetaEntity::class,
        ProductCacheEntity::class
    ],
    version = 10,
    exportSchema = true
)
@ConstructedBy(AppDatabaseConstructor::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun householdDao(): HouseholdDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun shoppingListItemDao(): ShoppingListItemDao
    abstract fun pantryItemDao(): PantryItemDao
    abstract fun storeDao(): StoreDao
    abstract fun checkoffEventDao(): CheckoffEventDao
    abstract fun syncDao(): SyncDao
    abstract fun productCacheDao(): ProductCacheDao

    // Deletes the synced and pending data, e.g. when another account signs in.
    abstract fun maintenanceDao(): MaintenanceDao

    companion object {
        // Schemas from before the first release: nothing worth migrating.
        private val PRE_RELEASE_VERSIONS = intArrayOf(1, 2, 3, 4, 5, 6)

        fun create(): AppDatabase = databaseBuilder()
            // From version 7 on, updates migrate: the outbox may hold changes not yet synced.
            .addMigrations(*MIGRATIONS)
            // Development versions before 7 had no migrations; they re-sync from the server.
            .fallbackToDestructiveMigrationFrom(true, *PRE_RELEASE_VERSIONS)
            .build()
    }
}

// Android: a file in the app's database folder; browser: SQLite in a web worker on OPFS.
expect fun databaseBuilder(): RoomDatabase.Builder<AppDatabase>

@Suppress("KotlinNoActualForExpect")
expect object AppDatabaseConstructor : RoomDatabaseConstructor<AppDatabase> {
    override fun initialize(): AppDatabase
}

// One per schema change; tested in androidTest/MigrationTest against app/schemas.
val MIGRATION_7_8 = object : Migration(7, 8) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE pantry_items ADD COLUMN location TEXT")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `product_cache` (`barcode` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                "`fetchedAt` INTEGER NOT NULL, `viewedAt` INTEGER NOT NULL, PRIMARY KEY(`barcode`))"
        )
    }
}

// Nothing changed; moving from Room 2 to Room 3 goes through a migration so Room checks the schema
// itself instead of comparing identity hashes.
val MIGRATION_8_9 = object : Migration(8, 9) {
    override suspend fun migrate(connection: SQLiteConnection) = Unit
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override suspend fun migrate(connection: SQLiteConnection) =
        connection.execSQL("ALTER TABLE pantry_items ADD COLUMN groupName TEXT")
}

val MIGRATIONS = arrayOf(MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
