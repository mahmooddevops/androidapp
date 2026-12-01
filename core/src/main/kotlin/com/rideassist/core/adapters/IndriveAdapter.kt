package com.rideassist.core.adapters

import com.rideassist.core.OfferTextParser
import com.rideassist.core.ParsedOffer
import com.rideassist.core.UiNode

/**
 * inDrive driver app, written from real uiautomator dumps of version 5.186.0 (Lahore, English UI).
 *
 * Two screens, two stages:
 *  - FEED (`orders_main_recyclerview_orders`): each offer is an `item_order_container`. There is NO
 *    accept button here. Tapping the card opens the details screen  -> [OfferStage.LIST_OPEN].
 *  - DETAILS (bottom sheet): `order_button_accept_price_stage_0`, label "Accept for Rs420"
 *    -> [OfferStage.DETAIL_ACCEPT]. Only that exact button is ever tapped; the counter-bid buttons
 *    (`bid_btn_price_highlighted`) and "Close" are never touched.
 *
 * Safety checks: the fare on the Accept button must equal the fare shown on the screen, otherwise
 * the offer carries a warning and the rule engine skips it.
 *
 * What the screen does NOT show: the trip length. The single "~2,8 km" is read as the distance from
 * the driver to the pickup ([DISTANCE_IS_PICKUP]); fare-per-km and trip-distance rules therefore
 * cannot be evaluated for inDrive and skip every offer if you set them.
 *
 * View ids are what an app update is most likely to break. If an update stops matching, re-capture a
 * dump and adjust the constants below.
 */
class IndriveAdapter(override val packageName: String = PACKAGE) : RideAppAdapter {
    override val appId = APP_ID
    override val displayName = "inDrive"
    override val verified = VERIFIED
    override val notes =
        "inDrive shows only one distance per offer (read as distance to pickup), so \"min fare per km\" and " +
            "\"trip distance\" rules can't be checked and will skip every offer. Use fare, pickup distance, " +
            "rating and the pickup/destination address words instead."

    override fun findOffers(root: UiNode): List<FoundOffer> {
        val accept = root.find(ID_ACCEPT)
        if (accept != null) return listOfNotNull(parseDetails(root, accept))
        return root.walk().filter { it.hasId(ID_CARD) }.mapNotNull { parseCard(it) }.toList()
    }

    private fun parseCard(card: UiNode): FoundOffer? {
        val fare = money(card.textOf(ID_PRICE))
        val from = card.textOf(ID_CARD_FROM)
        // A banner row, or a card scrolled mostly out of view: not something to act on.
        if (fare == null || from == null) return null
        val to = card.textOf(ID_CARD_TO)
        val distance = km(card.textOf(ID_DISTANCE))
        val offer = ParsedOffer(
            appId = APP_ID,
            fare = fare,
            pickupDistanceKm = if (DISTANCE_IS_PICKUP) distance else null,
            tripDistanceKm = if (DISTANCE_IS_PICKUP) null else distance,
            rating = rating(card.textOf(ID_RATING)),
            textLines = listOfNotNull(from, to) + labels(card, ID_CARD_LABELS),
            pickupText = from,
            destinationText = to,
        )
        return FoundOffer(offer, OfferStage.LIST_OPEN, card)
    }

    private fun parseDetails(root: UiNode, accept: UiNode): FoundOffer? {
        val shownFare = money(root.textOf(ID_PRICE))
        val buttonFare = money(accept.text)
        val warning = when {
            buttonFare == null -> "Accept button has no readable price (label: '${accept.text}')"
            shownFare != null && shownFare != buttonFare ->
                "Accept button says Rs${fmt(buttonFare)} but the offer shows Rs${fmt(shownFare)}"
            else -> null
        }
        val pickup = root.textOf(ID_DETAIL_PICKUP)
        val dest = root.textOf(ID_DETAIL_DESTINATION)
        val distance = km(root.textOf(ID_DISTANCE))
        val offer = ParsedOffer(
            appId = APP_ID,
            fare = shownFare ?: buttonFare,
            pickupDistanceKm = if (DISTANCE_IS_PICKUP) distance else null,
            tripDistanceKm = if (DISTANCE_IS_PICKUP) null else distance,
            rating = rating(root.textOf(ID_RATING)),
            textLines = listOfNotNull(pickup, dest) + labels(root, ID_DETAIL_LABELS),
            pickupText = pickup,
            destinationText = dest,
            warning = warning,
        )
        return FoundOffer(offer, OfferStage.DETAIL_ACCEPT, accept)
    }

    // ---- helpers --------------------------------------------------------------------------

    private fun UiNode.hasId(name: String) = viewId?.endsWith(":id/$name") == true
    private fun UiNode.find(name: String): UiNode? = walk().firstOrNull { it.hasId(name) }
    private fun UiNode.textOf(name: String): String? = find(name)?.text?.trim()?.takeIf { it.isNotEmpty() }

    private fun labels(scope: UiNode, containerId: String): List<String> =
        scope.find(containerId)?.walk()?.mapNotNull { it.text?.trim()?.takeIf { t -> t.isNotEmpty() } }?.toList().orEmpty()

    private fun money(t: String?): Double? = t?.let { OfferTextParser.moneyAmounts(it).firstOrNull() }
    private fun km(t: String?): Double? = t?.let { OfferTextParser.distancesKm(it).firstOrNull() }
    private fun rating(t: String?): Double? = t?.trim()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it in 1.0..5.0 }
    private fun fmt(d: Double) = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()

    companion object {
        const val APP_ID = "indrive"
        const val PACKAGE = "sinet.startup.inDriver"

        /** Parsed against real dumps of inDrive 5.186.0 (see fixtures/indrive and IndriveAdapterTest). */
        const val VERIFIED = true

        /**
         * The one "~X km" on the card is the driver->pickup distance (inferred: a Township pickup and a
         * Thokar Niaz Baig destination are far more than the 1.2 km shown, so it can't be the trip).
         * Flip to false if you find it is the trip length instead.
         */
        const val DISTANCE_IS_PICKUP = true

        // feed
        private const val ID_CARD = "item_order_container"
        private const val ID_CARD_FROM = "order_info_textview_from_address"
        private const val ID_CARD_TO = "order_info_textview_to_addresses"
        private const val ID_CARD_LABELS = "order_info_flexbox_description"

        // details
        private const val ID_ACCEPT = "order_button_accept_price_stage_0"
        private const val ID_DETAIL_PICKUP = "info_textview_pickup"
        private const val ID_DETAIL_DESTINATION = "info_textview_destination"
        private const val ID_DETAIL_LABELS = "info_container_labels"

        // both
        private const val ID_PRICE = "info_textview_stage_price_view"
        private const val ID_DISTANCE = "order_info_stage_textview_distance"
        private const val ID_RATING = "driver_common_textview_rating"
    }
}
