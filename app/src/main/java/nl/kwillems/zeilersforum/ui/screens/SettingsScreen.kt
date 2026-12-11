package nl.kwillems.zeilersforum.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import nl.kwillems.zeilersforum.ui.ForumLinks
import nl.kwillems.zeilersforum.data.ImageMode
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.BuildConfig
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.PostOrder
import nl.kwillems.zeilersforum.data.RecentPeriod
import nl.kwillems.zeilersforum.data.Settings
import nl.kwillems.zeilersforum.data.ThemeMode
import nl.kwillems.zeilersforum.ui.AppIcon
import nl.kwillems.zeilersforum.data.AppStyle
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.layout.layout
import androidx.compose.material3.SegmentedButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.ui.graphics.luminance

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: ZfApp, onBack: () -> Unit, onLogin: () -> Unit) {
    val s by app.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
    val user by app.forum.username.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var debugResult by remember { mutableStateOf<String?>(null) }
    var choosePeriod by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var appIcon by remember { mutableStateOf(AppIcon.current(ctx)) }
    val hidden by app.hiddenTopics.items.collectAsStateWithLifecycle()
    var showHidden by remember { mutableStateOf(false) }
    var chooseIcon by remember { mutableStateOf(false) }
    val ignoredUsers by app.ignoredUsers.items.collectAsStateWithLifecycle()
    var showIgnored by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun mailOrHint(subject: String, body: String = "") {
        if (!ForumLinks.mail(ctx, subject, body)) android.widget.Toast.makeText(
            ctx, "Er is geen e-mailapp ingesteld. Stuur je e-mail naar ${ForumLinks.CONTACT_EMAIL}.", android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Account verwijderen?") },
        text = {
            Text(
                "Stuur een e-mail aan ${ForumLinks.CONTACT_EMAIL} vanaf het adres dat bij je account hoort. De beheerders " +
                    "verwijderen je account binnen een maand. Je berichten blijven op het forum staan, maar zonder je naam.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                confirmDelete = false
                mailOrHint(
                    "Account verwijderen",
                    "Graag wil ik mijn account op zeilersforum.nl laten verwijderen.\n\nGebruikersnaam: ${user.orEmpty()}\n",
                )
            }) { Text("E-mail opstellen") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { confirmDelete = false; ForumLinks.open(ctx, ForumLinks.PRIVACY) }) { Text("Privacybeleid lezen") }
                TextButton(onClick = { confirmDelete = false }) { Text("Annuleer") }
            }
        },
    )

    if (showIgnored) AlertDialog(
        onDismissRequest = { showIgnored = false },
        title = { Text("Genegeerde leden") },
        text = {
            if (ignoredUsers.isEmpty()) Text("Je negeert niemand meer.")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                ignoredUsers.forEach { u ->
                    ListItem(
                        headlineContent = { Text(u.name) },
                        trailingContent = { TextButton(onClick = { app.ignoredUsers.unignore(u.name) }) { Text("Niet meer negeren") } },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { showIgnored = false }) { Text("Sluiten") } },
    )

    if (chooseIcon) AlertDialog(
        onDismissRequest = { chooseIcon = false },
        title = { Text("App-icoon") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Je startscherm toont het nieuwe icoon na een paar seconden. Verdwijnt het daar, zet de app dan " +
                        "opnieuw op je startscherm vanuit de app-lijst.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AppIcon.entries.forEach { icon ->
                        IconChoice(icon, selected = icon == appIcon) {
                            if (icon != appIcon) {
                                AppIcon.set(ctx, icon)
                                appIcon = icon
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { chooseIcon = false }) { Text("Klaar") } },
    )

    if (showHidden) AlertDialog(
        onDismissRequest = { showHidden = false },
        title = { Text("Verborgen threads") },
        text = {
            if (hidden.isEmpty()) Text("Er zijn geen verborgen threads meer.")
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                hidden.forEach { h ->
                    ListItem(
                        headlineContent = { Text(h.title.ifBlank { "Thread ${h.id}" }, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                        trailingContent = { TextButton(onClick = { app.hiddenTopics.show(h.id) }) { Text("Tonen") } },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { showHidden = false }) { Text("Sluiten") } },
        dismissButton = if (hidden.size > 1) {
            { TextButton(onClick = { app.hiddenTopics.showAll(); showHidden = false }) { Text("Alles tonen") } }
        } else null,
    )

    if (choosePeriod) AlertDialog(
        onDismissRequest = { choosePeriod = false },
        title = { Text("Recente discussies van") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RecentPeriod.entries.forEach { p ->
                    ListItem(
                        headlineContent = { Text(p.label) },
                        leadingContent = { RadioButton(selected = s.recentPeriod == p, onClick = null) },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.selectable(selected = s.recentPeriod == p, role = Role.RadioButton, onClick = {
                            scope.launch { app.settings.setRecentPeriod(p) }
                            choosePeriod = false
                        }),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosePeriod = false }) { Text("Sluiten") } },
    )

    Scaffold(topBar = {
        TopAppBar(
            colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
            title = { Text("Instellingen") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") } },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            // ---------- Uiterlijk ----------
            Group("Uiterlijk", Icons.Outlined.Palette) {
            Label("Stijl")
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppStyle.entries.forEach { st ->
                    StyleCard(st, selected = s.style == st, modifier = Modifier.weight(1f)) { scope.launch { app.settings.setStyle(st) } }
                }
            }
            Hint(s.style.description)

            Label("Licht of donker")
            Segments(
                listOf("Systeem", "Licht", "Donker"),
                selected = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK).indexOf(s.themeMode),
            ) { i -> scope.launch { app.settings.setThemeMode(listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)[i]) } }
            Hint("Geldt voor elke stijl")

            ListItem(
                headlineContent = { Text("App-icoon") },
                supportingContent = { Text(appIcon.label) },
                leadingContent = { AppIconImage(appIcon, 36.dp) },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { chooseIcon = true }),
            )
            }

            // ---------- Lezen ----------
            Group("Lezen", Icons.AutoMirrored.Outlined.MenuBook) {
            ListItem(
                headlineContent = { Text("Recente discussies") },
                supportingContent = {
                    Text(
                        when (s.recentPeriod) {
                            RecentPeriod.SINCE_LAST_VISIT -> "Sinds je laatste bezoek (standaard op de site)"
                            RecentPeriod.ALL -> "Alle discussies, ook heel oude"
                            else -> "Van de afgelopen ${s.recentPeriod.label.lowercase()}"
                        },
                    )
                },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { choosePeriod = true }),
            )

            Label("Berichten sorteren")
            Segments(
                listOf("Oud → nieuw", "Nieuw → oud"),
                selected = if (s.postOrder == PostOrder.NEWEST_FIRST) 1 else 0,
            ) { i -> scope.launch { app.settings.setPostOrder(if (i == 1) PostOrder.NEWEST_FIRST else PostOrder.OLDEST_FIRST) } }
            Hint(
                if (s.postOrder == PostOrder.NEWEST_FIRST) "Het nieuwste bericht van een onderwerp staat bovenaan"
                else "Het eerste bericht van een onderwerp staat bovenaan, het nieuwste onderaan",
            )
            Label("Verder waar je was gebleven", top = 16.dp)
            Hint("Een onderwerp opent bij je laatste plek in plaats van bij het begin.", bottom = 0.dp)
            CheckRow("Bij oud → nieuw", s.resumeOldestFirst) { scope.launch { app.settings.setResumeOldestFirst(it) } }
            if (s.resumeOldestFirst) Text(
                "Met nieuwe berichten sinds je vorige bezoek opent het bij wat het eerst komt: je laatste plek of het eerste nieuwe bericht.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.pullUp(8.dp).padding(start = 56.dp, end = 16.dp, bottom = 4.dp),
            )
            CheckRow("Bij nieuw → oud", s.resumeNewestFirst) { scope.launch { app.settings.setResumeNewestFirst(it) } }
            if (s.resumeNewestFirst) Text(
                "Nieuwe berichten sinds je vorige bezoek staan dan boven je leesplek.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.pullUp(8.dp).padding(start = 56.dp, end = 16.dp, bottom = 4.dp),
            )

            Label("Foto's in berichten", top = 12.dp)
            Segments(
                listOf("Altijd", "Alleen wifi", "Na tikken"),
                selected = listOf(ImageMode.ALWAYS, ImageMode.WIFI_ONLY, ImageMode.ON_TAP).indexOf(s.imageMode),
            ) { i -> scope.launch { app.settings.setImageMode(listOf(ImageMode.ALWAYS, ImageMode.WIFI_ONLY, ImageMode.ON_TAP)[i]) } }
            Hint(
                when (s.imageMode) {
                    ImageMode.ALWAYS -> "Foto's verschijnen meteen in het bericht"
                    ImageMode.WIFI_ONLY -> "Op mobiele data verschijnt een knop \"Foto bekijken\""
                    ImageMode.ON_TAP -> "Foto's pas laden als je erop tikt; bespaart data"
                },
            )

            // Threads verbergen: een eigen vak, zodat duidelijk is wat het doet.
            androidx.compose.material3.Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column {
                    ListItem(
                        headlineContent = { Text("Threads verbergen") },
                        supportingContent = {
                            Text("Zet een doorgestreept oogje bij elk onderwerp. Tik erop en de thread verdwijnt uit Recent, Forum en Mijn onderwerpen.")
                        },
                        leadingContent = { Icon(Icons.Outlined.VisibilityOff, null) },
                        trailingContent = { Switch(checked = s.hideTopics, onCheckedChange = null) },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.selectable(selected = s.hideTopics, role = Role.Switch, onClick = {
                            scope.launch { app.settings.setHideTopics(!s.hideTopics) }
                        }),
                    )
                    if (hidden.isNotEmpty()) ListItem(
                        headlineContent = { Text("Verborgen threads (${hidden.size})") },
                        supportingContent = { Text("Bekijken of weer tonen") },
                        leadingContent = { Spacer(Modifier.width(24.dp)) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                        colors = androidx.compose.material3.ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { showHidden = true }),
                    )
                }
            }
            ListItem(
                headlineContent = { Text("Genegeerde leden" + if (ignoredUsers.isNotEmpty()) " (${ignoredUsers.size})" else "") },
                supportingContent = {
                    Text(
                        if (ignoredUsers.isEmpty()) "Negeer iemand met de drie puntjes (⋮) rechtsboven een bericht van die persoon, en dan “… negeren”. Hun berichten worden ingeklapt, hun onderwerpen en privéberichten verborgen."
                        else "Tik om te zien wie je negeert, of iemand weer te tonen",
                    )
                },
                leadingContent = { Icon(Icons.Outlined.PersonOff, null) },
                trailingContent = if (ignoredUsers.isNotEmpty()) { { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) } } else null,
                modifier = if (ignoredUsers.isNotEmpty()) Modifier.selectable(selected = false, role = Role.Button, onClick = { showIgnored = true }) else Modifier,
            )
            }

            // ---------- Schrijven ----------
            Group("Schrijven", Icons.Outlined.Edit) {
            Label("Opmaakbalk")
            Segments(listOf("Onderaan", "Bovenaan"), selected = if (s.editorToolbarTop) 1 else 0) { i ->
                scope.launch { app.settings.setEditorToolbarTop(i == 1) }
            }
            Hint(if (s.editorToolbarTop) "Bovenaan het scherm, boven het berichtveld" else "Direct boven het toetsenbord, bij je duim")
            }

            // ---------- Account en app ----------
            Group("Account en app", Icons.Outlined.Person) {
            ListItem(
                headlineContent = { Text(user ?: "Niet ingelogd") },
                supportingContent = { Text(if (user != null) "Tik om uit te loggen of van account te wisselen" else "Tik om in te loggen") },
                leadingContent = { Icon(Icons.Filled.AccountCircle, null) },
                modifier = Modifier.selectable(selected = false, onClick = onLogin, role = Role.Button),
            )
            if (user != null) ListItem(
                headlineContent = { Text("Account verwijderen") },
                supportingContent = { Text("Je account op het forum laten verwijderen, per e-mail aan de beheerders") },
                leadingContent = { Icon(Icons.Outlined.PersonRemove, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { confirmDelete = true }),
            )
            // De Play Store werkt de app bij; de app zoekt, downloadt en installeert zelf niets.
            val updateAvailable by app.storeUpdates.available.collectAsStateWithLifecycle()
            val storeCtx = androidx.compose.ui.platform.LocalContext.current
            ListItem(
                headlineContent = { Text("Versie ${BuildConfig.VERSION_NAME.substringBefore('-')}") },
                supportingContent = {
                    Text(if (updateAvailable) "Er is een nieuwe versie. Tik om bij te werken in de Play Store" else "Updates komen via de Google Play Store")
                },
                leadingContent = {
                    // Oranje, net als het stipje op het tandwiel: hier staat de nieuwe versie.
                    if (updateAvailable) Icon(Icons.Filled.NewReleases, null, tint = nl.kwillems.zeilersforum.ui.components.UpdateOrange)
                    else Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                },
                modifier = if (updateAvailable) Modifier.selectable(selected = false, role = Role.Button, onClick = { app.storeUpdates.openStore(storeCtx) }) else Modifier,
            )
            if (BuildConfig.DEBUG) {
                var auto by remember { mutableStateOf(app.forum.debugDumpAuto) }
                ListItem(
                    headlineContent = { Text("Test: pagina's onderweg bewaren") },
                    supportingContent = { Text("Onderwerp, bewerken en versturen, weggepoetst, in de app-map (debug). Standaard uit.") },
                    trailingContent = { androidx.compose.material3.Switch(checked = auto, onCheckedChange = { auto = it; app.forum.debugDumpAuto = it }) },
                )
                ListItem(
                    headlineContent = { Text("Test: privéberichtpagina's bewaren") },
                    supportingContent = { Text(debugResult ?: "Bewaart de opbouw van postvak in, verzonden en nieuw bericht (lange teksten weggepoetst)") },
                    modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = {
                        scope.launch {
                            val base = "https://zeilersforum.nl/index.php?option=com_uddeim"
                            // Een al gelezen bericht (nonew_im) gebruiken, zodat niets ongemerkt als gelezen wordt gemarkeerd.
                            val readId = app.forum.debugFirstReadMessageId("$base&task=inbox")
                            val pages = mutableMapOf(
                                "pm_inbox" to "$base&task=inbox",
                                "pm_outbox" to "$base&task=outbox",
                                "pm_new" to "$base&task=new",
                            )
                            if (readId != null) {
                                pages["pm_show"] = "$base&task=show&messageid=$readId"
                                pages["pm_reply"] = "$base&task=reply&messageid=$readId"
                            }
                            val n = app.forum.debugSavePages(pages)
                            debugResult = "$n pagina's bewaard"
                        }
                    }),
                )
            }
            }

            // ---------- Over het forum ----------
            Group("Over het forum", Icons.Outlined.Info) {
            @Composable
            fun Link(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) = ListItem(
                headlineContent = { Text(title + ForumLinks.OUT) },
                supportingContent = { Text(subtitle) },
                leadingContent = { Icon(icon, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = onClick),
            )
            Link("Forumregels", "Wat wel en niet mag op het forum", Icons.Outlined.Gavel) { ForumLinks.open(ctx, ForumLinks.RULES) }
            Link("Kindveiligheid", "Misbruik van kinderen melden, en wat het forum ertegen doet", Icons.Outlined.PanTool) {
                ForumLinks.open(ctx, ForumLinks.CHILD_SAFETY)
            }
            Link("Privacybeleid", "Welke gegevens de app gebruikt, en waarvoor", Icons.Outlined.Shield) { ForumLinks.open(ctx, ForumLinks.PRIVACY) }
            Link("Contact met de beheerders", ForumLinks.CONTACT_EMAIL, Icons.Outlined.Email) { mailOrHint("Zeilersforum-app") }
            Hint(
                "Het forum en de app zijn van de vereniging Zeilersforum.nl, en richten zich op zeilers van 18 jaar en ouder. " +
                    "Een ongepast bericht meld je met de drie puntjes (⋮) rechtsboven het bericht, en dan “Melden aan moderators”.",
            )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Een groep instellingen: kop met pictogram, daaronder alles in een eigen kaart, zodat de groepen duidelijk van
 * elkaar te onderscheiden zijn.
 */
@Composable
private fun Group(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, content: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(androidx.compose.foundation.shape.CircleShape).background(cs.primaryContainer),
            contentAlignment = androidx.compose.ui.Alignment.Center,
        ) { Icon(icon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp)) }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
    val card = cs.surfaceContainerLow
    androidx.compose.material3.Surface(
        color = card,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(0.5.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        // Regels in de kaart krijgen de kleur van de kaart in plaats van de achtergrond van het scherm.
        MaterialTheme(colorScheme = cs.copy(surface = card)) {
            Column(Modifier.padding(vertical = 8.dp)) { content() }
        }
    }
}

/** Naam van een instelling boven een rij knoppen of kaartjes. */
@Composable
private fun Label(text: String, top: androidx.compose.ui.unit.Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = top, bottom = 8.dp),
    )
}

/** Korte uitleg onder een keuze. */
@Composable
private fun Hint(text: String, bottom: androidx.compose.ui.unit.Dp = 8.dp) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottom),
    )
}

