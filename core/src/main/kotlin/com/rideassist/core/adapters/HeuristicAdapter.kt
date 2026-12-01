package com.rideassist.core.adapters

import com.rideassist.core.OfferTextParser
import com.rideassist.core.ParsedOffer
import com.rideassist.core.UiNode

/**
 * Text-pattern adapter: finds every "accept" button by its label, climbs to the smallest ancestor
 * that also contains a money amount (the card), and parses the card's text lines.
 *
 * It works with no knowledge of the app's resource ids, which makes it a sane starting point, but
 * it is only a starting point: tighten it per app with [cardRootIds] / [acceptIds] once real dumps
 * show which ids exist.
 */
open class HeuristicAdapter(
    final override val appId: String,
    final override val displayName: String,
    final override val packageName: String,
    final override val verified: Boolean,
    /** Case-insensitive; matched against text and contentDescription of clickable-ish nodes. */
    private val acceptLabels: List<String> = listOf("accept", "قبول", "قبول کریں"),
    /** If set, a node with one of these view ids is treated as an accept button (stronger than labels). */
    private val acceptIds: List<String> = emptyList(),
    /** If set, the card is the nearest ancestor whose view id ends with one of these. */
    private val cardRootIds: List<String> = emptyList(),
    /** Lines that are noise and must never feed rules (e.g. the accept label itself). */
    private val maxCardAscend: Int = 6,
) : RideAppAdapter {

    override fun findOffers(root: UiNode): List<FoundOffer> {
        val buttons = root.walk().filter(::isAcceptButton).toList()
        val seenCards = mutableSetOf<UiNode>()
        val out = mutableListOf<FoundOffer>()
        for (button in buttons) {
            val card = findCard(button) ?: continue
            if (!seenCards.add(card)) continue // two matching nodes inside one card
            out += FoundOffer(parse(card, button), OfferStage.DETAIL_ACCEPT, button)
        }
        return out
    }

    private fun isAcceptButton(n: UiNode): Boolean {
        if (acceptIds.isNotEmpty() && n.viewId != null && acceptIds.any { n.viewId.endsWith(it) }) return true
        // Exact (whole-label) match so "Accepted" or "Accept terms" lines are not mistaken for the button.
        return n.ownLabels().any { label -> acceptLabels.any { label.equals(it, ignoreCase = true) } }
    }

    private fun findCard(button: UiNode): UiNode? {
        if (cardRootIds.isNotEmpty()) {
            button.ancestors().firstOrNull { a -> a.viewId != null && cardRootIds.any { a.viewId.endsWith(it) } }
                ?.let { return it }
        }
        // Climb to the smallest ancestor that contains a money amount, and no further than maxCardAscend.
        var node: UiNode? = button.parent
        var steps = 0
        while (node != null && steps < maxCardAscend) {
            if (OfferTextParser.moneyAmounts(allText(node).joinToString(" ")).isNotEmpty()) return node
            node = node.parent
            steps++
        }
        return null
    }

    private fun allText(card: UiNode): List<String> =
        card.walk().flatMap { it.ownLabels().asSequence() }.distinct().toList()

    private fun parse(card: UiNode, button: UiNode): ParsedOffer {
        val lines = allText(card).filter { line -> button.ownLabels().none { it.equals(line, ignoreCase = true) } }
        val joined = lines.joinToString(" ")
        val money = OfferTextParser.moneyAmounts(joined)
        val dist = OfferTextParser.distancesKm(joined)
        return ParsedOffer(
            appId = appId,
            // The largest amount on the card is the offered fare (smaller ones are usually fees / tips).
            fare = money.maxOrNull(),
            // Convention: first distance = pickup, second = trip. Per-app adapters override via `refine`.
            pickupDistanceKm = dist.getOrNull(0),
            tripDistanceKm = dist.getOrNull(1),
            rating = OfferTextParser.rating(joined),
            textLines = lines,
        )
    }
}
