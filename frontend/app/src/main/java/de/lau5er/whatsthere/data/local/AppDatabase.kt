package de.lau5er.whatsthere.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ShoppingListItemEntity::class,
        PantryItemEntity::class,
        StoreChainEntity::class,
        StoreLocationEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun shoppingListItemDao(): ShoppingListItemDao
    abstract fun pantryItemDao(): PantryItemDao
    abstract fun storeDao(): StoreDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = Migration(1, 2) { database ->
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS store_chains (
                    id TEXT NOT NULL PRIMARY KEY,
                    name TEXT NOT NULL,
                    brandColor TEXT,
                    logoUrl TEXT,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL,
                    deletedAt INTEGER,
                    version INTEGER NOT NULL,
                    isSynced INTEGER NOT NULL
                )
                """.trimIndent()
            )
            database.execSQL(
                """
                CREATE TABLE IF NOT EXISTS store_locations (
                    id TEXT NOT NULL PRIMARY KEY,
                    storeId TEXT NOT NULL,
                    name TEXT NOT NULL,
                    latitude REAL NOT NULL,
                    longitude REAL NOT NULL,
                    radiusMeters INTEGER NOT NULL,
                    updatedAt INTEGER NOT NULL,
                    isDeleted INTEGER NOT NULL,
                    deletedAt INTEGER,
                    version INTEGER NOT NULL,
                    isSynced INTEGER NOT NULL
                )
                """.trimIndent()
            )
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "whatsthere.db"
                ).addMigrations(MIGRATION_1_2).build().also { INSTANCE = it }
            }
        }
    }
}
