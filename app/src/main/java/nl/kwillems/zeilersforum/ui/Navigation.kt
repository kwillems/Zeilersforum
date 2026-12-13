package nl.kwillems.zeilersforum.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.serialization.Serializable
import nl.kwillems.zeilersforum.ZfApp
import nl.kwillems.zeilersforum.data.PmBox
import nl.kwillems.zeilersforum.ui.screens.PmComposeScreen
import nl.kwillems.zeilersforum.ui.screens.PmComposeViewModel
import nl.kwillems.zeilersforum.ui.screens.PmScreen
import nl.kwillems.zeilersforum.ui.screens.PmViewModel
import nl.kwillems.zeilersforum.ui.screens.ImageViewerScreen
import nl.kwillems.zeilersforum.ui.screens.LoginScreen
import nl.kwillems.zeilersforum.ui.screens.LoginViewModel
import nl.kwillems.zeilersforum.ui.screens.ReplyScreen
import nl.kwillems.zeilersforum.ui.screens.ReplyViewModel
import nl.kwillems.zeilersforum.ui.screens.SettingsScreen
import nl.kwillems.zeilersforum.ui.screens.TopicScreen
import nl.kwillems.zeilersforum.ui.screens.TopicViewModel
import nl.kwillems.zeilersforum.ui.screens.CategoryScreen
import nl.kwillems.zeilersforum.ui.screens.HomeScreen
import nl.kwillems.zeilersforum.ui.screens.TopicListViewModel

@Serializable object TopicsRoute
@Serializable data class TopicRoute(val url: String, val title: String = "", val lastPageUrl: String? = null, val newCount: Int = 0)
@Serializable data class ImagesRoute(val index: Int)
@Serializable data class ReplyRoute(val replyUrl: String, val topicTitle: String, val quote: String? = null, val newTopic: Boolean = false, val edit: Boolean = false)
@Serializable data class CategoryRoute(val url: String, val title: String)
@Serializable object LoginRoute
@Serializable data class PmRoute(val id: String, val outbox: Boolean, val partner: String)
@Serializable data class PmComposeRoute(val to: String? = null)
@Serializable object SettingsRoute

/** Lijst met foto's die de fotoviewer toont (te groot om via de route door te geven). */
object Gallery {
    var images: List<String> = emptyList()
}

const val REFRESH_KEY = "refresh"

