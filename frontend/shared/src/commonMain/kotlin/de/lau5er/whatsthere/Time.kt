package de.lau5er.whatsthere

import kotlin.time.Clock

fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()

// The Android app can talk to any server; the web app always uses the server it was loaded from.
expect val canChangeServer: Boolean
