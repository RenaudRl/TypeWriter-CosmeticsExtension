package btcrenaud.cosmetics.attach

/** One attached category that wants to be drawn for a player: its [cost] is the number of entities it needs. */
internal data class AttachRequest(val categoryKey: String, val priority: Int, val cost: Int)

/** The categories drawn and, in service order, the ones left out. */
internal data class AttachServed(val granted: Set<String>, val refused: List<String>)

/** the cap of attached entities per player. */
internal object AttachBudget {
    /**
     * Serves [requests] by increasing priority (the key breaks a tie, so the answer is stable from one tick to the next)
     * and draws each one that still fits under [max]. One that does not fit is left out and the following ones are
     * still tried: a cheap category is not starved by a dear one that can never fit. [max] is kept inside 1 to 32.
     */
    fun serve(requests: List<AttachRequest>, max: Int): AttachServed {
        val cap = max.coerceIn(AttachBounds.MAX_ATTACHED_ENTITIES)
        var used = 0
        val granted = mutableSetOf<String>()
        val refused = mutableListOf<String>()
        requests.sortedWith(compareBy({ it.priority }, { it.categoryKey })).forEach { request ->
            if (used + request.cost <= cap) {
                used += request.cost
                granted += request.categoryKey
            } else {
                refused += request.categoryKey
            }
        }
        return AttachServed(granted, refused)
    }
}