@Composable
fun ZfNavHost(app: ZfApp, deepLink: String?, onDeepLinkHandled: () -> Unit) {
    val nav = rememberNavController()

    // Bij elke tik meteen beginnen met ophalen, nog voordat het volgende scherm er is (scheelt ~0,5 s).
    fun openTopic(url: String, title: String = "", last: String? = null, newCount: Int = 0) {
        app.prefetchTopic(url, last, newCount)
        nav.navigate(TopicRoute(url, title, last, newCount))
    }
    fun openCategory(url: String, name: String) {
        app.prefetchCategory(url)
        nav.navigate(CategoryRoute(url, name))
    }

    LaunchedEffect(deepLink) {
        if (deepLink != null) {
            openTopic(deepLink)
            onDeepLinkHandled()
        }
    }

    NavHost(
        navController = nav,
        startDestination = TopicsRoute,
        enterTransition = { slideInHorizontally { it / 4 } + fadeIn() },
        exitTransition = { fadeOut() },
        popEnterTransition = { fadeIn() },
        popExitTransition = { slideOutHorizontally { it / 4 } + fadeOut() },
    ) {
        composable<TopicsRoute> {
            HomeScreen(
                app = app,
                onOpenTopic = { url, title, last, newCount -> openTopic(url, title, last, newCount) },
                onOpenCategory = { c -> openCategory(c.url, c.name) },
                onSettings = { nav.navigate(SettingsRoute) },
                onLogin = { nav.navigate(LoginRoute) },
                onOpenMessage = { m, box ->
                    app.prefetchPm(m.id, box)
                    nav.navigate(PmRoute(m.id, box == PmBox.OUTBOX, m.partner))
                },
                onComposeMessage = { nav.navigate(PmComposeRoute()) },
            )
        }
        composable<PmRoute> { entry ->
            val route = entry.toRoute<PmRoute>()
            val box = if (route.outbox) PmBox.OUTBOX else PmBox.INBOX
            val vm = viewModel { PmViewModel(app, route.id, box) }
            PmScreen(
                vm = vm,
                partner = route.partner,
                onBack = { nav.popBackStack() },
                onOpenImages = { list, index -> Gallery.images = list; nav.navigate(ImagesRoute(index)) },
            )
        }
        composable<PmComposeRoute> { entry ->
            val route = entry.toRoute<PmComposeRoute>()
            val vm = viewModel { PmComposeViewModel(app, route.to) }
            PmComposeScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSent = { nav.popBackStack() },
                onLogin = { nav.navigate(LoginRoute) },
            )
        }
        composable<CategoryRoute> { entry ->
            val route = entry.toRoute<CategoryRoute>()
            val vm = viewModel { TopicListViewModel(app, route.url) }
            CategoryScreen(
                vm = vm,
                title = route.title,
                url = route.url,
                refreshRequest = entry.savedStateHandle.getStateFlow(REFRESH_KEY, false),
                onRefreshHandled = { entry.savedStateHandle[REFRESH_KEY] = false },
                onBack = { nav.popBackStack() },
                onOpenTopic = { t -> openTopic(t.url, t.title, t.lastPostUrl, t.newCount) },
                onOpenCategory = { c -> openCategory(c.url, c.name) },
                onNewTopic = { create, name -> nav.navigate(ReplyRoute(create, name, null, newTopic = true)) },
            )
        }
        composable<TopicRoute> { entry ->
            val route = entry.toRoute<TopicRoute>()
            val vm = viewModel { TopicViewModel(app, route.url, route.title, route.lastPageUrl, route.newCount) }
            val refresh = entry.savedStateHandle.getStateFlow(REFRESH_KEY, false)
            // Het schrijfvak staat bij het onderwerp, zoals je het de vorige keer achterliet.
            val s = app.settings.settings.collectAsStateWithLifecycle(initialValue = null).value
            val layoutScope = androidx.compose.runtime.rememberCoroutineScope()
            nl.kwillems.zeilersforum.ui.screens.TopicWithComposer(
                remembered = s?.let { Triple(it.composerFull, it.composerHeight, it.composerWidth) },
                onLayoutChange = { full, h, w -> layoutScope.launch { app.settings.setComposerLayout(full, h, w) } },
                topic = { composing, reply, edit ->
                    TopicScreen(
                        vm = vm,
                        refreshRequest = refresh,
                        onRefreshHandled = { entry.savedStateHandle[REFRESH_KEY] = false },
                        onBack = { if (!nav.popBackStack()) nav.navigate(TopicsRoute) },
                        onOpenImages = { list, index ->
                            Gallery.images = list
                            nav.navigate(ImagesRoute(index))
                        },
                        onReply = { replyUrl, title, quote -> reply(replyUrl, title, quote) },
                        onEdit = { editUrl, title -> edit(editUrl, title) },
                        onLogin = { nav.navigate(LoginRoute) },
                        onOpenTopic = { url -> openTopic(url) },
                        onOpenCategory = { url, name -> openCategory(url, name) },
                        composing = composing,
                    )
                },
                composer = { request, pendingQuote, quoteHandled, close, controls ->
                    // Eén ViewModel per schrijfvak, bewaard bij dit onderwerp (overleeft draaien van het scherm).
                    val replyVm = viewModel(key = "compose-${request.key}") {
                        ReplyViewModel(app, request.url, request.title, request.quote, newTopic = false, edit = request.edit)
                    }
                    androidx.compose.runtime.LaunchedEffect(pendingQuote) {
                        pendingQuote?.let { replyVm.appendQuote(it); quoteHandled() }
                    }
                    val replyState by replyVm.state.collectAsStateWithLifecycle()
                    val tryClose = nl.kwillems.zeilersforum.ui.screens.rememberComposerCloseGuard(
                        hasText = replyState.text.isNotBlank() && replyState.text.trim() != request.quote?.trim(),
                        close = close,
                    )
                    ReplyScreen(
                        vm = replyVm,
                        onBack = tryClose,
                        onPosted = {
                            close()
                            entry.savedStateHandle[REFRESH_KEY] = true
                        },
                        onLogin = { nav.navigate(LoginRoute) },
                        controls = controls,
                    )
                },
            )
        }
        composable<ImagesRoute> { entry ->
            val route = entry.toRoute<ImagesRoute>()
            ImageViewerScreen(images = Gallery.images, startIndex = route.index, onBack = { nav.popBackStack() })
        }
        composable<ReplyRoute> { entry ->
            val route = entry.toRoute<ReplyRoute>()
            val vm = viewModel { ReplyViewModel(app, route.replyUrl, route.topicTitle, route.quote, route.newTopic, route.edit) }
            ReplyScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onPosted = { newTopicUrl ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(REFRESH_KEY, true)
                    nav.popBackStack()
                    if (newTopicUrl != null) nav.navigate(TopicRoute(newTopicUrl))
                },
                onLogin = { nav.navigate(LoginRoute) },
            )
        }
        composable<LoginRoute> {
            val vm = viewModel { LoginViewModel(app) }
            LoginScreen(vm = vm, onBack = { nav.popBackStack() }, onLoggedIn = {
                nav.previousBackStackEntry?.savedStateHandle?.set(REFRESH_KEY, true)
                nav.popBackStack()
            })
        }
        composable<SettingsRoute> {
            SettingsScreen(app = app, onBack = { nav.popBackStack() }, onLogin = { nav.navigate(LoginRoute) })
        }
    }
}
