package de.olidoh.inserathelfer.core

import java.time.Instant

/**
 * Herkunftsvermerk für einen KI-erzeugten Anzeigentext (Transparenz nach Art. 50 Abs. 2 KI-Verordnung).
 *
 * Verkora ist Anbieter eines KI-Systems, das Text erzeugt. Die Ausgaben werden deshalb maschinenlesbar als
 * KI-generiert gekennzeichnet, soweit das technisch möglich ist:
 * - im gespeicherten Entwurf (`listing.json`, Objekt `aiProvenance`),
 * - in der Zwischenablage und beim Teilen (Kennung [EXTRA_AI_GENERATED] mit Quelltyp nach IPTC),
 * - in der eBay-Beschreibung als HTML-Kommentar ([htmlComment]).
 * Zusätzlich kann der Nutzer einen sichtbaren Hinweis an die Beschreibung anhängen ([withDisclosure]).
 */
data class AiProvenance(
    /** Anzeigename des KI-Anbieters, z. B. „Claude (Anthropic)“. */
    val provider: String,
    /** Verwendetes Modell, z. B. `claude-opus-5-5`. */
    val model: String,
    /** Zeitpunkt der Erzeugung (Millisekunden seit 1970, UTC). */
    val generatedAt: Long,
    /** Version von Verkora, die den Text erzeugt hat. */
    val appVersion: String = "",
    /** true, sobald der Nutzer Titel oder Beschreibung nach der Erzeugung geändert hat. */
    val editedByUser: Boolean = false,
) {
    /** Quelltyp nach IPTC: rein KI-erzeugt oder vom Menschen nachbearbeitet. */
    val digitalSourceType: String
        get() = if (editedByUser) SOURCE_TYPE_COMPOSITE else SOURCE_TYPE_AI

    val generatedAtIso: String get() = Instant.ofEpochMilli(generatedAt).toString()

    /** Unsichtbare, maschinenlesbare Markierung für HTML-Beschreibungen (eBay). */
    fun htmlComment(): String =
        "<!-- ai-generated: true; generator: Verkora ${clean(appVersion)}; provider: ${clean(provider)}; " +
            "model: ${clean(model)}; created: $generatedAtIso; edited-by-user: $editedByUser; " +
            "digital-source-type: $digitalSourceType -->"

    /** Kurzform für Metadaten (Zwischenablage, Teilen). */
    fun summary(): String =
        "KI-generiert mit Verkora ($provider, $model, $generatedAtIso)" + if (editedByUser) ", vom Nutzer bearbeitet" else ""

    private fun clean(s: String) = s.replace("--", "–").replace(">", "").replace("<", "").trim()

    companion object {
        /** IPTC Digital Source Type: vollständig von einem trainierten KI-Modell erzeugt. */
        const val SOURCE_TYPE_AI = "http://cv.iptc.org/newscodes/digitalsourcetype/trainedAlgorithmicMedia"

        /** IPTC Digital Source Type: KI-Ausgabe, vom Menschen nachbearbeitet. */
        const val SOURCE_TYPE_COMPOSITE = "http://cv.iptc.org/newscodes/digitalsourcetype/compositeWithTrainedAlgorithmicMedia"

        /** Schlüssel für Zwischenablage und Teilen-Intent. */
        const val EXTRA_AI_GENERATED = "de.olidoh.verkora.AI_GENERATED"
        const val EXTRA_SOURCE_TYPE = "de.olidoh.verkora.DIGITAL_SOURCE_TYPE"
        const val EXTRA_PROVENANCE = "de.olidoh.verkora.AI_PROVENANCE"

        /** Sichtbarer Hinweis, den der Nutzer an die Beschreibung anhängen kann. */
        const val DISCLOSURE_TEXT = "Dieser Anzeigentext wurde mit KI-Unterstützung erstellt."
    }
}

/**
 * Beschreibung mit angehängtem KI-Hinweis, wenn [disclose] gesetzt ist. Der Hinweis wird nicht doppelt
 * angehängt, und die Höchstlänge von Kleinanzeigen bleibt eingehalten (gekürzt wird dann der Text davor).
 */
fun ListingDraft.withDisclosure(disclose: Boolean): ListingDraft {
    if (!disclose || description.contains(AiProvenance.DISCLOSURE_TEXT)) return this
    val suffix = "\n\n" + AiProvenance.DISCLOSURE_TEXT
    val room = ListingDraft.MAX_DESCRIPTION_LENGTH - suffix.length
    return copy(description = description.trim().clampAtWord(room) + suffix)
}
