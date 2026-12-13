package nl.kwillems.zeilersforum.ui.screens

import android.content.Intent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import nl.kwillems.zeilersforum.data.Category
import nl.kwillems.zeilersforum.data.TopicSummary

/** Een forumcategorie: subcategorieën en onderwerpen, met "Nieuw onderwerp". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    vm: TopicListViewModel,
    title: String,
    url: String,
    refreshRequest: StateFlow<Boolean>,
    onRefreshHandled: () -> Unit,
    onBack: () -> Unit,
    onOpenTopic: (TopicSummary) -> Unit,
    onOpenCategory: (Category) -> Unit,
    onNewTopic: (createUrl: String, category: String) -> Unit,
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val refresh by refreshRequest.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val name = title.ifBlank { state.title }
    var confirmMarkRead by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    if (confirmMarkRead) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmMarkRead = false },
        title = { Text("$name als gelezen markeren?") },
        text = { Text("Alle berichten in deze categorie tellen dan als gelezen, ook op de website. Dit kun je niet ongedaan maken.") },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                confirmMarkRead = false
                val mark = state.markReadUrl ?: return@TextButton
                scope.launch {
                    runCatching { vm.app.forum.markCategoryRead(mark, url, state.markReadSession) }
                        .onSuccess {
                            vm.refresh()
                            android.widget.Toast.makeText(ctx, "$name is als gelezen gemarkeerd", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .onFailure { e -> android.widget.Toast.makeText(ctx, e.message ?: "Dat lukte niet", android.widget.Toast.LENGTH_LONG).show() }
                }
            }) { Text("Markeren") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmMarkRead = false }) { Text("Annuleren") } },
    )

    LaunchedEffect(refresh) {
        if (refresh) { vm.refresh(); onRefreshHandled() }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                colors = nl.kwillems.zeilersforum.ui.zfTopBarColors(),
                title = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Terug") } },
                actions = {
                    // Eén tik naar de bevestiging. Alleen als de site de knop geeft (dus ingelogd).
                    if (state.markReadUrl != null) nl.kwillems.zeilersforum.ui.components.TipIconButton("Categorie als gelezen markeren", { confirmMarkRead = true }) {
                        Icon(Icons.Filled.DoneAll, "Categorie als gelezen markeren")
                    }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            state.createUrl?.let { create ->
                ExtendedFloatingActionButton(
                    onClick = { onNewTopic(create, name) },
                    icon = { Icon(Icons.Filled.Edit, null) },
                    text = { Text("Nieuw onderwerp") },
                )
            }
        },
    ) { padding ->
        TopicListContent(
            vm = vm,
            onOpenTopic = onOpenTopic,
            onOpenCategory = onOpenCategory,
            modifier = Modifier.padding(padding),
        )
    }
}
