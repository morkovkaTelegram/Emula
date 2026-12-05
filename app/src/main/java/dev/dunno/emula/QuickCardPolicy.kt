package dev.dunno.emula

/** Resolve stable record IDs, never a UID/name copied into an old launcher item. */
internal object QuickCardPolicy {
    @JvmStatic
    fun find(cards: List<SavedCard>, id: String?): SavedCard? =
        cards.firstOrNull { it.id == id }

    @JvmStatic
    fun tileCard(cards: List<SavedCard>, activeId: String?, lastId: String?): SavedCard? =
        find(cards, lastId) ?: find(cards, activeId)

    @JvmStatic
    fun deactivate(card: SavedCard, activeId: String?): Boolean = card.id == activeId

    /**
     * Next card for a Quick Settings tap, like Private DNS QS:
     * Off → first → … → last → Off.
     *
     * @return the next card to activate, or null to restore standard NFC.
     */
    @JvmStatic
    fun cycleNext(cards: List<SavedCard>, activeId: String?): SavedCard? {
        if (cards.isEmpty()) return null
        if (activeId == null) return cards[0]
        val idx = cards.indexOfFirst { it.id == activeId }
        if (idx < 0) return cards[0]
        return if (idx + 1 < cards.size) cards[idx + 1] else null
    }
}