/** Eén keuze uit een paar, als schakelbalk. */
@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    androidx.compose.material3.SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        labels.forEachIndexed { i, label ->
            SegmentedButton(
                selected = i == selected,
                onClick = { onSelect(i) },
                shape = androidx.compose.material3.SegmentedButtonDefaults.itemShape(i, labels.size),
            ) { Text(label, maxLines = 1) }
        }
    }
}

/**
 * Kaartje met een klein voorbeeld van een stijl, in licht of donker zoals nu gekozen. De kleuren zijn vast, zodat
 * je ziet hoe de stijl eruitziet, welke stijl er nu ook aan staat.
 */
@Composable
private fun StyleCard(style: AppStyle, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    val small = androidx.compose.foundation.shape.RoundedCornerShape(5.dp)
    fun c(v: Long) = androidx.compose.ui.graphics.Color(v)
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        modifier = modifier
            .clip(shape)
            .border(if (selected) 2.dp else 0.5.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(6.dp),
    ) {
        val bg = when (style) {
            AppStyle.CLASSIC -> if (dark) c(0xFF16191C) else c(0xFFFFFFFF)
            AppStyle.CLEAN -> if (dark) c(0xFF121318) else c(0xFFEFEDF4)
            AppStyle.LIME -> if (dark) c(0xFF0A0A0A) else c(0xFFEFEEEA)
        }
        val card = when (style) {
            AppStyle.CLASSIC -> if (dark) c(0xFF1D2125) else c(0xFFF2F2F2)
            AppStyle.CLEAN -> if (dark) c(0xFF29292F) else c(0xFFFFFFFF)
            AppStyle.LIME -> if (dark) c(0xFF161616) else c(0xFFFFFFFF)
        }
        Column(
            Modifier.fillMaxWidth().height(84.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(9.dp)).background(bg)
                .then(if (style == AppStyle.CLASSIC && !dark) Modifier.border(0.5.dp, c(0xFFDDDDDD), androidx.compose.foundation.shape.RoundedCornerShape(9.dp)) else Modifier),
        ) {
            when (style) {
                AppStyle.CLASSIC -> {
                    Box(Modifier.fillMaxWidth().height(18.dp).background(if (dark) c(0xFF3F6E96) else c(0xFF1F4E79)))
                    Box(Modifier.padding(start = 5.dp, end = 5.dp, top = 5.dp).fillMaxWidth().height(9.dp).background(if (dark) c(0xFF555B60) else c(0xFFDDDDDD)))
                    repeat(3) { Box(Modifier.padding(start = 5.dp, end = 5.dp, top = 5.dp).fillMaxWidth().height(7.dp).background(card)) }
                }
                AppStyle.CLEAN -> Column(Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(3) { i ->
                        Box(Modifier.fillMaxWidth().height(20.dp).clip(small).background(card)) {
                            Box(Modifier.padding(start = 5.dp, top = 5.dp).width(if (i == 1) 26.dp else 34.dp).height(4.dp).background(if (dark) c(0xFFBAC3FF) else c(0xFF515B92)))
                        }
                    }
                }
                AppStyle.LIME -> Column(Modifier.padding(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.weight(1.3f).height(20.dp).clip(small).background(nl.kwillems.zeilersforum.ui.Volt))
                        Box(Modifier.weight(1f).height(20.dp).clip(small).background(if (dark) c(0xFF2A2A2A) else c(0xFF111111)))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Box(Modifier.weight(1f).height(20.dp).clip(small).background(if (dark) c(0xFF262C12) else c(0xFFEEF5C6)))
                        Box(Modifier.weight(1f).height(20.dp).clip(small).background(card))
                    }
                    Box(Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally).width(40.dp).height(9.dp).clip(small).background(if (dark) c(0xFF2A2A2A) else c(0xFF111111)))
                }
            }
        }
        Text(
            style.label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else null,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun Choice(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    )
}

