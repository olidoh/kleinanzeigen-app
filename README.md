# Verkora

Android-App, die aus ein paar Fotos eine fertige Kleinanzeige macht:

1. Fotos mit der Kamera aufnehmen oder aus der Galerie wählen.
2. Optional Hinweise ergänzen, die man auf den Fotos nicht sieht (Mängel, Alter, Lieferumfang).
3. Die KI schreibt Titel, Beschreibung, Preisvorschlag, Kategorie und Zustand.
4. Alles prüfen und bearbeiten, dann „An Kleinanzeigen übergeben“: Der Text landet in der
   Zwischenablage, die Fotos gehen per Teilen an die offizielle Kleinanzeigen-App.

## eBay

Neben Kleinanzeigen kann die App Anzeigen auch bei **ebay.de** einstellen, über eBays offizielle
Verkäufer-Schnittstellen (Inventory, Media, Taxonomy, Account API). In der Prüfansicht wählt man unter
„Wo einstellen?“ die Plattform. Für eBay meldet sich jeder Nutzer einmal mit seinem eBay-Konto an; die App
schlägt Kategorie und Zustand vor, fragt eBays Pflichtmerkmale ab und veröffentlicht ein Festpreis-Angebot.
Das Client Secret der eBay-Anwendung liegt nur in einem kleinen Cloudflare Worker
(`tools/ebay-token-dienst`). Einrichtung Schritt für Schritt: [docs/eBay-Einrichtung.md](docs/eBay-Einrichtung.md).

## Stil und Tonalität

In den Einstellungen lässt sich eine eigene Vorgabe hinterlegen, etwa „Schreibe immer in der Du-Form,
keine Emojis“. Sie wird dauerhaft gespeichert und bei jeder KI-Erstellung mitgeschickt, unabhängig vom Anbieter.

## Meine Anzeigen

Jede erstellte Anzeige wird mit Fotos und Text auf dem Handy gespeichert (App-Speicher,
`files/listings/<id>/`, ohne Cloud). Über das Verlauf-Symbol auf dem Kamera-Bildschirm lassen sich
die letzten Anzeigen ansehen, weiter bearbeiten, später veröffentlichen oder löschen. Änderungen werden
sofort gesichert. Erreicht der WebView nach dem Aufgeben die Bestätigungsseite, wird die Anzeige als
veröffentlicht markiert; per Schalter in der Prüfansicht lässt sich das auch von Hand setzen.

## Warum Übergabe statt Automatik

Kleinanzeigen bietet Privatnutzern keine Schnittstelle zum Aufgeben von Anzeigen. Automatisches
Einloggen oder Ausfüllen verstößt gegen die Nutzungsbedingungen und bricht bei jedem Update.
Die App fasst deshalb den Kleinanzeigen-Login nicht an: Du bleibst in der offiziellen App angemeldet.

Nimmt die Kleinanzeigen-App keine geteilten Fotos an, legt Verkora sie unter
`Bilder/Verkora` in die Galerie und öffnet die Kleinanzeigen-App.

## KI-Anbieter und Schlüssel

Jeder Nutzer wählt in den Einstellungen einen Anbieter und trägt seinen eigenen API-Schlüssel ein:

| Anbieter | Anbindung | Vorgabe-Modell |
|---|---|---|
| Claude (Anthropic) | offizielles Anthropic-SDK, festes Antwortschema | `claude-opus-5-5` |
| Mistral | `https://api.mistral.ai/v1/chat/completions` | `mistral-medium-2508` |
| Langdock (GPT-Modelle) | `https://api.langdock.com/openai/eu/v1/chat/completions` | `gpt-5-mini` (je nach Workspace) |
| Langdock (Claude-Modelle) | `https://api.langdock.com/anthropic/eu/v1/messages` über das Anthropic-SDK | `claude-sonnet-4-6-default` |
| OpenAI | `https://api.openai.com/v1/chat/completions` | `gpt-4o` |
| Anderer Anbieter | jede OpenAI-kompatible Basis-URL | frei wählbar |

Das Modell lässt sich je Anbieter ändern und muss Bilder verstehen; die Adresse ist nur beim eigenen Anbieter frei einstellbar. Mistral-Modelle bietet Langdock derzeit nicht über die API an, dafür direkt den Anbieter Mistral nutzen.
Die Schlüssel werden je Anbieter mit einem AES-Schlüssel aus dem Android Keystore verschlüsselt
gespeichert, nicht gesichert und nur an den jeweiligen Anbieter gesendet. Es gibt keinen eigenen Server.
Pro Anfrage gehen höchstens 5 Fotos mit, auf 1568 px verkleinert.

## Kennzeichnung nach EU-KI-Verordnung (Art. 50)

Verkora ist Anbieter eines KI-Systems, das Text erzeugt. Seit dem 2. August 2026 müssen solche Ausgaben
maschinenlesbar als KI-generiert gekennzeichnet sein (Art. 50 Abs. 2 KI-VO). Umsetzung (`core/AiProvenance.kt`):

| Stelle | Kennzeichnung |
|---|---|
| Gespeicherte Anzeige (`listing.json`) | Objekt `aiProvenance`: Anbieter, Modell, Zeitpunkt, App-Version, `editedByUser`, IPTC `digitalSourceType` |
| Zwischenablage, Teilen | Extras `de.olidoh.verkora.AI_GENERATED`, `…DIGITAL_SOURCE_TYPE`, `…AI_PROVENANCE` |
| eBay-Beschreibung | HTML-Kommentar `<!-- ai-generated: true; … -->` |
| Prüfansicht | sichtbare Kennzeichnung „KI-Entwurf“ mit Anbieter und Modell |
| Beschreibung (optional) | Hinweis „Dieser Anzeigentext wurde mit KI-Unterstützung erstellt.“, voreingestellt an, je Anzeige und in den Einstellungen abschaltbar |

Quelltyp nach IPTC: `trainedAlgorithmicMedia`, nach Bearbeitung durch den Nutzer `compositeWithTrainedAlgorithmicMedia`.
Fotos werden nicht gekennzeichnet; sie stammen vom Nutzer.

## Aufbau

| Modul | Inhalt |
|---|---|
| `core` | Reines Kotlin: gemeinsamer Prompt und Auswertung, Claude über das Anthropic-SDK, weitere Anbieter über OpenAI-kompatibles HTTP. Mit Unit-Tests. |
| `app` | Android (Jetpack Compose, CameraX): Kamera, Einstellungen, Prüfen-Ansicht, Übergabe. |

## Bauen

```
./gradlew :core:test :app:assembleStoreDebug
```

Benötigt JDK 17 und das Android SDK (compileSdk 35). Die GitHub Action baut bei jedem Push eine
Debug-APK und stellt sie als Artefakt bereit.

Die Intune-Version (private App über Managed Google Play) wird über den Workflow *Release intern*
veröffentlicht, siehe [docs/Veroeffentlichung.md](docs/Veroeffentlichung.md).
