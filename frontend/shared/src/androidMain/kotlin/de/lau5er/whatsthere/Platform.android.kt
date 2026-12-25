package de.lau5er.whatsthere

import android.content.Context
import de.lau5er.whatsthere.data.AppContainer

// Set before anything touches AppContainer (activity, sync worker, broadcast receivers).
lateinit var appContext: Context
    private set

fun AppContainer.Companion.get(context: Context): AppContainer {
    if (!::appContext.isInitialized) appContext = context.applicationContext
    return instance
}
actual val canChangeServer: Boolean = true
