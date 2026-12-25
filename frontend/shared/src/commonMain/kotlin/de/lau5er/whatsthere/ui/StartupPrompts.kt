package de.lau5er.whatsthere.ui

// At most one question per app start (notifications, updates, store alerts): otherwise the first launch
// piles several dialogs on top of each other. The others wait for a later start; a prompt that is not
// due (already answered, nothing to ask) never takes the turn.
object StartupPrompts {
    private var owner: String? = null

    // True for the prompt that asks this time; call it last, once everything else says "ask".
    fun mayAsk(key: String): Boolean {
        if (owner == null) owner = key
        return owner == key
    }
}
