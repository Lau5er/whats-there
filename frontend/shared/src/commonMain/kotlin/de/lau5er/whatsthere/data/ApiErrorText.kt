package de.lau5er.whatsthere.data

import de.lau5er.whatsthere.resources.Res
import de.lau5er.whatsthere.resources.err_barcode_invalid
import de.lau5er.whatsthere.resources.err_cannot_change_own_role
import de.lau5er.whatsthere.resources.err_cannot_delete_self
import de.lau5er.whatsthere.resources.err_current_password_wrong
import de.lau5er.whatsthere.resources.err_invite_invalid
import de.lau5er.whatsthere.resources.err_list_not_shared
import de.lau5er.whatsthere.resources.err_unknown_household
import de.lau5er.whatsthere.resources.err_username_taken
import de.lau5er.whatsthere.resources.password_rules
import de.lau5er.whatsthere.resources.username_rules
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

// The server's error codes (ErrorResponse.code in openapi.yaml) in the app's language; null for a code
// this app version does not know yet (then the server's English title is shown).
suspend fun apiErrorText(code: String?): String? = apiErrorTexts[code]?.let { getString(it) }

private val apiErrorTexts: Map<String, StringResource> = mapOf(
    "username_invalid" to Res.string.username_rules,
    "password_invalid" to Res.string.password_rules,
    "username_taken" to Res.string.err_username_taken,
    "invite_invalid" to Res.string.err_invite_invalid,
    "current_password_wrong" to Res.string.err_current_password_wrong,
    "cannot_delete_self" to Res.string.err_cannot_delete_self,
    "cannot_change_own_role" to Res.string.err_cannot_change_own_role,
    "unknown_household" to Res.string.err_unknown_household,
    "list_not_shared" to Res.string.err_list_not_shared,
    "barcode_invalid" to Res.string.err_barcode_invalid
)
