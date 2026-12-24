package io.github.sevgjan.interpreter

/** Who spoke: the phone's owner on the bottom half, or the person opposite on the top half. */
enum class Side { ME, THEM }

/** One exchange: what was heard and its translation. Kept in memory only, for this conversation. */
data class Turn(val side: Side, val heard: String, val translated: String)

/** What a half of the screen is doing right now. */
sealed interface Status {
    data object Idle : Status
    data object Listening : Status
    data object Working : Status
    data class Failed(val message: String) : Status
}

object Conversation {
    /** The newest [keep] turns, newest last: enough to scroll back through, never a history. */
    fun add(turns: List<Turn>, turn: Turn, keep: Int = 20): List<Turn> = (turns + turn).takeLast(keep)

    /** The text each half shows for [turn]: the speaker sees what they said, the listener sees the translation. */
    fun textFor(viewer: Side, turn: Turn): String = if (turn.side == viewer) turn.heard else turn.translated

    /** Errors about the key, credit or connection are worth a line; "nothing to transcribe" and the like are not. */
    fun worthShowing(message: String?): Boolean {
        val m = message.orEmpty().lowercase()
        return listOf("key", "credit", "quota", "connection", "busy").any { it in m }
    }
}
