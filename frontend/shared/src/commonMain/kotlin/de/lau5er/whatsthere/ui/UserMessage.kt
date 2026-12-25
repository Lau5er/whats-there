package de.lau5er.whatsthere.ui

import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.err_no_connection
import de.lau5er.whatsthere.resources.try_again_later
import kotlinx.io.IOException
import org.jetbrains.compose.resources.getString

// What to tell the user about a failure: no network in their language, not a stack-trace text like
// "Unable to resolve host"; otherwise the server's explanation (or "please try again").
suspend fun Throwable.userMessage(): String = when {
    this is IOException || cause is IOException -> getString(Res.string.err_no_connection)
    message.isNullOrBlank() -> getString(Res.string.try_again_later)
    else -> message!!
}
