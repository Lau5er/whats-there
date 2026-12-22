package de.lau5er.whatsthere.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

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
        SyncMetaEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun householdDao(): HouseholdDao
    abstract fun shoppingListDao(): ShoppingListDao
    abstract fun shoppingListItemDao(): ShoppingListItemDao
    abstract fun pantryItemDao(): PantryItemDao
    abstract fun storeDao(): StoreDao
    abstract fun checkoffEventDao(): CheckoffEventDao
    abstract fun syncDao(): SyncDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "whatsthere.db")
                    // The server holds the data; the cursor lives in this DB, so a reset means a full re-sync.
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
