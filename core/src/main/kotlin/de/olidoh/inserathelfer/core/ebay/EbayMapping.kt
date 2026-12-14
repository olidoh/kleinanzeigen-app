package de.olidoh.inserathelfer.core.ebay

import de.olidoh.inserathelfer.core.AiProvenance
import de.olidoh.inserathelfer.core.ListingDraft
import de.olidoh.inserathelfer.core.PriceType

/** Übersetzt den Anzeigenentwurf in die Felder, die eBay erwartet. */
object EbayMapping {

    /** eBay erlaubt höchstens 80 Zeichen im Titel. */
    const val MAX_TITLE_LENGTH = 80

    /** eBay-Zustandsnummern und ihre Namen in der Inventory API. */
    private val CONDITION_ENUMS = mapOf(
        "1000" to "NEW",
        "1500" to "NEW_OTHER",
        "1750" to "NEW_WITH_DEFECTS",
        "2000" to "CERTIFIED_REFURBISHED",
        "2010" to "EXCELLENT_REFURBISHED",
        "2020" to "VERY_GOOD_REFURBISHED",
        "2030" to "GOOD_REFURBISHED",
        "2500" to "SELLER_REFURBISHED",
        "2750" to "LIKE_NEW",
        "2990" to "PRE_OWNED_EXCELLENT",
        "3000" to "USED_EXCELLENT",
        "3010" to "PRE_OWNED_FAIR",
        "4000" to "USED_VERY_GOOD",
        "5000" to "USED_GOOD",
        "6000" to "USED_ACCEPTABLE",
        "7000" to "FOR_PARTS_OR_NOT_WORKING",
    )

    fun conditionEnum(id: String): String? = CONDITION_ENUMS[id]

    /** Welche eBay-Zustände (in dieser Reihenfolge) zu unseren Zuständen passen. */
    private fun preferredIds(condition: String): List<String> = when (condition.trim().lowercase()) {
        "neu" -> listOf("1000", "1500", "2750")
        "sehr gut" -> listOf("4000", "2750", "2990", "3000")
        "gut" -> listOf("5000", "3000", "2990")
        "in ordnung" -> listOf("6000", "3010", "3000")
        "defekt" -> listOf("7000")
        else -> listOf("3000")
    }

    /** Wählt aus den erlaubten Zuständen den passendsten; null, wenn die Kategorie keinen Zustand kennt. */
    fun pickCondition(condition: String, allowed: List<EbayCondition>): EbayCondition? {
        if (allowed.isEmpty()) return null
        val byId = allowed.associateBy { it.id }
        return preferredIds(condition).firstNotNullOfOrNull { byId[it] }
            ?: byId["3000"]
            ?: allowed.first()
    }

    /** Ersatz, falls eBay die erlaubten Zustände nicht liefern konnte. */
    fun fallbackConditionEnum(condition: String): String =
        CONDITION_ENUMS.getValue(preferredIds(condition).first())

    fun title(draft: ListingDraft): String = draft.title.trim().take(MAX_TITLE_LENGTH)

    /** Preis für eBay: „Zu verschenken“ gibt es dort nicht, mindestens 1 €. */
    fun price(draft: ListingDraft): Int = if (draft.priceType == PriceType.FREE) 1 else draft.priceEur.coerceAtLeast(1)

    fun bestOffer(draft: ListingDraft): Boolean = draft.priceType == PriceType.NEGOTIABLE

    /** In der Prüfansicht „Auktion“ gewählt: eBay-Angebot als Auktion mit dem Preis als Startpreis. */
    fun auction(draft: ListingDraft): Boolean = draft.priceType == PriceType.AUCTION

    /**
     * eBay zeigt die Beschreibung als HTML an; Zeilenumbrüche bleiben so erhalten. Mit [provenance] wird der
     * Text zusätzlich maschinenlesbar als KI-generiert markiert (HTML-Kommentar, Art. 50 Abs. 2 KI-VO).
     */
    fun descriptionHtml(text: String, provenance: AiProvenance? = null): String =
        text.trim()
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\r\n", "\n")
            .replace("\n", "<br>") + (provenance?.let { "\n" + it.htmlComment() } ?: "")

    internal fun inventoryItemJson(offer: EbayOffer): String {
        val item = buildMap {
            put("availability", mapOf("shipToLocationAvailability" to mapOf("quantity" to 1)))
            put("condition", offer.conditionEnum)
            // Neue Artikel dürfen bei eBay keine Zustandsbeschreibung haben.
            if (offer.conditionNote.isNotBlank() && !offer.conditionEnum.startsWith("NEW")) {
                put("conditionDescription", offer.conditionNote.take(1000))
            }
            put(
                "product",
                buildMap {
                    put("title", offer.title.take(MAX_TITLE_LENGTH))
                    put("description", offer.description)
                    put("imageUrls", offer.imageUrls)
                    val aspects = offer.aspects.filterValues { it.isNotBlank() }.mapValues { listOf(it.value.trim()) }
                    if (aspects.isNotEmpty()) put("aspects", aspects)
                },
            )
        }
        return EbayAuth.mapper.writeValueAsString(item)
    }

    /** Laufzeiten, die eBay für Auktionen anbietet (in Tagen). */
    val AUCTION_DAYS = listOf(1, 3, 5, 7, 10)

    /** Auf ebay.de muss Sofort-Kaufen bei Auktionen in den meisten Kategorien mindestens 40 % über dem Startpreis liegen. */
    fun minBuyNowEur(startPriceEur: Int): Int = (startPriceEur * 140 + 99) / 100

