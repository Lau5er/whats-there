package de.lau5er.whatsthere.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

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
    version = 8,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun householdDao(): HouseholdDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun shoppingListItemDao(): ShoppingListItemDao
    abstract fun pantryItemDao(): PantryItemDao
    abstract fun storeDao(): StoreDao
    abstract fun checkoffEventDao(): CheckoffEventDao
    abstract fun syncDao(): SyncDao
    abstract fun productCacheDao(): ProductCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "whatsthere.db")
                    // From version 7 on, updates migrate: the outbox may hold changes not yet synced.
                    .addMigrations(*MIGRATIONS)
                    // Development versions before 7 had no migrations; they re-sync from the server.
                    .fallbackToDestructiveMigrationFrom(true, 1, 2, 3, 4, 5, 6)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}

// One per schema change; tested in androidTest/MigrationTest against app/schemas.
val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pantry_items ADD COLUMN location TEXT")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `product_cache` (`barcode` TEXT NOT NULL, `json` TEXT NOT NULL, " +
                "`fetchedAt` INTEGER NOT NULL, `viewedAt` INTEGER NOT NULL, PRIMARY KEY(`barcode`))"
        )
    }
}

val MIGRATIONS = arrayOf(MIGRATION_7_8)
