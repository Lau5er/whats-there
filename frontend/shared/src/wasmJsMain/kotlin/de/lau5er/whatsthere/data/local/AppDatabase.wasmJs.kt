package de.lau5er.whatsthere.data.local

import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import org.w3c.dom.Worker

actual fun databaseBuilder(): RoomDatabase.Builder<AppDatabase> =
    Room.databaseBuilder<AppDatabase>("whatsthere.db").setDriver(WebWorkerSQLiteDriver(sqliteWorker()))

private fun sqliteWorker(): Worker =
    js("""new Worker(new URL("@whatsthere/web/worker.js", import.meta.url))""")