    /** Ob [buyNowEur] (0 = kein Sofort-Kaufen) zum Startpreis passt. */
    fun buyNowOk(startPriceEur: Int, buyNowEur: Int): Boolean = buyNowEur == 0 || buyNowEur >= minBuyNowEur(startPriceEur)

    fun formatName(offer: EbayOffer): String = if (offer.auction != null) "AUCTION" else "FIXED_PRICE"

    private fun money(eur: Int) = mapOf("value" to "$eur.00", "currency" to "EUR")

    /**
     * [withQuantity]: Stückzahl 1 mitschicken. eBay verlangt sie laut Doku auch bei Auktionen („must be 1“),
     * ohne sie scheitert das Veröffentlichen von Auktionen mit dem Systemfehler 25001. Manche Konten lehnen sie
     * bei Auktionen dagegen mit 25762 ab; dann schickt [EbayClient.publish] das Angebot ohne sie erneut.
     */
    internal fun offerJson(offer: EbayOffer, forUpdate: Boolean = false, withQuantity: Boolean = true): String {
        val auction = offer.auction
        val policies = buildMap {
            put("fulfillmentPolicyId", offer.fulfillmentPolicyId)
            put("paymentPolicyId", offer.paymentPolicyId)
            put("returnPolicyId", offer.returnPolicyId)
            // Preisvorschläge gibt es bei eBay nur für Festpreis-Angebote.
            if (offer.bestOffer && auction == null) put("bestOfferTerms", mapOf("bestOfferEnabled" to true))
        }
        val body = buildMap {
            if (!forUpdate) {
                put("sku", offer.sku)
                put("marketplaceId", EbayClient.MARKETPLACE)
                put("format", formatName(offer))
            }
            if (withQuantity) put("availableQuantity", 1)
            put("categoryId", offer.categoryId)
            put("listingDescription", offer.description)
            put("listingDuration", if (auction == null) "GTC" else "DAYS_${auction.durationDays}")
            put("listingPolicies", policies)
            put("merchantLocationKey", offer.locationKey)
            put(
                "pricingSummary",
                buildMap {
                    if (auction != null) put("auctionStartPrice", money(auction.startPriceEur))
                    // Bei Auktionen ist das der optionale Sofort-Kaufen-Preis.
                    if (auction == null || offer.priceEur > 0) put("price", money(offer.priceEur))
                },
            )
        }
        return EbayAuth.mapper.writeValueAsString(body)
    }

    // --- Grundsätze, die die App selbst anlegt ----------------------------------------------------

    const val APP_FULFILLMENT_NAME = "Verkora Versand"
    const val APP_PAYMENT_NAME = "Verkora Zahlung"
    const val APP_RETURN_NAME = "Verkora Rücknahme"

    private val CATEGORY_TYPES = listOf(mapOf("name" to "ALL_EXCLUDING_MOTORS_VEHICLES"))

    private fun cents(value: Int) = mapOf("value" to "%d.%02d".format(value / 100, value % 100), "currency" to "EUR")

    /** Bevorzugter Versandservice, wenn in den Einstellungen keiner gewählt ist: DHL Paket, sonst der erste. */
    fun defaultShippingService(services: List<EbayShippingService>): EbayShippingService? =
        services.firstOrNull { it.code.equals("DE_DHLPaket", ignoreCase = true) }
            ?: services.firstOrNull { it.code.contains("DHL", ignoreCase = true) && it.code.contains("Paket", ignoreCase = true) }
            ?: services.firstOrNull()

    internal fun returnPolicyJson(spec: EbayPolicySpec): String {
        val body = buildMap {
            put("name", APP_RETURN_NAME)
            put("marketplaceId", EbayClient.MARKETPLACE)
            put("categoryTypes", CATEGORY_TYPES)
            put("returnsAccepted", spec.returnsAccepted)
            if (spec.returnsAccepted) {
                put("returnPeriod", mapOf("value" to spec.returnDays, "unit" to "DAY"))
                put("returnShippingCostPayer", if (spec.buyerPaysReturn) "BUYER" else "SELLER")
                put("refundMethod", "MONEY_BACK")
            }
        }
        return EbayAuth.mapper.writeValueAsString(body)
    }

    internal fun paymentPolicyJson(spec: EbayPolicySpec): String = EbayAuth.mapper.writeValueAsString(
        mapOf(
            "name" to APP_PAYMENT_NAME,
            "marketplaceId" to EbayClient.MARKETPLACE,
            "categoryTypes" to CATEGORY_TYPES,
            "immediatePay" to spec.immediatePay,
        ),
    )

    internal fun fulfillmentPolicyJson(spec: EbayPolicySpec): String {
        val body = buildMap {
            put("name", APP_FULFILLMENT_NAME)
            put("marketplaceId", EbayClient.MARKETPLACE)
            put("categoryTypes", CATEGORY_TYPES)
            put("localPickup", spec.pickup)
            if (spec.shipping) {
                if (spec.shippingService.isBlank()) throw EbayException("Kein Versandservice gewählt.")
                put("handlingTime", mapOf("value" to spec.handlingDays, "unit" to "DAY"))
                put(
                    "shippingOptions",
                    listOf(
                        mapOf(
                            "optionType" to "DOMESTIC",
                            "costType" to "FLAT_RATE",
                            "shippingServices" to listOf(
                                buildMap {
                                    put("shippingServiceCode", spec.shippingService)
                                    put("sortOrder", 1)
                                    put("freeShipping", spec.shippingCostCents == 0)
                                    put("shippingCost", cents(spec.shippingCostCents))
                                },
                            ),
                        ),
                    ),
                )
            } else {
                put("shippingOptions", emptyList<Any>())
            }
        }
        return EbayAuth.mapper.writeValueAsString(body)
    }
}
