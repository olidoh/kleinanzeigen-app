package de.olidoh.inserathelfer.core

import de.olidoh.inserathelfer.core.ebay.EbayMapping
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AiProvenanceTest {

    @TempDir
    lateinit var tmp: File

    private val draft = ListingDraft("Fahrrad 28 Zoll", "Gut erhalten.", 120, PriceType.NEGOTIABLE, "Fahrräder", "Gut", "")
    private val provenance = AiProvenance("Claude (Anthropic)", "claude-opus-5-5", 1_796_000_000_000L, "1.1.0")

    @Test
    fun `Hinweis wird angehaengt und nicht doppelt`() {
        val once = draft.withDisclosure(true)
        assertTrue(once.description.endsWith(AiProvenance.DISCLOSURE_TEXT))
        assertEquals(once, once.withDisclosure(true))
        assertEquals(draft, draft.withDisclosure(false))
    }

    @Test
    fun `Hinweis haelt die Hoechstlaenge ein`() {
        val long = draft.copy(description = "Wort ".repeat(1000))
        val result = long.withDisclosure(true).description
        assertTrue(result.length <= ListingDraft.MAX_DESCRIPTION_LENGTH)
        assertTrue(result.endsWith(AiProvenance.DISCLOSURE_TEXT))
    }

    @Test
    fun `Quelltyp wechselt nach Bearbeitung`() {
        assertEquals(AiProvenance.SOURCE_TYPE_AI, provenance.digitalSourceType)
        assertEquals(AiProvenance.SOURCE_TYPE_COMPOSITE, provenance.copy(editedByUser = true).digitalSourceType)
    }

    @Test
    fun `HTML-Kommentar ist gueltig und maschinenlesbar`() {
        val comment = provenance.copy(model = "evil --> <script>").htmlComment()
        assertTrue(comment.startsWith("<!-- ai-generated: true;"))
        assertTrue(comment.endsWith("-->"))
        // Der Kommentar darf nicht vorzeitig enden oder Markup einschleusen.
        assertEquals(1, Regex("-->").findAll(comment).count())
        assertFalse(comment.contains("<script>"))
    }

    @Test
    fun `eBay-Beschreibung traegt die Markierung`() {
        val html = EbayMapping.descriptionHtml("Zeile 1\nZeile 2", provenance)
        assertTrue(html.startsWith("Zeile 1<br>Zeile 2"))
        assertTrue(html.contains("ai-generated: true"))
        assertFalse(EbayMapping.descriptionHtml("Text").contains("ai-generated"))
    }

    @Test
    fun `Herkunftsvermerk wird gespeichert und gelesen`() {
        val store = ListingStore(File(tmp, "store")) { 1000L }
        val saved = store.create(draft, emptyList(), aiProvenance = provenance, discloseAi = false)
        store.update(saved.copy(aiProvenance = provenance.copy(editedByUser = true)))

        val loaded = ListingStore(File(tmp, "store")).get(saved.id)
        assertNotNull(loaded)
        assertEquals(provenance.copy(editedByUser = true), loaded.aiProvenance)
        assertFalse(loaded.discloseAi)
        val json = File(tmp, "store/${saved.id}/listing.json").readText()
        assertTrue(json.contains("\"aiGenerated\" : true"))
        assertTrue(json.contains(AiProvenance.SOURCE_TYPE_COMPOSITE))
    }

    @Test
    fun `alte Eintraege ohne Vermerk bleiben lesbar`() {
        val dir = File(tmp, "store/alt").apply { mkdirs() }
        File(dir, "listing.json").writeText(
            """{"version":1,"id":"alt","createdAt":5,"photos":[],"draft":{"title":"T","description":"D","priceEur":1,"priceType":"FIXED","category":"","condition":"","priceReasoning":""}}""",
        )
        val loaded = ListingStore(File(tmp, "store")).get("alt")
        assertNotNull(loaded)
        assertEquals(null, loaded.aiProvenance)
        assertTrue(loaded.discloseAi)
    }
}
