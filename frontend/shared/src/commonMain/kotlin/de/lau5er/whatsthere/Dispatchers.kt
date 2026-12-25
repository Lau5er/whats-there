package de.lau5er.whatsthere

import kotlinx.coroutines.CoroutineDispatcher

// For database and network work: ioDispatcher on Android; the browser has a single thread, so Default there.
expect val ioDispatcher: CoroutineDispatcher
