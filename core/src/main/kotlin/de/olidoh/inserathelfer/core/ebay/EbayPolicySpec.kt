package de.olidoh.inserathelfer.core.ebay

/**
 * Versand, Zahlung und Rücknahme, wie sie in den App-Einstellungen angehakt sind. Daraus legt die App
 * eigene Grundsätze im eBay-Konto an (bzw. aktualisiert sie), damit niemand in „Mein eBay“ muss.
 *
 * Zahlungsarten gibt es hier bewusst nicht: Die legt eBay im Rahmen der Zahlungsabwicklung selbst fest
 * (PayPal, Karte, Google/Apple Pay, Lastschrift …).
 */
data class EbayPolicySpec(
    /** false: „Keine Rücknahme“ (nur für private Verkäufer zulässig). */
    val returnsAccepted: Boolean = false,
    /** Rücknahmefrist in Tagen, 14 oder 30. */
    val returnDays: Int = 30,
    /** true: Käufer trägt die Rücksendekosten. */
    val buyerPaysReturn: Boolean = true,
    /** Versand anbieten. */
    val shipping: Boolean = true,
    /** eBay-Code des Versandservices, z. B. aus [EbayClient.shippingServices]. Leer = Standard wählen. */
    val shippingService: String = "",
    /** Versandkosten in Cent; 0 = kostenloser Versand. */
    val shippingCostCents: Int = 0,
    /** Bearbeitungszeit bis zum Versand in Werktagen. */
    val handlingDays: Int = 3,
    /** Abholung durch den Käufer möglich. */
    val pickup: Boolean = false,
    /** Sofortige Zahlung verlangen (wirkt nur bei Sofort-Kaufen). */
    val immediatePay: Boolean = false,
) {
    /** Mindestens Versand oder Abholung muss angeboten werden. */
    val isValid get() = shipping || pickup

    /** Kurzfassung für die Anzeige beim Einstellen. */
    fun summary(serviceLabel: String = shippingService): String = buildList {
        if (shipping) {
            val cost = if (shippingCostCents == 0) "kostenlos" else euro(shippingCostCents)
            add("Versand ${serviceLabel.ifBlank { "Standard" }}, $cost")
        }
        if (pickup) add("Abholung möglich")
        add(if (returnsAccepted) "Rücknahme $returnDays Tage" else "Keine Rücknahme")
        if (immediatePay) add("Sofortige Zahlung")
    }.joinToString(" · ")

    companion object {
        fun euro(cents: Int): String = "%d,%02d €".format(cents / 100, cents % 100)

        /** „4,99“, „4.99“ oder „5“ → Cent; null bei ungültiger Eingabe. */
        fun parseCents(text: String): Int? {
            val t = text.trim().removeSuffix("€").trim().replace(',', '.')
            if (t.isEmpty()) return 0
            val value = t.toBigDecimalOrNull() ?: return null
            if (value.signum() < 0 || value.scale() > 2) return null
            return value.movePointRight(2).toInt()
        }
    }
}

/** Ein Versandservice, den eBay für ebay.de anbietet. */
data class EbayShippingService(val code: String, val carrier: String, val label: String)

/** IDs der drei Grundsätze, die die App für sich angelegt hat. */
data class EbayPolicyIds(val fulfillment: String, val payment: String, val returns: String)
