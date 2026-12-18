package com.example.v6

/**
 * Keeps ULTRON's replies honest about what really happened, so the Boss can rely on "done".
 * No Android imports, so it is unit tested.
 */
object AgentGuard {
    /** How many tool rounds one request may use before ULTRON says plainly that it stopped. */
    const val MAX_STEPS = 12

    /** Tool names whose result began with ERROR, from action lines like "open_app → ERROR: ...". */
    fun failedTools(actions: List<String>): List<String> =
        actions.filter { it.contains("→ ERROR:") }.map { it.substringBefore(" →").trim() }.distinct()

    /** A line to add to the reply when some steps failed, or null when all went well. */
    fun failureNote(actions: List<String>): String? {
        val failed = failedTools(actions)
        if (failed.isEmpty()) return null
        return "Boss, ye step fail hue: ${failed.joinToString(", ")}. Inhe dobara try kar sakta hoon."
    }

    /** Said when the step limit was reached, instead of a false "done". */
    fun limitMessage(actions: List<String>): String {
        if (actions.isEmpty()) return "Boss, main is request ko poora nahi kar paya. Dobara bolenge?"
        val last = actions.takeLast(3).joinToString(", ") { it.substringBefore(" →").trim() }
        return "Boss, kaam bada tha aur main ${actions.size} step par ruk gaya, isliye pakka nahi keh sakta ki poora hua. " +
            "Ab tak: $last. \"Resume task\" bolo, main bacha hua kaam wahin se karunga."
    }
}
