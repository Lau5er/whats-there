package de.lau5er.whatsthere.data.local

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import de.lau5er.whatsthere.appContext

actual fun databaseBuilder(): RoomDatabase.Builder<AppDatabase> =
    Room.databaseBuilder<AppDatabase>(appContext, appContext.getDatabasePath("whatsthere.db").absolutePath)
        .setDriver(AndroidSQLiteDriver())
