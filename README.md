# Zeilersforum-app

Android-app voor [zeilersforum.nl](https://zeilersforum.nl). Het is een nieuwe versie (3.x) die de oorspronkelijke app uit 2016–2017 vervangt.

De versie voor iPhone en iPad staat in een eigen repo: [Zeilersforum-iOS](https://github.com/kwillems/Zeilersforum-iOS).

<p>
  <img src="art/store/play/telefoon-recent.png" alt="Recente discussies: zien wat er nieuw is" width="300">
  <img src="art/store/play/telefoon-instellingen.png" alt="Instellingen: kies je eigen stijl" width="300">
</p>
<p>
  <img src="art/store/play/tablet-forum.png" alt="Het forum op een tablet: alle categorieën, met het menu aan de zijkant" width="610">
</p>

## Functies
- Tabbladen **Recent** (Recente discussies, periode instelbaar: sinds laatste bezoek, uren, week, maand, jaar of alles), **Forum** (categorieën en subcategorieën), **Zoeken** (hele bericht of alleen titels; afgelopen jaar of alles, want alles doorzoeken duurt op het forum zo'n 20 seconden) en **Mijn** (meegedaan / zelf gestart)
- Nieuw onderwerp starten vanuit een categorie
- Onderwerpen lezen met foto's, citaten (met wie het schreef), tabellen, smileys (als emoji), video-links, bijlagen en spoilers (ingeklapt, met Tonen); op een tablet in een leeskolom van zo'n 66 tekens per regel, in de breedte in het midden
- In de lijsten van onderwerpen ook hoe vaak een onderwerp bekeken is
- Volgorde van berichten instelbaar: **oud → nieuw** of **nieuw → oud** (knop ⇅ in een onderwerp, of via Instellingen)
- Verder waar je was gebleven: een onderwerp opent weer bij het bericht waar je was; scrol je omhoog, dan komen de pagina's daarboven er vanzelf bij. Per volgorde aan of uit te zetten onder Instellingen → Lezen (standaard alleen bij oud → nieuw); bij nieuw → oud staan nieuwe berichten dan boven je leesplek. Links naar een bepaald bericht springen naar dat bericht
- Nieuwe berichten: heeft een onderwerp nieuwe berichten, dan krijgen die het label "Nieuw". Bij oud → nieuw opent het onderwerp bij wat het eerst komt: waar je was gebleven, of het eerste nieuwe bericht. Verliet je het onderwerp halverwege, dan begin je dus waar je was en kom je vanzelf bij de nieuwe berichten; had je alles gelezen, dan begin je bij het eerste nieuwe bericht. Staat "verder waar je was" voor oud → nieuw uit, dan opent het altijd bij het eerste nieuwe bericht
- Na een sprong licht de kop van het bericht even op, met een labeltje dat zegt waarom: "Hier was je", "Eerste nieuwe", "Jouw bericht" of "Gelinkt bericht"
- Naar een bepaalde pagina springen, of met de pijlen linksonder in één keer naar het begin of het einde van een onderwerp (ook bij heel lange onderwerpen)
- Threads verbergen: zet het aan onder Instellingen → Lezen → Threads verbergen; dan staat er bij elke thread in Recent, Forum en Mijn een knop (doorgestreept oog) om die weg te halen, met "Ongedaan maken". Onder Instellingen zie je welke threads verborgen zijn en kun je ze weer tonen
- Leden negeren: via ⋮ bij een bericht. Hun berichten en citaten worden ingeklapt (met Tonen), hun onderwerpen en privéberichten weggelaten. Alleen op je eigen toestel; terugdraaien onder Instellingen → Lezen → Genegeerde leden
- Berichten melden aan de moderators: via ⋮ bij een bericht, met een reden en eventueel een toelichting (het meldformulier van het forum; alleen als je bent ingelogd)
- Fotoviewer met zoomen en vegen
- "Wie leest er mee?" bovenaan een onderwerp (als je bent ingelogd)
- Privéberichten (uddeIM): postvak in, verzonden, lezen, beantwoorden, nieuw bericht en verwijderen, met teller voor ongelezen berichten
- Foto's in berichten: altijd laden, alleen via wifi, of pas na een tik op "Foto bekijken" (Instellingen → Lezen)
- Drie stijlen, te kiezen onder Instellingen → Uiterlijk, elk licht, donker of zoals je toestel staat:
  - **Classic**: de huisstijl van zeilersforum.nl, met blauwe kopbalken en het zeillogo, grijze kopjes, onderwerpen met het aantal reacties ervoor en vastgezette onderwerpen in lichtgeel
  - **Clean**: rustig en kaal, met losse kaarten, in zacht blauwpaars
  - **Lime**: onderwerpen als tegels in rijen naast elkaar (rechtop twee, in de breedte drie), tegels met nieuwe berichten in zachtgeel met het aantal groot erop, een zwevend menu onderaan en bovenaan het zeillogo. Recent begint met een begroeting en een geel blok met nieuwe reacties in de onderwerpen waaraan je hebt meegedaan
- Instelbaar app-icoon (twaalf varianten met de twee zeilen) via Instellingen → Uiterlijk → App-icoon
- Inloggen (wachtwoord versleuteld met de Android Keystore), automatisch opnieuw inloggen
- Reageren en citeren, met bijlagen: foto's (verkleind tot max. 1024 px, net als op het forum zelf) en bestanden van de typen die het forum toestaat (pdf, gpx, docx, xlsx, zip en meer; max. 6 per bericht); een foto zet je met "Invoegen" op de plek van de cursor in je tekst
- Emoji: het forum kan tekens van 4 bytes niet opslaan (de database gebruikt utf8mb3) en geeft dan de fout "Illegal mix of collations". De app zet gezichtjes waar het forum een smiley voor heeft om naar die smiley (🙂 wordt `:)`, 😉 wordt `;)`), en laat andere emoji zoals 👍 weg, na een waarschuwing vooraf. Tekens als ☺, ❤ en ⛵ werken gewoon
- Opmaakbalk bij het berichtveld (vet, cursief, onderstrepen, doorhalen, citaat, link, lijsten, kleur, grootte, en onder "Meer" afbeelding, video, code, spoiler en centreren), de smileys van het forum, en een Voorbeeld dat het forum zelf opmaakt. De opmaakbalk staat onderaan (boven het toetsenbord) of bovenaan: Instellingen → Schrijven
- Eigen berichten bewerken en verwijderen, zolang de site dat toestaat; bij bewerken kun je ook bijlagen weghalen of toevoegen
- Forumlinks openen in de app
- Updates: controleert (desgewenst eens per uur) de releases op GitHub, laat met een oranje stipje op het tandwiel zien dat er een nieuwe versie is, downloadt de nieuwe APK, controleert controlesom en sleutel en installeert hem met een snelheidsprofiel erbij (zie [Snelheid](#snelheid))
- Snel: pagina's worden één keer ingelezen, de app wordt bij het bijwerken meteen naar machinecode vertaald, en je blijft ingelogd via "onthoud mij" (zie [Snelheid](#snelheid))

## Installeren
De app staat niet in de Play Store. Je installeert hem één keer zelf; daarna werkt hij zichzelf bij.

Je hebt een Android-telefoon of -tablet nodig met **Android 8 of nieuwer**. De app heeft standaard de blauwe kleuren van het forum en wordt donker als je toestel op donker staat; onder Instellingen kies je een andere stijl of altijd licht of donker.

### De eerste keer
1. Open op je Android-toestel in Chrome de [nieuwste release](https://github.com/kwillems/Zeilersforum/releases/latest) en tik op het bestand `zeilersforum-x.y.z.apk`. Het komt in **Downloads**.
2. Tik op de melding van de download (of open het bestand in Downloads).
3. Android meldt dat Chrome geen onbekende apps mag installeren. Tik op **Instellingen**, zet **Toestaan van deze bron** aan en ga terug.
4. Tik op **Installeren**. Android controleert de app (Play Protect) en installeert hem.
5. Tik op **Openen**.

Je kunt daarna `zeilersforum-x.y.z.apk` uit Downloads verwijderen, en Chrome de toestemming weer afnemen via **Instellingen → Apps → Speciale app-toegang → Onbekende apps installeren**.

Heb je nog de oude app (2.x)? Die heeft een andere pakketnaam, blijft gewoon naast de nieuwe staan en kun je zelf verwijderen.

### Daarna: bijwerken vanuit de app
1. Hooguit eens per uur kijkt de app bij het openen of er een nieuwe versie is (uit te zetten bij **Instellingen → Account en app**; daar kun je ook zelf controleren). Is die er, dan staat bovenaan **Nieuwe versie x.y.z** en krijgt het tandwiel een oranje stipje. Tik op de melding.
2. Tik op **Downloaden**. De app downloadt de nieuwe versie en controleert de controlesom en of hij met dezelfde sleutel is ondertekend.
3. *Alleen de eerste keer:* tik op **Toestemming geven**, zet **Toestaan van deze bron** aan voor Zeilersforum en ga terug.
4. Tik op **Installeren** en bevestig bij Android met **Updaten**. De app sluit en wordt bijgewerkt; open hem daarna weer. Instellingen en inlog blijven bewaard. (Tot en met versie 3.0.13 kreeg je na het bijwerken de knop **Openen**.)

## Bijwerken
Nieuwe versies installeer je via **Instellingen → Account en app** in de app, of door de nieuwste APK van [Releases](https://github.com/kwillems/Zeilersforum/releases/latest) te openen.

Staat in de notities van de nieuwste release `[playstore]`, dan biedt de app (vanaf 3.0.20) geen download aan maar verwijst hij naar de Google Play Store: **De app staat nu in de Play Store**, met de knop **Openen in de Play Store**. Het is dezelfde app (zelfde pakketnaam en sleutel), dus je kiest daar **Bijwerken** en houdt je instellingen en inlog.

**Let op bij een ander standaardicoon:** het standaardicoon is "Klassiek" (witte zeilen op blauw, net als in de Play Store); tot en met versie 3.0.19 was dat "Ballon". Heb je nooit zelf een icoon gekozen, dan krijg je na de update Klassiek. Op sommige toestellen haalt Android daarbij de snelkoppeling van de app van het startscherm weg. Zet de app dan opnieuw op je startscherm vanuit de app-lijst. Hetzelfde kan gebeuren als je later een ander icoon kiest. Koos je zelf een icoon, ook Ballon, dan houd je dat.

## Snelheid
Het forum doet er per pagina 0,3 à 0,6 seconde over; de app probeert daar zo weinig mogelijk bij op te tellen.
- **Eén keer inlezen.** Elke opgehaalde pagina wordt één keer ingelezen (op de achtergrond); daaruit komen de inhoud, of je ingelogd bent, het aantal ongelezen privéberichten en je avatar. Of een pagina ingelogd terugkwam, ziet de app direct aan de tekst.
- **Snelle links.** Volledige adressen maken uit de links op een pagina gebeurt zonder Jsoups `absUrl()`, dat op Android zo'n 0,6 ms per link kost (een pagina heeft er honderden).
- **Vooraf vertaald.** `app/src/main/baseline-prof.txt` noemt de code die Android meteen naar machinecode moet vertalen (de app, jsoup, OkHttp, Coil, coroutines). Bij het bouwen maakt Android Gradle daar ook `.dm`-bestanden (dex metadata) van. Die staan bij elke release (`…_api31.dm` voor Android 12+, `…_api28.dm` voor Android 9-11), en de updater installeert ze met de APK mee: dan vertaalt Android de app direct bij het bijwerken, in plaats van pas tijdens het nachtelijk onderhoud. Op een tablet maakt dat het inlezen van een pagina 5 à 10 keer sneller. Een kapot of ontbrekend profiel hindert de update niet.
- **Ingelogd blijven.** Is je sessie bij de site verlopen, dan logt de site je bij het volgende verzoek zelf weer in met het "onthoud mij"-cookie. Krijgt de site twee verzoeken tegelijk met hetzelfde cookie, dan wist ze uit voorzorg alle onthoud-cookies van je account (ook die van je browser). Daarom gaat na een stilte eerst één verzoek alleen. Moet de app toch met je wachtwoord inloggen, dan stuurt de site je meteen door naar de pagina die je wilde zien.
- **Vooruit ophalen.** Recent wordt al opgehaald terwijl de app opstart; een onderwerp of privébericht zodra je erop tikt, een categorie al zodra je hem aanraakt (niet eerder: het forum markeert wat je ophaalt als gelezen). De laatst bekeken pagina's worden bewaard en meteen getoond terwijl de nieuwe versie binnenkomt.

## Bouwen
- Kotlin, Jetpack Compose en Material 3 (drie stijlen: Classic, Clean en Lime; donkere modus, edge-to-edge); de kleuren staan in `ui/Theme.kt`, de stijlen in `AppStyle` in `data/Models.kt`
- compileSdk/targetSdk 37 (Android 17), minSdk 26 (Android 8)
- Pakketnaam `nl.kwillems.zeilersforum`

Vereist: JDK 21 en de Android SDK (platform `android-37.2`).

Er zijn twee varianten met dezelfde pakketnaam: **github** (de APK's op GitHub, met de eigen updater) en **play** (de Google Play Store, zonder updater en zonder toestemming om apps te installeren; de Play Store werkt hem bij). De updater staat in `app/src/github/`, een lege vervanger in `app/src/play/`.

```bash
./gradlew assembleGithubDebug      # testversie (nl.kwillems.zeilersforum.debug, naast de echte app)
./gradlew assembleGithubRelease    # GitHub-versie in app/build/outputs/apk/github/release/
./gradlew testGithubDebugUnitTest testPlayDebugUnitTest   # tests van beide varianten
./gradlew assembleGithubRelease -PtestVersion=3.0.1   # om het updatemechanisme te testen
./gradlew assembleGithubRelease -PupdateFeed=http://127.0.0.1:8765/latest.json   # updates van een eigen testadres halen
scripts/maak-play.sh               # Play-versie als .aab in releases/, ondertekend met de uploadsleutel
```

De huidige code als echte app (vooraf vertaald, met snelheidsprofiel) op een aangesloten toestel zetten, met behoud van instellingen en inlog: `scripts/op-tablet.sh`. Met `--test` komt de testversie ernaast.

Bij een GitHub-release horen drie bestanden: de APK en de twee snelheidsprofielen uit `app/build/outputs/apk/github/release/baselineProfiles/` (`0/app-github-release.dm` → `zeilersforum-x.y.z_api31.dm`, `1/app-github-release.dm` → `zeilersforum-x.y.z_api28.dm`). Ze moeten uit dezelfde build komen als de APK.

Voor de Play Store: `scripts/maak-play.sh` vraagt het wachtwoord van de uploadsleutel (`signing/zeilersforum-upload.jks`; het wachtwoord staat niet op schijf) en controleert de ondertekening. Google ondertekent de app daarna met dezelfde sleutel als de GitHub-versies, zodat de Play-versie een gewone update is. Het snelheidsprofiel zit in de bundel; de Play Store levert het zelf mee.

## Code
| Bestand | Inhoud |
|---|---|
| `data/ForumParser.kt` | Alles wat afhangt van de HTML-opbouw van de site (Joomla + Kunena, template blue_eagle) |
| `data/ForumRepository.kt` | Pagina's ophalen, inloggen (Community Builder), reageren |
| `data/PersistentCookieJar.kt` | Cookies bewaren zodat je ingelogd blijft |
| `data/ForumText.kt` | Tekst klaarmaken voor het forum: emoji naar smileys, of weglaten wat de database niet kan opslaan |
| `data/IgnoredUsers.kt` | Leden die je negeert (alleen op het toestel) |
| `data/CredentialStore.kt` | Versleutelde opslag van gebruikersnaam en wachtwoord |
| `data/UpdateManager.kt` | Nieuwe versies zoeken, downloaden, controleren en installeren (met snelheidsprofiel) |
| `ui/screens/*` | De schermen |

Verandert de website, dan hoeft meestal alleen `ForumParser.kt` aangepast te worden.

## Licentie
Copyright © 2026 Koen Willems

De code van deze app is vrije software onder de [GNU General Public License versie 3](LICENSE) (GPL-3.0). Je mag hem gebruiken, aanpassen en verspreiden, mits een aangepaste versie ook onder de GPL-3.0 en met broncode beschikbaar komt. De software wordt geleverd zonder enige garantie.

De licentie geldt voor de code. De app-iconen worden gemaakt met `art/iconen/maak_iconen.py`; de twee gestileerde zeilen daarin komen uit het logo van het forum. De naam **Zeilersforum**, het logo van het forum en de inhoud van [zeilersforum.nl](https://zeilersforum.nl) zijn van het forum en vallen er niet onder.

Gebruikte bibliotheken (AndroidX, Jetpack Compose, OkHttp, Coil, kotlinx) vallen onder de Apache License 2.0, jsoup onder de MIT-licentie.
