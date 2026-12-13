package nl.kwillems.zeilersforum.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Leest de HTML-pagina's van zeilersforum.nl (Joomla + Kunena, template "blue_eagle").
 * Alles wat van de opbouw van de site afhangt, staat in dit bestand.
 */
object ForumParser {

    const val BASE = "https://zeilersforum.nl"

    // ---------- Recente discussies (en andere onderwerpenlijsten) ----------

    private val NEW_COUNT = Regex("""\(\s*(\d+)\s+nieuw\s*\)""", RegexOption.IGNORE_CASE)

    fun parseTopics(html: String, url: String): TopicsPage = parseTopics(document(html, url), url)

    fun parseTopics(doc: Document, url: String): TopicsPage {
        val rows = doc.select("table#kflattable tr").filter { it.selectFirst("a.ktopic-title") != null }
        val topics = rows.mapNotNull { row ->
            val titleLink = row.selectFirst("a.ktopic-title") ?: return@mapNotNull null
            val topicUrl = titleLink.url("href")
            // De site zet "(2 Nieuw)" achter de titel (sup.knewchar); los uitlezen en uit de titel halen.
            val newCount = NEW_COUNT.find(row.select("sup.knewchar").text())?.groupValues?.get(1)?.toIntOrNull()
                ?: NEW_COUNT.find(titleLink.text())?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val title = titleLink.clone().apply { select("sup.knewchar").remove() }.text().replace(NEW_COUNT, "").trim()
            val lastLink = row.selectFirst("span.ktopic-latest-post a[href]")
            TopicSummary(
                id = topicId(topicUrl),
                title = title,
                url = topicUrl,
                preview = titleLink.attr("title").trim(),
                category = row.selectFirst("span.ktopic-category a")?.text().orEmpty(),
                author = row.selectFirst("span.ktopic-by a")?.text().orEmpty(),
                startedAt = row.selectFirst("span.ktopic-posted-time")?.text()
                    ?.removePrefix("Onderwerp gestart op")?.trim().orEmpty(),
                replies = count(row.selectFirst("td.kcol-ktopicreplies strong")?.text()),
                repliesText = row.selectFirst("td.kcol-ktopicreplies strong")?.text()?.trim().orEmpty(),
                views = count(row.selectFirst("span.ktopic-views-number")?.text()),
                viewsText = row.selectFirst("span.ktopic-views-number")?.text()?.trim()?.uppercase().orEmpty(),
                lastPostBy = row.selectFirst("span.ktopic-latest-post a.kwho-user, span.ktopic-latest-post a[class^=kwho]")?.text().orEmpty(),
                lastPostAt = row.selectFirst("span.ktopic-date")?.text().orEmpty(),
                lastPostAgo = row.selectFirst("span.ktopic-date")?.attr("title").orEmpty(),
                lastPostUrl = lastLink?.url("href") ?: topicUrl,
                hasAttachment = row.selectFirst("span.ktopicattach") != null,
                newCount = newCount,
                // Kunena geeft vastgezette onderwerpen de rij-klasse krow1-stickymsg / krow2-stickymsg.
                sticky = row.className().contains("stickymsg"),
            )
        }
        val (page, total) = pagination(doc)
        return TopicsPage(
            topics = topics,
            page = page,
            totalPages = total,
            perPage = perPage(doc, default = 40),
            subcategories = categoryRows(doc.select("table.kblocktable[id^=kcat] tr[id^=kcat]")),
            createUrl = doc.selectFirst("a[href*=/topic/create], a[href*=layout=create]")?.url("href"),
            markReadUrl = toolbarButton(doc, "/task-markread")?.url("href")?.let(::fixUrl),
            title = doc.selectFirst("div.kheader h1 span, div.kheader h2 span")?.text()?.trim().orEmpty(),
            loggedIn = isLoggedIn(doc),
        )
    }

    // ---------- Forumindex en categorieën ----------

    fun parseIndex(html: String, url: String): List<Section> = parseIndex(document(html, url), url)

    fun parseIndex(doc: Document, @Suppress("UNUSED_PARAMETER") url: String): List<Section> {
        return doc.select("div.kblock[class*=kcategories-]").mapNotNull { block ->
            val head = block.selectFirst("div.kheader h1 a, div.kheader h2 a") ?: return@mapNotNull null
            val cats = categoryRows(block.select("table.kblocktable tr[id^=kcat]"))
            if (cats.isEmpty()) null else Section(head.text(), head.url("href"), cats)
        }
    }

    private fun categoryRows(rows: List<Element>): List<Category> = rows.mapNotNull { row ->
        val link = row.selectFirst("div.kthead-title a") ?: return@mapNotNull null
        val last = row.selectFirst("div.klatest-subject a")
        Category(
            name = link.text(),
            url = link.url("href"),
            description = row.selectFirst("div.kthead-desc")?.text().orEmpty(),
            topics = row.selectFirst("span.kcat-topics-number")?.text().orEmpty(),
            replies = row.selectFirst("span.kcat-replies-number")?.text().orEmpty(),
            lastTopic = last?.attr("title")?.substringAfter("onderwerp '")?.removeSuffix("'")?.ifBlank { null } ?: last?.text().orEmpty(),
            lastBy = row.selectFirst("div.klatest-subject-by a")?.text().orEmpty(),
            lastAgo = row.selectFirst("div.klatest-subject-by span[title]")?.attr("title").orEmpty(),
            lastUrl = last?.url("href"),
            children = row.select("div.kcc-subcat a, .kcc-table a[href]")
                .filter { it.text().isNotBlank() && !it.attr("href").contains("#") }
                .map { it.text() to it.url("href") }
                .distinctBy { it.second },
        )
    }

    // ---------- Zoeken ----------

    fun parseSearch(html: String, url: String): SearchPage = parseSearch(document(html, url), url)

