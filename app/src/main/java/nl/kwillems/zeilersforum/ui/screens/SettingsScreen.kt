package nl.kwillems.zeilersforum.ui.screens

import android.os.Build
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
import androidx.compose.material3.HorizontalDivider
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
            Section("Recente discussies")
            ListItem(
                headlineContent = { Text("Periode") },
                supportingContent = {
                    Text(
                        when (s.recentPeriod) {
                            RecentPeriod.SINCE_LAST_VISIT -> "Sinds je laatste bezoek (standaard op de site)"
                            RecentPeriod.ALL -> "Alle discussies, ook heel oude"
                            else -> "Discussies van de afgelopen ${s.recentPeriod.label.lowercase()}"
                        },
                    )
                },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { choosePeriod = true }),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("Threads verbergen")
            Toggle(
                "Threads kunnen verbergen",
                "Met het doorgestreepte oog bij een thread haal je die weg uit Recent, Forum en Mijn. Uit: alles wordt weer getoond, maar de app onthoudt wat je verborg.",
                s.hideTopics,
            ) { scope.launch { app.settings.setHideTopics(it) } }
            if (hidden.isNotEmpty()) ListItem(
                headlineContent = { Text("Verborgen threads (${hidden.size})") },
                supportingContent = { Text("Tik om ze te bekijken of weer te tonen") },
                trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                modifier = Modifier.selectable(selected = false, role = Role.Button, onClick = { showHidden = true }),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("Berichten sorteren")
            Choice("Oud → nieuw", "Begin bij het eerste bericht van een onderwerp", s.postOrder == PostOrder.OLDEST_FIRST) {
                scope.launch { app.settings.setPostOrder(PostOrder.OLDEST_FIRST) }
            }
            Choice("Nieuw → oud", "Begin bij het nieuwste bericht", s.postOrder == PostOrder.NEWEST_FIRST) {
                scope.launch { app.settings.setPostOrder(PostOrder.NEWEST_FIRST) }
            }
            Text(
                "Verder waar je was gebleven",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            Text(
                "Een onderwerp opent weer bij het bericht waar je was. Zonder vinkje begin je bij het oudste of bij het nieuwste bericht.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            CheckRow("Bij oud → nieuw", s.resumeOldestFirst) { scope.launch { app.settings.setResumeOldestFirst(it) } }
            if (s.resumeOldestFirst) Text(
                "Zijn er bij oud → nieuw sinds je vorige bezoek nieuwe berichten, dan opent het onderwerp bij wat het eerst komt: " +
                    "waar je was gebleven, of het eerste nieuwe bericht. Verliet je het onderwerp halverwege, dan begin je dus waar " +
                    "je was en kom je vanzelf bij de nieuwe berichten (met het label Nieuw). Had je alles gelezen, dan begin je bij " +
                    "het eerste nieuwe bericht. Staat het uit, dan opent het onderwerp altijd bij het eerste nieuwe bericht.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 4.dp),
            )
            CheckRow("Bij nieuw → oud", s.resumeNewestFirst) { scope.launch { app.settings.setResumeNewestFirst(it) } }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("Berichtveld")
            Choice("Opmaakbalk onderaan", "Direct boven het toetsenbord, bij je duim", !s.editorToolbarTop) {
                scope.launch { app.settings.setEditorToolbarTop(false) }
            }
            Choice("Opmaakbalk bovenaan", "Bovenaan het scherm, boven het berichtveld", s.editorToolbarTop) {
                scope.launch { app.settings.setEditorToolbarTop(true) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("Foto's in berichten")
            Choice("Altijd laden", "Foto's verschijnen meteen in het bericht", s.imageMode == ImageMode.ALWAYS) {
                scope.launch { app.settings.setImageMode(ImageMode.ALWAYS) }
            }
            Choice("Alleen via wifi", "Op mobiele data verschijnt een knop \"Foto bekijken\"", s.imageMode == ImageMode.WIFI_ONLY) {
                scope.launch { app.settings.setImageMode(ImageMode.WIFI_ONLY) }
            }
            Choice("Knop \"Foto bekijken\"", "Foto's pas laden als je erop tikt; bespaart data", s.imageMode == ImageMode.ON_TAP) {
                scope.launch { app.settings.setImageMode(ImageMode.ON_TAP) }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("App-icoon")
            Text(
                "Tik op een icoon om het te kiezen. Je startscherm toont het na een paar seconden; " +
                    "verdwijnt het daar, zet de app dan opnieuw op je startscherm vanuit de app-lijst.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            Section("Weergave")
            nl.kwillems.zeilersforum.data.AppStyle.entries.forEach { st ->
                Choice("Stijl: ${st.label}", st.description, s.style == st) { scope.launch { app.settings.setStyle(st) } }
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Choice("Systeem volgen", null, s.themeMode == ThemeMode.SYSTEM) { scope.launch { app.settings.setThemeMode(ThemeMode.SYSTEM) } }
            Choice("Licht", null, s.themeMode == ThemeMode.LIGHT) { scope.launch { app.settings.setThemeMode(ThemeMode.LIGHT) } }
            Choice("Donker", null, s.themeMode == ThemeMode.DARK) { scope.launch { app.settings.setThemeMode(ThemeMode.DARK) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Toggle("Kleuren van je achtergrond", "Material You. Uit: de kleuren van de gekozen stijl", s.dynamicColor) { scope.launch { app.settings.setDynamicColor(it) } }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            if (BuildConfig.DEBUG) {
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
            Section("Account")
            ListItem(
                headlineContent = { Text(user ?: "Niet ingelogd") },
                supportingContent = { Text(if (user != null) "Tik om uit te loggen of van account te wisselen" else "Tik om in te loggen") },
                leadingContent = { Icon(Icons.Filled.AccountCircle, null) },
                modifier = Modifier.selectable(selected = false, onClick = onLogin, role = Role.Button),
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Section("Updates")
            nl.kwillems.zeilersforum.ui.components.UpdateSection(app)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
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

@Composable
private fun CheckRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = null) },
        modifier = Modifier.selectable(selected = checked, onClick = { onChange(!checked) }, role = Role.Checkbox),
    )
}