@Composable
private fun Toggle(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        modifier = Modifier.selectable(selected = checked, onClick = { onChange(!checked) }, role = Role.Switch),
    )
}

/** Het app-icoon zoals de launcher het tekent (met de vorm van dit toestel). */
@Composable
private fun AppIconImage(icon: AppIcon, size: androidx.compose.ui.unit.Dp) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val bitmap = remember(icon, px) {
        androidx.core.content.ContextCompat.getDrawable(ctx, icon.icon)!!.toBitmap(px, px).asImageBitmap()
    }
    androidx.compose.foundation.Image(bitmap, contentDescription = null, modifier = Modifier.size(size))
}

@Composable
private fun IconChoice(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Column(
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .clip(shape)
            .then(
                if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                else Modifier
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 2.dp),
    ) {
        Box {
            AppIconImage(icon, 52.dp)
            if (selected) Icon(
                Icons.Filled.CheckCircle, "Gekozen",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomEnd).size(20.dp)
                    .background(MaterialTheme.colorScheme.surface, androidx.compose.foundation.shape.CircleShape),
            )
        }
        Text(
            icon.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Schuift iets [by] omhoog en neemt ook zoveel minder ruimte in, zodat een uitleg dicht onder zijn vinkje staat. */
private fun Modifier.pullUp(by: androidx.compose.ui.unit.Dp) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    val up = by.roundToPx()
    layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
}

/** Vinkje met tekst, compacter dan een ListItem, zodat de vinkjes en hun uitleg bij elkaar blijven. */
@Composable
private fun CheckRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = checked, onClick = { onChange(!checked) }, role = Role.Checkbox)
            .heightIn(min = 44.dp)
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null)
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 18.dp))
    }
}