    fun parseSearch(doc: Document, @Suppress("UNUSED_PARAMETER") url: String): SearchPage {
        val block = doc.selectFirst("div.ksearchresult")
        val results = block?.select("table:has(> thead tr.ksth)")?.mapNotNull { t ->
            val title = t.selectFirst("div.kresult-title a, span.kmsgtitle a") ?: return@mapNotNull null
            val date = t.selectFirst("span.kdate")
            SearchResult(
                title = title.text(),
                url = title.url("href"),
                author = t.selectFirst("li.kpost-username a, li.kpost-username")?.text().orEmpty(),
                avatar = t.selectFirst("img.kavatar")?.url("src")?.let(::fixUrl),
                date = date?.text().orEmpty(),
                dateAgo = date?.attr("title").orEmpty(),
                snippetHtml = t.selectFirst("div.kmsgtext")?.let { el ->
                    val c = el.clone()
                    c.select("img").forEach { img -> if (isSmiley(img)) img.replaceWith(TextNode(smileyText(img))) else img.remove() }
                    c.select("div.kmsgtext-quote").remove()
                    c.select("div.kspoiler").forEach { it.replaceWith(TextNode("[spoiler]")) }
                    c.html()
                }.orEmpty(),
                category = t.selectFirst("div.resultcat a")?.text().orEmpty(),
            )
        }.orEmpty()
        val nav = block?.selectFirst("ul.kpagination")
        val current = nav?.selectFirst("span.pagenav")?.text()?.toIntOrNull() ?: 1
        val max = nav?.select(".pagenav")?.mapNotNull { it.text().toIntOrNull() }?.maxOrNull() ?: current
        val total = Regex("van (\\d+) resultaten").find(block?.text().orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: results.size
        return SearchPage(results, current, maxOf(current, max), total)
    }

    // ---------- Een onderwerp ----------

    fun parseTopic(html: String, url: String): TopicPage = parseTopic(document(html, url), url)

    fun parseTopic(doc: Document, url: String): TopicPage {
        val title = doc.selectFirst("div.kheader h1 span")?.text()?.removePrefix("Onderwerp:")?.trim()
            ?: doc.selectFirst("span.kmsgtitle")?.text().orEmpty()

        val posts = mutableListOf<Post>()
        // Elk bericht = een kop (div.kmsg-header) gevolgd door een table.kmsg.
        for (header in doc.select("div.kmsg-header")) {
            val table = header.nextElementSiblings().firstOrNull { it.tagName() == "table" && it.hasClass("kmsg") } ?: continue
            posts += parsePost(header, table)
        }

        val (page, total) = pagination(doc)
        val perPage = perPage(doc)
        val forum = pathwayForum(doc)
        if (posts.isEmpty() && doc.text().contains("Toegang geweigerd")) {
            throw ForumException("Toegang geweigerd")
        }
        return TopicPage(
            title = title,
            url = url,
            posts = posts,
            page = page,
            totalPages = total,
            perPage = perPage,
            replyUrl = findReplyUrl(doc),
            loggedIn = isLoggedIn(doc),
            readers = parseReaders(doc),
            forumName = forum?.text()?.trim().orEmpty(),
            forumUrl = forum?.url("href")?.let(::fixUrl),
            flags = topicFlags(doc),
        )
    }

    /**
     * Het formulier "Markeer alles als gelezen" op de forumindex (alleen ingelogd): actie + verborgen velden, met de
     * beveiligingscode van de site. Zoals gezien op 13 december 2026: POST naar /index.php/forum-125, task=markread.
     */
    fun markAllReadForm(doc: Document): PostForm? {
        val f = doc.selectFirst("form[name=markAllForumsRead]") ?: return null
        val fields = LinkedHashMap<String, String>()
        f.select("input[type=hidden]").forEach { if (it.attr("name").isNotBlank()) fields[it.attr("name")] = it.attr("value") }
        if (fields["task"] != "markread") return null
        return PostForm(postUrl = fixUrl(f.url("action")), fields = fields, subject = "")
    }

    /**
     * De knoppen Favoriet en Abonneer (zie [TopicFlags]). "task-unfavorite" en "task-unsubscribe" bevatten
     * "task-favorite" en "task-subscribe" niet, dus de twee standen zijn niet te verwarren.
     */
    /**
     * De knoppen van Kunena (knoppenbalk boven en onder een onderwerp of categorie). Alleen daar zoeken: een link in
     * een bericht kan hetzelfde adres hebben, maar niet deze klasse in deze balk (veiligheidscheck 13 december 2026, V-02).
     */
    private fun toolbarButton(doc: Document, hrefPart: String): Element? =
        doc.select("td.klist-actions-forum a.kicon-button, div.kmessage-buttons-row a.kicon-button")
            .firstOrNull { it.attr("href").contains(hrefPart) }

    fun topicFlags(doc: Document): TopicFlags {
        fun find(kind: String): Pair<String, Boolean>? {
            toolbarButton(doc, "/task-un$kind")?.let { return fixUrl(it.url("href")) to true }
            return toolbarButton(doc, "/task-$kind")?.let { fixUrl(it.url("href")) to false }
        }
        val fav = find("favorite")
        val sub = find("subscribe")
        return TopicFlags(fav?.first, fav?.second == true, sub?.first, sub?.second == true)
    }

    /** Laatste categorie in het kruimelpad (het element vóór het onderwerp zelf). */
    private fun pathwayForum(doc: Document): Element? {
        val links = doc.selectFirst("div.kforum-pathway")?.select("div.path-element a[href], div.path-element-first a[href]").orEmpty()
        return if (links.size >= 2) links[links.size - 2] else null
    }

    /**
     * Het blok "Wie leest er mee?" boven een onderwerp: een kop met daarna de namen
     * (links naar profielen). Alleen aanwezig als je bent ingelogd.
     */
    fun parseReaders(doc: Document): List<OnlineMember>? {
        val heading = doc.getElementsContainingOwnText("Wie leest er mee").firstOrNull() ?: return null
        val links = mutableListOf<Element>()
        // De namen staan in de elementen direct na de kop (of na het blok waar de kop in staat).
        var anchor: Element? = heading
        while (anchor != null && anchor.nextElementSibling() == null) anchor = anchor.parent()
        var el = anchor?.nextElementSibling()
        while (el != null && links.size < 500) {
            if (el.hasClass("klist-actions") || el.hasClass("kblock") || el.selectFirst("table.kmsg, div.kmsg-header") != null) break
            val found = if (isProfileLink(el)) listOf(el) else el.select("a[href]").filter { isProfileLink(it) }
            if (found.isEmpty()) break
            links += found
            el = el.nextElementSibling()
        }
        // Soms staan de namen in hetzelfde element als de kop.
        if (links.isEmpty()) links += heading.parent()?.select("a[href]")?.filter { isProfileLink(it) }.orEmpty()
        return links.map { a -> OnlineMember(a.text().trim(), fixUrl(a.url("href")), roleOf(a)) }
            .filter { it.name.isNotBlank() }
            .distinctBy { it.name }
    }

    private fun isProfileLink(a: Element): Boolean =
        a.tagName() == "a" && (a.className().contains("kwho-") ||
            a.attr("href").let { it.contains("mijn-profiel") || it.contains("mijn-gegevens") || it.contains("comprofiler") || it.contains("/profile") })

    private fun roleOf(a: Element): MemberRole = when {
        a.hasClass("kwho-admin") -> MemberRole.ADMIN
        a.hasClass("kwho-globalmoderator") -> MemberRole.GLOBAL_MODERATOR
        a.hasClass("kwho-moderator") -> MemberRole.MODERATOR
        a.hasClass("kwho-banned") -> MemberRole.BANNED
        else -> MemberRole.USER
    }

    private fun parsePost(header: Element, table: Element): Post {
        val id = header.selectFirst("span[class^=kmsg-id] a[id]")?.id()
            ?: header.selectFirst("span[class^=kmsg-id] a")?.text()?.removePrefix("#").orEmpty()
        val dateEl = header.selectFirst("span.kmsgdate")
        val textEl = table.selectFirst("div.kmsgtext")
        val attachments = table.select("div.kmsgattach ul.kfile-attach li").mapNotNull { li ->
            val a = li.selectFirst("a[href]") ?: return@mapNotNull null
            Attachment(
                url = fixUrl(a.url("href")),
                thumb = li.selectFirst("img")?.url("src")?.let(::fixUrl),
                name = a.attr("title").ifBlank { a.text() }.trim(),
            )
        }
        return Post(
            id = id,
            author = table.selectFirst("li.kpost-username a, li.kpost-username")?.text().orEmpty(),
            avatar = table.selectFirst("li.kpost-avatar img")?.url("src")?.takeIf { it.isNotBlank() }?.let(::fixUrl),
            rank = table.selectFirst("li.kpost-userrank")?.text().orEmpty(),
            postCount = table.selectFirst("li.kpost-userposts")?.text()?.substringAfter(":")?.trim().orEmpty(),
            online = table.selectFirst("span.kbuttononline-yes") != null,
            date = dateEl?.text().orEmpty(),
            dateAgo = dateEl?.attr("title").orEmpty(),
            title = header.selectFirst("span.kmsgtitle")?.text().orEmpty(),
            blocks = textEl?.let { contentBlocks(it) } ?: emptyList(),
            attachments = attachments,
            plainText = textEl?.let { plainText(it) }.orEmpty(),
            editUrl = actionLink(table, "edit"),
            deleteUrl = actionLink(table, "delete"),
            reportUrl = table.selectFirst("a[href*=/report/]")?.url("href")?.takeIf { it.isNotBlank() },
            deleted = table.hasClass("kdeleted"),
        )
    }

    /** Knop onder een bericht (Bewerk, Verwijder), herkenbaar aan het span erin. */
    private fun actionLink(table: Element, kind: String): String? =
        table.select("a[href]").firstOrNull { it.selectFirst("span.$kind") != null }?.url("href")?.takeIf { it.isNotBlank() }

    /** Je eigen avatar uit het blok "Welkom, …" bovenaan forumpagina's (alleen als je bent ingelogd). */
    fun myAvatar(doc: Document): String? =
        doc.select("#kprofilebox img, table.kprofilebox img, td.kprofileboxcnt img")
            .map { it.url("src") }
            .firstOrNull { it.isNotBlank() && !it.contains("/media/kunena/") }
            ?.let(::fixUrl)

    /** Avatar van [username] bij een zoekresultaat (reserve als het welkomstblok er niet is). */
    fun avatarOf(html: String, username: String): String? {
        val doc = Jsoup.parse(html, BASE)
        return doc.select("a.kwho-user, a[class^=kwho-]").firstOrNull { a ->
            a.selectFirst("img.kavatar") != null && a.attr("href").substringAfterLast('/').substringAfter('-').equals(username, true)
                || a.attr("title").contains("$username's", true) && a.selectFirst("img.kavatar") != null
        }?.selectFirst("img.kavatar")?.url("src")?.let(::fixUrl)
    }

    /** Ingelogd als de pagina geen inlogformulier met wachtwoordveld meer toont. */
    /**
     * Ingelogd? Op forumpagina's via het profielblok van het forum: een gast krijgt daar "Welkom, Gasten"
     * (div.k_guest). Dat werkt ook als alleen het forumgedeelte is opgehaald, waar het inlogveld van de
     * website niet in staat. Op andere pagina's: geen inlogformulier met wachtwoordveld meer.
     */
    fun isLoggedIn(doc: Document): Boolean {
        if (doc.selectFirst("#kprofilebox") != null) return doc.selectFirst("div.k_guest") == null
        return doc.selectFirst("input[name=passwd]") == null && doc.selectFirst("body") != null &&
            doc.select("div.kmsg-header, table#kflattable, form").isNotEmpty()
    }

    fun isLoggedIn(html: String): Boolean = quickLoggedIn(html) ?: isLoggedIn(Jsoup.parse(html, BASE))

    private val PROFILE_BOX = Regex("""(?<![\w-])id\s*=\s*["']kprofilebox["']""")
    private val GUEST_CLASS = Regex("""(?<![\w-])class\s*=\s*["'][^"']*\bk_guest\b""")

    /**
     * Zelfde regel als [isLoggedIn], maar direct op de tekst: zonder de hele pagina in te lezen (dat kost
     * op een tablet 50-150 ms). null als de pagina geen profielblok van het forum heeft.
     */
    fun quickLoggedIn(html: String): Boolean? =
        if (!PROFILE_BOX.containsMatchIn(html)) null else !GUEST_CLASS.containsMatchIn(html)

    /** Wat een forumpagina over je sessie zegt: ingelogd, ongelezen privéberichten en je eigen avatar. */
    data class SessionInfo(val loggedIn: Boolean, val pmUnread: Int?, val avatar: String?)

    fun sessionInfo(doc: Document): SessionInfo {
        val loggedIn = isLoggedIn(doc)
        return SessionInfo(loggedIn, if (loggedIn) pmUnread(doc) else null, if (loggedIn) myAvatar(doc) else null)
    }

    /** Leest een pagina in. Gebeurt per opgehaalde pagina maar één keer; alles wordt uit dat ene document gehaald. */
    fun document(html: String, url: String = BASE): Document = Jsoup.parse(html, url)

    /** De knop "Reageer" bovenaan het onderwerp; die is er alleen als je bent ingelogd. */
    private fun findReplyUrl(doc: Document): String? {
        fun pick(els: List<Element>) = els.firstOrNull { !it.attr("href").contains("quote") }?.url("href")
        return pick(doc.select("table.klist-actions a[href*=/reply]")) ?: pick(doc.select("a[href*=/reply]"))
    }

    private fun pagination(doc: Document): Pair<Int, Int> {
        val nav = doc.selectFirst("td.klist-pages-all ul.kpagination") ?: return 1 to 1
        val current = nav.selectFirst("span.pagenav")?.text()?.toIntOrNull() ?: 1
        val max = nav.select(".pagenav").mapNotNull { it.text().toIntOrNull() }.maxOrNull() ?: current
        return current to maxOf(current, max)
    }

    /** Aantal berichten per pagina, afgeleid uit de ?start= van pagina 2. */
    private fun perPage(doc: Document, default: Int = 25): Int {
        val nav = doc.selectFirst("td.klist-pages-all ul.kpagination") ?: return default
        for (a in nav.select("a.pagenav")) {
            val n = a.text().toIntOrNull() ?: continue
            val start = Regex("[?&]start=(\\d+)").find(a.attr("href"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (n > 1 && start > 0) return start / (n - 1)
        }
        return default
    }

    // ---------- Inhoud van een bericht ----------

    private val SMILEYS = mapOf(
        "smile" to "🙂", "grin" to "😁", "laughing" to "😆", "wink" to "😉", "silly" to "😜",
        "tongue" to "😛", "sad" to "🙁", "angry" to "😠", "blink" to "😳", "blush" to "😊",
        "cheerful" to "😄", "cool" to "😎", "devil" to "😈", "dizzy" to "😵", "ermm" to "😕",
        "kissing" to "😘", "pinch" to "🤏", "shocked" to "😲", "sick" to "🤢", "sideways" to "🙃",
        "unsure" to "🤔", "w00t" to "🤩", "wassat" to "😮", "whistling" to "😗", "woohoo" to "🥳",
        "alien" to "👽", "angel" to "😇", "pouty" to "😤", "heart" to "❤️", "unhappy" to "😞",
        "crying" to "😢", "kiss" to "😘", "tongueout" to "😛", "evil" to "😈",
        // Privéberichten (uddeIM): emoticon_<naam>.gif
        "emoticon_smile" to "🙂", "emoticon_sad" to "🙁", "emoticon_tongue" to "😛", "emoticon_crossed" to "🤐",
        "emoticon_angry" to "😠", "emoticon_blush" to "😊", "emoticon_cool" to "😎", "emoticon_heart" to "❤️",
        "emoticon_kiss" to "😘", "emoticon_laughing" to "😄", "emoticon_shocked" to "😮", "emoticon_wink" to "😉",
        "emoticon_wondering" to "🤔",
    )

    private fun isSmiley(img: Element) =
        img.hasClass("bbcode_smiley") || img.attr("src").contains("/emoticons/") ||
            (img.attr("src").contains("/com_uddeim/") && img.attr("src").substringAfterLast('/').startsWith("emoticon_"))

    /** Plaatjes van de smileys van de privéberichten (uddeIM). */
    private const val PM_SMILEY_BASE = "https://zeilersforum.nl/components/com_uddeim/templates/default/images/"

    /**
     * De smileys van de privéberichten (uddeIM), zoals de smileybalk op de site ze invoegt (nagegaan december 2026).
     * Het antwoordformulier onder een bericht heeft geen smileybalk, daarom een vaste lijst.
     */
    val PM_SMILEYS: List<Smiley> = listOf(
        ":)" to "smile", ":(" to "sad", ":P" to "tongue", ":x" to "crossed", ":angry:" to "angry",
        ":blush:" to "blush", "B)" to "cool", ":*" to "heart", ":kiss:" to "kiss", ":laugh:" to "laughing",
        ":ohmy:" to "shocked", ";)" to "wink", ":?" to "wondering",
    ).map { (code, name) -> Smiley(code, "${PM_SMILEY_BASE}emoticon_$name.gif") }

    /**
     * uddeIM schrijft opmaak anders dan het forum: vet/cursief/onderstreept als `span style`, grootte als `font size`,
     * en voor een [img] met https zet het er nog eens http:// voor. Hier omgezet naar wat de weergave kent.
     */
    fun normalizePmBody(body: Element): Element {
        val root = body.clone()
        root.select("span[style]").forEach { span ->
            val style = span.attr("style").lowercase().replace(" ", "")
            val tag = when {
                "font-weight:bold" in style -> "b"
                "font-style:italic" in style -> "i"
                "text-decoration:underline" in style -> "u"
                else -> null
            }
            if (tag != null) { span.tagName(tag); span.removeAttr("style") }
        }
        root.select("font[size]").forEach { font ->
            val size = font.attr("size").filter { it.isDigit() }.toIntOrNull() ?: 3
            when {
                size <= 2 -> { font.tagName("small"); font.removeAttr("size") }
                size >= 4 -> { font.tagName("big"); font.removeAttr("size") }
                else -> font.unwrap()
            }
        }
        root.select("img[src]").forEach { img ->
            // Eerst "http://https://" herstellen, daarna http als https tonen (de app haalt niets via http, en de app
            // zet een afbeelding zonder "https://" in een privébericht, waar uddeIM "http://" voor zet).
            img.attr("src", img.attr("src").replace(Regex("^http://(https?://)"), "$1").replace(Regex("^http:/{2,}"), "https://"))
        }
        return root
    }

    private fun smileyText(img: Element): String {
        val name = img.attr("src").substringAfterLast('/').substringBeforeLast('.').lowercase()
        return SMILEYS[name] ?: img.attr("alt").ifBlank { img.attr("title") }
    }

    /** De HTML uit het antwoord van het voorbeeld ({"preview": "…"}), of null (bijv. niet ingelogd: "[]"). */
    fun previewHtml(json: String): String? = runCatching {
        kotlinx.serialization.json.Json.parseToJsonElement(json)
            .let { it as? kotlinx.serialization.json.JsonObject }
            ?.get("preview")
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
    }.getOrNull()

    /** Opgemaakte tekst van het voorbeeld als blokken, zoals een bericht in een onderwerp. */
    fun previewBlocks(html: String): List<Block> = contentBlocks(Jsoup.parseBodyFragment(html, BASE).body())

    private val TAG = Regex("<[^>]*>")

    /** Eigen titel van een spoiler, of null bij de standaardtitel van de site ("Waarschuwing: Spoiler!"). */
    private fun spoilerTitle(sp: Element): String? =
        sp.selectFirst("span.kspoiler-title")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() && !it.contains("Spoiler!", ignoreCase = true) }
    private val QUOTE_AUTHOR = Regex("^(.+?)\\s+(schreef|wrote)\\s*:?\\s*$")

    /** Naam uit "brambo schreef :" (de kop die Kunena boven een citaat zet), of null. */
    internal fun quoteAuthor(b: Element): String? =
        QUOTE_AUTHOR.find(b.text().trim())?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /** Of (vereenvoudigde) HTML zichtbare tekst bevat. */
    internal fun hasText(html: String): Boolean =
        org.jsoup.parser.Parser.unescapeEntities(html.replace(TAG, ""), false).isNotBlank()

    /** Genummerde lijst als losse regels "1. …", "2. …" (de weergave kent geen nummers bij <ol>). */
    private fun numberList(ol: Element) {
        ol.children().filter { it.tagName() == "li" }.forEachIndexed { i, li ->
            li.tagName("div")
            li.prependText("${i + 1}. ")
        }
        ol.tagName("div")
    }

    fun contentBlocks(root: Element): List<Block> {
        val out = mutableListOf<Block>()
        val buf = StringBuilder()

        fun flush() {
            val html = buf.toString()
                .replace(Regex("^(\\s|<br\\s*/?>)+"), "")
                .replace(Regex("(\\s|<br\\s*/?>)+$"), "")
            if (hasText(html)) out += Block.Text(html)
            buf.setLength(0)
        }

        fun containsBlock(el: Element): Boolean =
            el.select("img").any { !isSmiley(it) } || el.selectFirst("iframe, div.kmsgtext-quote, div.uddeim-replyquote, blockquote, div.kspoiler") != null

        fun walk(node: Node, link: String?) {
            when (node) {
                is TextNode -> buf.append(org.jsoup.nodes.Entities.escape(node.wholeText.replace(Regex("[\\t\\r\\n]+"), " ")))
                is Element -> when {
                    node.tagName() == "img" && isSmiley(node) -> buf.append(smileyText(node))
                    node.tagName() == "img" -> {
                        flush()
                        val src = node.url("src")
                        if (src.isNotBlank()) out += Block.Image(fixUrl(src), link?.let(::fixUrl))
                    }
                    node.tagName() == "iframe" -> {
                        flush()
                        out += Block.Video(videoUrl(node.url("src")))
                    }
                    node.hasClass("kspoiler") -> {
                        flush()
                        out += Block.Spoiler(spoilerTitle(node), contentBlocks(node.selectFirst("div.kspoiler-content") ?: node))
                    }
                    // "X schreef :" vlak boven een citaat: wordt de kop van dat citaat (zie hieronder).
                    node.tagName() == "b" && quoteAuthor(node) != null && node.nextElementSibling()?.hasClass("kmsgtext-quote") == true -> Unit
                    node.hasClass("kmsgtext-quote") || node.hasClass("uddeim-replyquote") || node.tagName() == "blockquote" -> {
                        flush()
                        val author = node.previousElementSibling()?.takeIf { it.tagName() == "b" }?.let(::quoteAuthor)
                        out += Block.Quote(contentBlocks(node), author)
                    }
                    node.tagName() in setOf("script", "style") -> Unit
                    node.tagName() == "table" -> {
                        flush()
                        table(node)?.let { out += it }
                    }
                    node.tagName() == "a" && containsBlock(node) -> {
                        val href = node.url("href")
                        node.childNodes().forEach { walk(it, href.ifBlank { link }) }
                    }
                    containsBlock(node) -> {
                        if (node.isBlock) buf.append("<br>")
                        node.childNodes().forEach { walk(it, link) }
                        if (node.isBlock) buf.append("<br>")
                    }
                    else -> {
                        // Gewone inline/blokopmaak: links absoluut maken en als HTML doorgeven.
                        val copy = node.clone()
                        copy.select("a[href]").forEach { it.attr("href", it.url("href")) }
                        if (copy.tagName() == "a") copy.attr("href", node.url("href"))
                        copy.select("img").forEach { img ->
                            if (isSmiley(img)) img.replaceWith(TextNode(smileyText(img))) else img.remove()
                        }
                        // De weergave (fromHtml) toont ook bij <ol> bolletjes: de nummers zelf ervoor zetten.
                        copy.select("ol").forEach(::numberList)
                        if (copy.isBlock && copy.tagName() == "div") {
                            buf.append(copy.html()).append("<br>")
                        } else {
                            buf.append(copy.outerHtml())
                        }
                    }
                }
            }
        }
        root.childNodes().forEach { walk(it, null) }
        flush()
        return out
    }

    /** Een HTML-tabel als [Block.Table]; geneste tabellen en foto's in cellen worden tekst. */
    private fun table(node: Element): Block.Table? {
        val rows = node.select("> tr, > thead > tr, > tbody > tr, > tfoot > tr").map { tr ->
            tr.children().filter { it.tagName() == "td" || it.tagName() == "th" }.flatMap { td ->
                val copy = td.clone()
                copy.select("a[href]").forEach { it.attr("href", it.url("href")) }
                copy.select("img").forEach { img ->
                    if (isSmiley(img)) img.replaceWith(TextNode(smileyText(img))) else img.remove()
                }
                copy.select("table").forEach { it.replaceWith(TextNode(it.text())) }
                val cell = Block.Cell(copy.html().trim(), td.tagName() == "th")
                List(td.attr("colspan").toIntOrNull()?.coerceIn(1, 20) ?: 1) { i -> if (i == 0) cell else Block.Cell("", cell.header) }
            }
        }.filter { it.isNotEmpty() }
        if (rows.isEmpty()) return null
        val width = rows.maxOf { it.size }
        return Block.Table(rows.map { r -> r + List(width - r.size) { Block.Cell("", false) } })
    }

    private fun videoUrl(src: String): String {
        val id = Regex("youtube(?:-nocookie)?\\.com/embed/([\\w-]+)").find(src)?.groupValues?.get(1)
        return if (id != null) "https://www.youtube.com/watch?v=$id" else src
    }

    fun plainText(root: Element): String {
        val copy = root.clone()
        copy.select("div.kmsgtext-quote, blockquote").remove()
        // Spoiler weer als BBCode, zodat hij in een citaat een spoiler blijft.
        copy.select("div.kspoiler").forEach { sp ->
            val t = spoilerTitle(sp)
            sp.replaceWith(TextNode("[spoiler" + (t?.let { "=$it" } ?: "") + "]" + (sp.selectFirst("div.kspoiler-content")?.text().orEmpty()) + "[/spoiler]"))
        }
        copy.select("img").forEach { if (isSmiley(it)) it.replaceWith(TextNode(smileyText(it))) else it.remove() }
        copy.select("br").append("\\n")
        copy.select("div, p, tr").prepend("\\n")
        copy.select("td + td, th + th, td + th, th + td").prepend(" | ")
        return copy.text().replace("\\n", "\n").lines().joinToString("\n") { it.trim() }
            .replace(Regex("\n{3,}"), "\n\n").trim()
    }

    // ---------- Privéberichten (uddeIM) ----------

    /** Aantal ongelezen privéberichten volgens de zijmodule "Prive Berichten", of null als die er niet is. */
    fun pmUnread(doc: Document): Int? {
        doc.selectFirst("#uddeim-modulenew, #uddeim-module")?.let { module ->
            val hasNew = module.selectFirst("img[src*=env_ani]") != null
            return if (!hasNew) 0 else module.select(".uddeim-module-row").size.coerceAtLeast(1)
        }
        // Alleen het forumgedeelte (zonder de module van de website): de link "Persoonlijke berichten" in het
        // profielblok, met "(N nieuw)" als er ongelezen berichten zijn. Zonder getal: onbekend (null), zodat de
        // teller niet ten onrechte op 0 springt; de pagina's van Berichten zelf werken hem dan bij.
        val link = doc.selectFirst("#kprofilebox a[href*=uddeim]") ?: return null
        return PM_COUNT.find(link.text())?.groupValues?.get(1)?.toIntOrNull()
    }

    private val PM_COUNT = Regex("""\((\d+)""")

    // ---------- Alleen het forumgedeelte (tmpl=component) ----------

    private val TMPL_BEFORE_PARAM = Regex("""(\?|&amp;|&)tmpl=component(?:&amp;|&)""")
    private val TMPL_AT_END = Regex("""(?:\?|&amp;|&)tmpl=component""")

    /**
     * Haalt "tmpl=component" uit de links van een pagina die als alleen het forumgedeelte is opgehaald
     * (bijvoorbeeld de paginanummers), zodat links en bewaarde pagina's er net zo uitzien als normaal.
     */
    fun withoutComponent(html: String): String =
        html.replace(TMPL_BEFORE_PARAM, "\$1").replace(TMPL_AT_END, "")

    fun pmUnread(html: String): Int? = pmUnread(Jsoup.parse(html, BASE))

    fun parsePmList(html: String, url: String): PmPage = parsePmList(document(html, url), url)

    fun parsePmList(doc: Document, @Suppress("UNUSED_PARAMETER") url: String): PmPage {
        if (doc.selectFirst("#uddeim") == null) {
            if (doc.selectFirst("input[name=passwd]") != null) throw NotLoggedInException()
            throw ForumException(pageError(doc) ?: "Privéberichten niet gevonden")
        }
        val rows = doc.select("#uddeim-overview tr").filter { tr ->
            tr.selectFirst("input[name=\"arcmes[]\"]")?.attr("value")?.matches(Regex("\\d+")) == true
        }
        val items = rows.map { tr ->
            val tds = tr.select("> td")
            val who = tds.getOrNull(2)?.selectFirst("a")
            val msg = tds.getOrNull(3)?.selectFirst("a")
            PmSummary(
                id = tr.selectFirst("input[name=\"arcmes[]\"]")!!.attr("value"),
                partner = who?.text() ?: tds.getOrNull(2)?.text().orEmpty(),
                partnerUrl = who?.url("href")?.let(::fixUrl),
                partnerOnline = tds.getOrNull(2)?.selectFirst("img[src*=icon_online]") != null,
                preview = (msg?.text() ?: tds.getOrNull(3)?.text()).orEmpty().trim(),
                date = tds.getOrNull(4)?.text()?.trim().orEmpty(),
                unread = tr.selectFirst("img[src*=/new_im]") != null,
            )
        }
        val nav = doc.selectFirst("#uddeim-pagenav")
        val current = nav?.selectFirst("span.pagenav")?.text()?.toIntOrNull()
            ?: nav?.select("span.pagenav")?.mapNotNull { it.text().toIntOrNull() }?.firstOrNull() ?: 1
        val pages = nav?.select(".pagenav")?.mapNotNull { it.text().toIntOrNull() }?.maxOrNull() ?: 1
        val total = nav?.selectFirst("a[href*=limit=]")?.attr("href")
            ?.let { Regex("limit=(\\d+)").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: items.size
        return PmPage(items, current, maxOf(current, pages), total)
    }

    fun parsePmTrash(html: String, url: String): PmPage = parsePmTrash(document(html, url))

    /**
     * De prullenbak van uddeIM: per rij "< naam" (ontvangen) of "> naam" (verstuurd), de eerste woorden,
     * wanneer verwijderd, en een link "terug zetten" (task=restore&messageid=…). Lezen kan pas na terugzetten.
     */
    fun parsePmTrash(doc: Document): PmPage {
        if (doc.selectFirst("#uddeim") == null) {
            if (doc.selectFirst("input[name=passwd]") != null) throw NotLoggedInException()
            throw ForumException(pageError(doc) ?: "Prullenbak niet gevonden")
        }
        val items = doc.select("#uddeim-overview tr").mapNotNull { tr ->
            val restore = tr.selectFirst("a[href*=task=restore]") ?: return@mapNotNull null
            val id = Regex("messageid=(\\d+)").find(restore.attr("href"))?.groupValues?.get(1) ?: return@mapNotNull null
            val tds = tr.select("> td")
            val who = tds.getOrNull(1)?.selectFirst("a")
            val raw = (who?.text() ?: tds.getOrNull(1)?.text()).orEmpty().trim()
            PmSummary(
                id = id,
                partner = raw.removePrefix("<").removePrefix(">").trim(),
                partnerUrl = who?.url("href")?.let(::fixUrl),
                partnerOnline = tds.getOrNull(1)?.selectFirst("img[src*=icon_online]") != null,
                preview = tds.getOrNull(2)?.text()?.trim().orEmpty(),
                date = tds.getOrNull(3)?.text()?.trim().orEmpty(),
                unread = tr.selectFirst("img[src*=/new_im]") != null,
                sent = raw.startsWith(">"),
            )
        }
        val nav = doc.selectFirst("#uddeim-pagenav")
        val current = nav?.selectFirst("span.pagenav")?.text()?.toIntOrNull() ?: 1
        val pages = nav?.select(".pagenav")?.mapNotNull { it.text().toIntOrNull() }?.maxOrNull() ?: 1
        return PmPage(items, current, maxOf(current, pages), items.size)
    }

    fun parsePm(html: String, url: String): PmMessage = parsePm(document(html, url), url)

    fun parsePm(doc: Document, url: String): PmMessage {
        val header = doc.selectFirst("div.uddeim-messageheader")
            ?: throw if (doc.selectFirst("input[name=passwd]") != null) NotLoggedInException()
            else ForumException(pageError(doc) ?: "Bericht niet gevonden")
        val fromBox = header.selectFirst("div.uddeim-messagefrom")
        val who = fromBox?.selectFirst("a")
        val date = fromBox?.let { box ->
            box.textNodes().map { it.text().trim() }.lastOrNull { it.isNotBlank() }
        }.orEmpty()
        val body = doc.selectFirst("div.uddeim-messagebody")
        val form = doc.selectFirst("form[name=sendeform]")?.let { f ->
            val fields = LinkedHashMap<String, String>()
            f.select("input[type=hidden]").forEach { if (it.attr("name").isNotBlank()) fields[it.attr("name")] = it.attr("value") }
            PostForm(postUrl = f.url("action"), fields = fields, subject = "", smileys = PM_SMILEYS)
        }
        return PmMessage(
            id = Regex("messageid=(\\d+)").find(url)?.groupValues?.get(1).orEmpty(),
            partner = who?.text().orEmpty(),
            partnerUrl = who?.url("href")?.let(::fixUrl),
            avatar = header.selectFirst("img.uddeim-tn")?.url("src")?.let(::fixUrl),
            date = date,
            blocks = body?.let { contentBlocks(linkifyPlainUrls(normalizePmBody(it))) }.orEmpty(),
            replyForm = form,
            plainText = body?.let { plainText(it) }.orEmpty(),
        )
    }

    /** Losse adressen in platte tekst (www.… of http(s)://…), zonder het leesteken erachter. */
    private val plainUrl = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"']+""")

    /**
     * uddeIM zet adressen in een privébericht niet om in links, ook niet op de site. Hier gebeurt dat alsnog, alleen
     * in tekst die nog geen link is. Openen gaat daarna via de gewone regels (alleen https/http/mailto, forumlinks
     * alleen naar onderwerpen).
     */
    fun linkifyPlainUrls(root: Element): Element {
        val nodes = mutableListOf<TextNode>()
        root.traverse { node, _ -> if (node is TextNode && generateSequence(node.parent()) { it.parent() }.none { (it as? Element)?.normalName() == "a" }) nodes += node }
        for (tn in nodes) {
            val text = tn.wholeText
            val matches = plainUrl.findAll(text).toList()
            if (matches.isEmpty()) continue
            val parts = mutableListOf<org.jsoup.nodes.Node>()
            var pos = 0
            for (m in matches) {
                val url = m.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
                val start = m.range.first
                if (start > pos) parts += TextNode(text.substring(pos, start))
                val href = if (url.startsWith("www.", ignoreCase = true)) "https://$url" else url
                // add() in plaats van +=: een Element is ook een lijst (van zijn kinderen).
                parts.add(Element("a").attr("href", href).appendChild(TextNode(url)))
                pos = start + url.length
            }
            if (pos < text.length) parts += TextNode(text.substring(pos))
            parts.reversed().forEach { tn.after(it) }
            tn.remove()
        }
        return root
    }

    /** Het formulier voor een nieuw bericht. */
    fun pmNewForm(html: String, url: String): PostForm = pmNewForm(document(html, url), url)

    fun pmNewForm(doc: Document, @Suppress("UNUSED_PARAMETER") url: String): PostForm {
        val f = doc.selectFirst("form[name=sendeform]")
            ?: throw if (doc.selectFirst("input[name=passwd]") != null) NotLoggedInException()
            else ForumException(pageError(doc) ?: "Formulier niet gevonden")
        val fields = LinkedHashMap<String, String>()
        f.select("input[type=hidden]").forEach { if (it.attr("name").isNotBlank()) fields[it.attr("name")] = it.attr("value") }
        return PostForm(postUrl = f.url("action"), fields = fields, subject = "", smileys = PM_SMILEYS)
    }

    /**
     * Na verzenden: geslaagd als het schrijfformulier niet opnieuw met onze tekst wordt getoond.
     * Geeft een foutmelding terug, of null als het gelukt is.
     */
    fun pmSendError(html: String, sentText: String): String? = pmSendError(document(html), sentText)

    /** Melding als het forum het verzenden niet herkenbaar bevestigt: dan blijft de tekst staan (broncodereview iOS, 05). */
    const val PM_SEND_UNSURE = "Niet zeker of het bericht is verzonden. Kijk bij Verzonden voordat je het opnieuw stuurt."

    /**
     * Na verzenden toont het forum een melding van Joomla: "Bericht is verzonden" (gezien op 11 december 2026). Alleen
     * dan geldt het bericht als verzonden; bij een onbekende pagina is het onzeker.
     */
    fun pmSendConfirmed(doc: Document): Boolean {
        // Een foutmelding van Joomla telt nooit als bevestiging, ook niet als er "verzonden" in staat.
        if (doc.selectFirst("#system-message .alert-error, #system-message .alert-danger, #system-message .alert-warning") != null) return false
        return doc.select("#system-message .alert-message, #system-message-container .alert-message").any { el ->
            val t = " " + el.text().lowercase() + " "
            (t.contains("verzonden") || t.contains(" sent")) && !t.contains(" niet ") && !t.contains(" not ")
        }
    }

    /** Fout bij verzenden, of [PM_SEND_UNSURE] als het forum het niet bevestigt; null als het gelukt is. */
    fun pmSendResult(doc: Document, sentText: String): String? =
        pmSendError(doc, sentText) ?: if (pmSendConfirmed(doc)) null else PM_SEND_UNSURE

    fun pmSendError(doc: Document, sentText: String): String? {
        val area = doc.selectFirst("form[name=sendeform] textarea[name=pmessage]")
        if (area != null && area.text().trim().isNotEmpty() && sentText.trim().startsWith(area.text().trim().take(20))) {
            val msg = doc.select("#uddeim-m .uddeim-error, #uddeim-m div[style*=color], #uddeim-m b, #uddeim-m strong")
                .map { it.text().trim() }.firstOrNull { it.length > 5 }
            return msg ?: "Bericht niet verzonden"
        }
        if (doc.selectFirst("input[name=passwd]") != null && doc.selectFirst("#uddeim") == null) return "Je bent niet (meer) ingelogd"
        return null
    }

    // ---------- Formulieren ----------

    /** Verborgen velden en actie van het inlogformulier (Community Builder). */
    fun loginForm(html: String): Pair<String, LinkedHashMap<String, String>>? {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst("form.cbLoginForm, form#login-form") ?: return null
        if (form.selectFirst("input[name=passwd]") == null) return null
        val fields = LinkedHashMap<String, String>()
        form.select("input[type=hidden]").forEach { fields[it.attr("name")] = it.attr("value") }
        return form.url("action").ifBlank { "$BASE/index.php/cb-login" } to fields
    }

    /**
     * Het uitlogformulier van Community Builder (of Joomla), zoals het voor een ingelogd lid op de pagina staat:
     * actie en verborgen velden (met het beveiligingstoken). Null als er geen is (bijvoorbeeld als gast).
     */
    fun logoutForm(html: String): Pair<String, LinkedHashMap<String, String>>? {
        val doc = Jsoup.parse(html, BASE)
        val form = doc.selectFirst("form.cbLogoutForm")
            ?: doc.select("form").firstOrNull {
                it.selectFirst("input[name=op2][value=logout], input[name=view][value=logout], input[name=task][value=user.logout]") != null
            }
            ?: return null
        if (form.selectFirst("input[name=passwd]") != null) return null
        val fields = LinkedHashMap<String, String>()
        form.select("input[type=hidden]").forEach { if (it.attr("name").isNotEmpty()) fields[it.attr("name")] = it.attr("value") }
        return form.url("action").ifBlank { "$BASE/index.php/cb-login" } to fields
    }

    fun loginError(html: String): String? =
        Jsoup.parse(html).selectFirst("div.alert-error div.alert-message, div.alert-message")?.text()

    /**
     * Het berichtformulier van Kunena (voor een reactie of een nieuw onderwerp).
     * Neemt verborgen velden en de gekozen waarden van keuzelijsten over.
     */
    fun postForm(html: String, url: String, fallbackSubject: String): PostForm = postForm(document(html, url), url, fallbackSubject)

    fun postForm(doc: Document, url: String, fallbackSubject: String): PostForm {
        val form = doc.selectFirst("form#postform, form[name=postform]")
            ?: doc.select("form").firstOrNull { it.selectFirst("textarea[name=message]") != null }
            ?: throw when {
                // Gast: inlogveld van de website, of (alleen forumgedeelte) "Welkom, Gasten" in het profielblok.
                doc.selectFirst("input[name=passwd]") != null || doc.selectFirst("div.k_guest") != null -> NotLoggedInException()
                else -> ForumException(pageError(doc) ?: "Formulier niet gevonden")
            }
        val fields = LinkedHashMap<String, String>()
        form.select("input[type=hidden]").forEach { if (it.attr("name").isNotBlank()) fields[it.attr("name")] = it.attr("value") }
        form.select("select[name]").forEach { sel ->
            val name = sel.attr("name")
            if (name.endsWith("[]")) return@forEach
            val opt = sel.selectFirst("option[selected]") ?: sel.selectFirst("option:not([disabled])")
            if (opt != null && name !in fields) fields[name] = opt.attr("value")
        }
        form.select("input[type=radio][checked], input[type=checkbox][checked]").forEach {
            if (it.attr("name").isNotBlank() && it.attr("name") !in fields) fields[it.attr("name")] = it.attr("value")
        }
        val subject = form.selectFirst("input[name=subject]")?.attr("value")?.takeIf { it.isNotBlank() } ?: fallbackSubject
        // Net als de oorspronkelijke app wordt naar de URL van het formulier zelf gepost.
        val message = form.selectFirst("textarea[name=message]")?.wholeText().orEmpty()
        val subjectEditable = form.selectFirst("input[name=subject]:not([type=hidden])")?.hasAttr("disabled") != true
        val attachments = form.select("li.kattachment-old").mapNotNull { li ->
            val id = li.selectFirst("input[type=checkbox][name^='attachment[']")?.attr("name")
                ?.substringAfter('[')?.substringBefore(']')?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val link = li.selectFirst("a[href]:not(.kattachment-insert)")
            FormAttachment(
                id = id,
                name = li.selectFirst("input[type=hidden][name='attachments[$id]']")?.attr("value")?.takeIf { it.isNotBlank() }
                    ?: link?.attr("title").orEmpty(),
                url = link?.url("href")?.let(::fixUrl).orEmpty(),
                thumb = li.selectFirst("img")?.url("src")?.takeIf { it.isNotBlank() }?.let(::fixUrl),
            )
        }
        // De smileybalk: plaatjes die bij een tik hun code invoegen (kbbcode.insert), met de code in alt.
        val smileys = doc.select("img[onclick*=kbbcode]").mapNotNull { img ->
            val code = img.attr("alt").trim().ifBlank { img.attr("title").trim() }
            val src = img.url("src")
            if (code.isBlank() || src.isBlank()) null else Smiley(code, fixUrl(src))
        }.distinctBy { it.code }
        return PostForm(
            postUrl = url, fields = fields, subject = subject, message = message,
            subjectEditable = subjectEditable, attachments = attachments, smileys = smileys,
        )
    }

    fun replyForm(html: String, url: String, fallbackSubject: String): ReplyForm = postForm(html, url, fallbackSubject)

    /** "Bericht succesvol geplaatst" na een reactie, "Bericht succesvol bijgewerkt." na bewerken. */
    fun replySucceeded(html: String): Boolean =
        Regex("""succesvol\s+(geplaatst|bijgewerkt|bewerkt|gewijzigd|opgeslagen)""", RegexOption.IGNORE_CASE).containsMatchIn(html)

    /**
     * Na bewerken toont de site een andere melding dan na een reactie. Gelukt als die melding er is,
     * of als er geen foutmelding staat en het bewerkformulier niet opnieuw wordt getoond.
     */
    fun editSucceeded(html: String): Boolean {
        if (replySucceeded(html)) return true
        val doc = Jsoup.parse(html)
        // Let op: onder een onderwerp staat ook een snel-reageervak met textarea[name=message].
        return doc.selectFirst("div.alert-error, dd.error, dl#system-message dd.error") == null &&
            doc.selectFirst("form#postform") == null && doc.selectFirst("input[name=passwd]") == null
    }

    /** Foutmelding na "Verwijder", of null als het bericht weg is. */
    fun deleteError(html: String): String? {
        if (Regex("""succesvol\s+verwijderd|is\s+verwijderd""", RegexOption.IGNORE_CASE).containsMatchIn(html)) return null
        return Jsoup.parse(html).selectFirst("div.alert-error div.alert-message, div.alert-error")?.text()?.takeIf { it.isNotBlank() }
    }

    /**
     * Het meldformulier ("Rapporteren aan moderator"): adres en verborgen velden (onderwerp, bericht en het
     * beveiligingstoken). De reden en je toelichting komen erbij in de velden "reason" en "text".
     */
    fun reportForm(html: String, url: String): Pair<String, Map<String, String>>? {
        val form = Jsoup.parse(html, url).selectFirst("form.kform-report") ?: return null
        val fields = LinkedHashMap<String, String>()
        form.select("input[type=hidden][name]").forEach { fields[it.attr("name")] = it.attr("value") }
        return form.url("action").ifBlank { url } to fields
    }

    /** Melding gelukt? Een foutmelding van de site, of null als alles goed ging. */
    fun reportError(html: String): String? =
        Jsoup.parse(html).selectFirst("div.alert-error, div.alert-danger")?.text()?.takeIf { it.isNotBlank() }

    /**
     * Wacht het bericht op goedkeuring door een moderator (zoals in "Te koop aangeboden")? Dan de melding van het forum
     * zelf; anders null. Het bericht staat dan nog niet in het onderwerp (13 december 2026).
     */
    fun pendingReview(html: String): String? {
        val doc = Jsoup.parse(html)
        val review = Regex("""moderator""", RegexOption.IGNORE_CASE)
        // Zonder het sluitkruisje en de kop ("Bericht") van het meldvak; de kortste treffer is de melding zelf.
        // Echte tekst (13 december 2026): "Bericht succesvol geplaatst. Het wordt beoordeeld door een moderator
        // voordat het wordt gepubliceerd op het forum."
        doc.select("div.alert-message, dl#system-message dd, #system-message-container .alert, div.alert, div.kmessage")
            .map { el -> el.clone().apply { select("button, a.close, .close, h4, .alert-heading").remove() }.text().trim().trimStart('×', ' ') }
            .filter { it.isNotEmpty() && review.containsMatchIn(it) && it.length < 400 }
            .minByOrNull { it.length }
            ?.let { return it }
        val loose = Regex("""succesvol\s+geplaatst[^<]{0,200}moderator[^<]{0,200}""", RegexOption.IGNORE_CASE).find(html)
        return loose?.value?.trim()
    }

    fun pageError(html: String): String? = pageError(Jsoup.parse(html))

    fun pageError(doc: Document): String? =
        doc.selectFirst("div.alert-error div.alert-message, div.alert-error, div.alert-message")?.text()

    // ---------- Hulpfuncties ----------

    /**
     * Volledig adres uit een attribuut (href, src, action). Jsoups absUrl() is op Android traag, zo'n
     * 0,6 ms per link, omdat het telkens adressen via java.net.URL ontleedt; een pagina heeft er honderden.
     * De links van het forum zijn vrijwel altijd al volledig of beginnen met "/", en dan is samenvoegen
     * genoeg. Alle andere vormen gaan nog gewoon via absUrl().
     */
    fun Element.url(attr: String): String {
        val v = attr(attr).trim()
        return when {
            v.isEmpty() -> absUrl(attr)  // zoals Jsoup: leeg = het adres van de pagina zelf (of "" zonder attribuut)
            v.startsWith("https://", ignoreCase = true) || v.startsWith("http://", ignoreCase = true) -> v
            v.startsWith("//") -> "https:$v"
            v.startsWith("/") -> BASE + v
            else -> absUrl(attr)
        }
    }

    fun topicId(url: String): String =
        Regex("/(\\d+)-[^/?#]*").findAll(url).lastOrNull()?.groupValues?.get(1) ?: url

    /**
     * Haalt ?start=, #anker en een "/unread" aan het eind weg. Een onderwerp met nieuwe berichten linkt in de
     * lijsten naar ".../onderwerp/unread"; die pagina negeert ?start= en toont altijd de pagina met het eerste
     * ongelezen bericht. Bleef dat in het basisadres staan, dan kwam bij het laden van de pagina erboven steeds
     * dezelfde pagina terug en kon je niet verder omhoog scrollen.
     */
    fun baseTopicUrl(url: String): String = url.substringBefore('#').substringBefore('?').removeSuffix("/").removeSuffix("/unread")

    fun startOf(url: String): Int =
        Regex("[?&]start=(\\d+)").find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun pageUrl(baseUrl: String, page: Int, perPage: Int): String =
        if (page <= 1) baseUrl else "$baseUrl?start=${(page - 1) * perPage}"

    private val COUNT = Regex("""^(\d+(?:[.,]\d+)?)\s*([KkMm]?)$""")

    /**
     * Een getal zoals de site het toont: "82", maar grote getallen afgekort ("10.1K" = 10.100, "1,2M").
     * Onleesbaar = 0.
     */
    fun count(text: String?): Int {
        val m = COUNT.matchEntire(text?.trim().orEmpty()) ?: return 0
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0
        val factor = when (m.groupValues[2].lowercase()) { "k" -> 1_000; "m" -> 1_000_000; else -> 1 }
        // Zonder K/M is een punt een duizendtal-scheiding ("1.234"); met K/M een decimaal ("10.1K").
        if (factor == 1) return m.groupValues[1].replace(".", "").replace(",", "").toIntOrNull() ?: 0
        return (n * factor).toInt()
    }

    /** Spaties in bijlagenamen e.d. coderen, http-links van het forum zelf naar https. */
    fun fixUrl(url: String): String =
        url.replace(" ", "%20")
            .replace("http://zeilersforum.nl", BASE)
            .replace("http://www.zeilersforum.nl", BASE)
            .replace("https://www.zeilersforum.nl", BASE)
}
