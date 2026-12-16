package io.github.ichiro786.nodandroid.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.Attachment
import io.github.ichiro786.nodandroid.data.Bot
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.ModelSetup
import io.github.ichiro786.nodandroid.data.NodRepository
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.ui.components.DrawerPlace
import io.github.ichiro786.nodandroid.ui.components.FloatingHeader
import io.github.ichiro786.nodandroid.ui.components.FloatingPillNav
import io.github.ichiro786.nodandroid.ui.components.navBadges
import io.github.ichiro786.nodandroid.ui.components.NodDrawerSheet
import io.github.ichiro786.nodandroid.ui.components.SettingsHeader
import io.github.ichiro786.nodandroid.ui.components.serverInitial
import io.github.ichiro786.nodandroid.ui.screens.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal sealed interface NodRoute {
    @Serializable data object Chat : NodRoute
    @Serializable data object Tasks : NodRoute
    @Serializable data class TaskDetail(val id: String) : NodRoute
    @Serializable data object Activity : NodRoute
    @Serializable data object Trust : NodRoute
    @Serializable data object Skills : NodRoute
    /** [section] is a [SettingsSection] name to scroll to, from a server link. */
    @Serializable data class Settings(val section: String? = null) : NodRoute
    @Serializable data class Prepared(val id: String) : NodRoute
    @Serializable data object Models : NodRoute
    @Serializable data class Apps(val proposal: String? = null) : NodRoute
    @Serializable data class Channel(val provider: String) : NodRoute
    @Serializable data object Artifacts : NodRoute
    @Serializable data object Voice : NodRoute
    /** Memory, Vault or Approval rules pushed from Settings; [segment] is a [TrustSegment] name. Back returns to Settings. */
    @Serializable data class TrustPage(val segment: String) : NodRoute
    /** Spending and activity pushed from Settings, rather than switching to the Activity tab. */
    @Serializable data object Usage : NodRoute
    @Serializable data object Notifications : NodRoute
}

internal fun trustSegment(name: String?): TrustSegment? = TrustSegment.entries.firstOrNull { it.name == name }

/** Header title for a destination drawn with Settings chrome (back arrow, no pill nav). */
internal fun settingsChromeTitle(apps: Boolean, trustPage: TrustSegment?, usage: Boolean, notifications: Boolean) = when {
    apps -> "Apps and channels"
    trustPage != null -> trustPage.title()
    usage -> "Usage"
    notifications -> "Notifications"
    else -> "Settings"
}

internal enum class NodTab(val title: String, val route: NodRoute) {
    Chat("Chat", NodRoute.Chat),
    Tasks("Tasks", NodRoute.Tasks),
    Activity("Activity", NodRoute.Activity),
    Trust("Trust", NodRoute.Trust),
}

private fun NavDestination.isTab() = NodTab.entries.any { hasRoute(it.route::class) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodApp(
    repository: NodRepository,
    appearance: Appearance,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
) {
    // Without live reply text: a streaming delta recomposes only the streaming chat row, not the whole app.
    val home by repository.screen.collectAsStateWithLifecycle()
    if (home.connection == Connection.Loading) return
    // A nodpair: link from outside the app. Over any screen, onboarding included; it connects only on a tap.
    val pairLink by repository.pairLink.collectAsStateWithLifecycle()
    pairLink?.let { PairLinkPrompt(it, home, repository) }
    if (home.origin == null) {
        PairScreen(home, repository)
        return
    }
    val models = repository.models ?: return
    val work = repository.work ?: return
    val library = repository.library ?: return
    val trust = repository.trust ?: return
    val companion = repository.companion ?: return
    val modelState by models.state.collectAsStateWithLifecycle()
    if (modelState.setup != ModelSetup.None) {
        // Step 2 of 2. Finish setup, Set up later and the skip arrow all persist Done, so a cold start opens chat.
        key(models) { ModelsScreen(models, modelState, onboarding = true, onExit = repository::finishSetup, work = work) }
        return
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val inSkills = entry?.destination?.hasRoute<NodRoute.Skills>() == true
    val selected = if (inSkills) NodTab.Trust else NodTab.entries.firstOrNull { entry?.destination?.hasRoute(it.route::class) == true }
    // Prepared work is a detail screen like a task: back arrow, no pill nav, no drawer swipe.
    val inTask = entry?.destination?.let { it.hasRoute<NodRoute.TaskDetail>() || it.hasRoute<NodRoute.Prepared>() } == true
    val settings = entry?.destination?.hasRoute<NodRoute.Settings>() == true
    val inApps = entry?.destination?.hasRoute<NodRoute.Apps>() == true
    val inChannel = entry?.destination?.hasRoute<NodRoute.Channel>() == true
    val inArtifacts = entry?.destination?.hasRoute<NodRoute.Artifacts>() == true
    val trustPage = entry?.takeIf { it.destination.hasRoute<NodRoute.TrustPage>() }
        ?.let { trustSegment(it.toRoute<NodRoute.TrustPage>().segment) ?: TrustSegment.Memory }
    val inUsage = entry?.destination?.hasRoute<NodRoute.Usage>() == true
    val inNotifications = entry?.destination?.hasRoute<NodRoute.Notifications>() == true
    // Settings and everything it pushes share the Settings header and leave out the pill nav.
    val settingsChrome = settings || inApps || trustPage != null || inUsage || inNotifications
    val inModels = entry?.destination?.hasRoute<NodRoute.Models>() == true
    val haze = rememberHazeState()
    val working = home.state == NodState.Thinking || home.state == NodState.Working
    var chatPrefill by rememberSaveable(home.origin, home.botId) { mutableStateOf<String?>(null) }
    var requestedFile by rememberSaveable(home.origin, home.botId, home.thread) { mutableStateOf<ArrayList<String>?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }
    var chatSheet by remember(models, home.botId) { mutableStateOf<ChatSheet?>(null) }
    // Where the next task or chat grows from: the tapped row. Not saved: after recreation it just slides or appears.
    var taskGrow by remember { mutableStateOf<TransformOrigin?>(null) }
    var chatGrow by remember { mutableStateOf<ChatGrow?>(null) }
    val openSettings: () -> Unit = { nav.navigate(NodRoute.Settings()) { launchSingleTop = true } }
    val openApps: () -> Unit = { nav.navigate(NodRoute.Apps()) { launchSingleTop = true } }
    val openArtifacts: () -> Unit = { nav.navigate(NodRoute.Artifacts) { launchSingleTop = true } }
    fun switchTab(tab: NodTab) {
        if (nav.currentDestination?.hasRoute(tab.route::class) == true) return
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val prefill: (String) -> Unit = { text ->
        if (repository.safeInput(text)) {
            chatPrefill = text
            switchTab(NodTab.Chat)
        }
    }
    // System bars without the keyboard: chrome stays on the bars, content follows the keyboard lazily.
    val barInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val imeInsets = WindowInsets.ime
    val density = LocalDensity.current
    val safe = remember(barInsets, density) { barInsets.asPaddingValues(density) }
    val layoutDirection = LocalLayoutDirection.current
    // Fixed: toggling Working or an error must not move content. Both float over it.
    val topSpace = headerClearance(settingsChrome)
    val workingDrop by animateDpAsState(
        targetValue = if (working && !settingsChrome) 38.dp else 0.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Error banner below Working pill",
    )
    val navSlide = with(density) { 30.dp.roundToPx() } * if (layoutDirection == LayoutDirection.Rtl) -1 else 1
    val transitions = remember(navSlide) { NavTransitions(navSlide, MotionScheme.standard().defaultSpatialSpec()) }
    // Destination content reads current state even when NavHost keeps the same graph.
    val currentAppearance by rememberUpdatedState(appearance)
    val currentModels by rememberUpdatedState(models)
    val currentWork by rememberUpdatedState(work)
    val currentLibrary by rememberUpdatedState(library)
    val currentTrust by rememberUpdatedState(trust)
    val currentCompanion by rememberUpdatedState(companion)
    var feedback by remember { mutableStateOf(false) }
    var trustRequest by remember { mutableStateOf<TrustSegment?>(null) }
    val openSkills: () -> Unit = { nav.navigate(NodRoute.Skills) { launchSingleTop = true } }
    val openUsage: () -> Unit = { nav.navigate(NodRoute.Usage) { launchSingleTop = true } }
    var scheduledRequest by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Every link in a reply goes through the router: in-app screens for the paired server's pages,
    // a Custom Tab for other https pages, and nothing for anything that can't be resolved safely.
    val openLink: (String) -> Unit = { raw ->
        runCatching {
            when (val link = NodLinkRouter.route(raw, home.origin)) {
                null -> Unit
                NodLink.Chat -> switchTab(NodTab.Chat)
                NodLink.Models -> nav.navigate(NodRoute.Models) { launchSingleTop = true }
                is NodLink.Settings -> nav.navigate(NodRoute.Settings(link.section?.name))
                is NodLink.Trust -> {
                    trustRequest = link.segment
                    switchTab(NodTab.Trust)
                }
                NodLink.Skills -> openSkills()
                NodLink.Voice -> nav.navigate(NodRoute.Voice) { launchSingleTop = true }
                NodLink.Artifacts -> openArtifacts()
                is NodLink.Apps -> nav.navigate(NodRoute.Apps(link.proposal)) { launchSingleTop = true }
                is NodLink.Channel -> nav.navigate(NodRoute.Channel(link.provider)) { launchSingleTop = true }
                is NodLink.Tasks -> {
                    scheduledRequest = link.scheduled
                    switchTab(NodTab.Tasks)
                }
                is NodLink.Prepared -> nav.navigate(NodRoute.Prepared(link.id)) { launchSingleTop = true }
                NodLink.Activity -> switchTab(NodTab.Activity)
                is NodLink.Browser -> openModelLink(context, link.url)
            }
        }
    }
    val chatName by rememberUpdatedState(home.bot?.name ?: "chat")
    val currentPrefill by rememberUpdatedState(prefill)
    val currentModelState by rememberUpdatedState(modelState)
    val bottomSpace = navClearance(pillNav = !(settingsChrome || inTask))
    val chromePadding = remember(barInsets, imeInsets, density, topSpace, bottomSpace) {
        ChromePadding(safe, imeInsets.asPaddingValues(density), top = topSpace, bottom = bottomSpace, side = 16.dp)
    }
    val padding by rememberUpdatedState<PaddingValues>(chromePadding)

    // The hamburger shows only on top-level screens; the edge swipe follows it so sub-screens keep their own gestures.
    val showsMenu = !settingsChrome && !inModels && !(inTask || inChannel || inArtifacts || inSkills)

    ModalNavigationDrawer(
        drawerContent = {
            NodDrawerSheet(
                drawerState = drawerState,
                home = home,
                onSelectChat = { id, origin ->
                    // Grows only when Chat is already showing and the chat changes: from another tab the NavHost
                    // fade-through already brings Chat in, and two entrances at once would stack.
                    if (origin != null && selected == NodTab.Chat && id != home.botId) chatGrow = ChatGrow(origin)
                    repository.selectChat(id)
                    switchTab(NodTab.Chat)
                    closeDrawer()
                },
                onEditBot = { bot ->
                    closeDrawer()
                    chatSheet = ChatSheet.Edit(bot)
                },
                onNewBot = {
                    closeDrawer()
                    chatSheet = ChatSheet.Edit(Bot())
                },
                onSearch = {
                    switchTab(NodTab.Chat)
                    closeDrawer()
                    chatSheet = ChatSheet.Search
                },
                onOpen = { destination ->
                    closeDrawer()
                    when (destination) {
                        DrawerPlace.Apps -> openApps()
                        DrawerPlace.Artifacts -> openArtifacts()
                        DrawerPlace.Settings -> openSettings()
                    }
                },
            )
        },
        drawerState = drawerState,
        gesturesEnabled = showsMenu || drawerState.isOpen,
    ) {
    // Drawer content. Left at its previous indent so other audit phases editing this block merge cleanly.
    Surface(
        Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val tasksHaveRoom = maxWidth - safe.calculateStartPadding(layoutDirection) - safe.calculateEndPadding(layoutDirection) >= 350.dp
            val currentTasksHaveRoom by rememberUpdatedState(tasksHaveRoom)
            // Makes room for the Tasks FAB beside the pill; animated in placement only.
            val pillShift by animateDpAsState(
                targetValue = if (selected == NodTab.Tasks && tasksHaveRoom) (-36).dp else 0.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "Pill nav shift",
            )
            val source = if (Build.VERSION.SDK_INT >= 31) Modifier.hazeSource(haze) else Modifier
            Box(
                Modifier.fillMaxSize().then(source).background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.TopCenter,
            ) {
                NavHost(
                    navController = nav,
                    startDestination = NodRoute.Chat,
                    // Opening a task grows it out of its row (container transform, approximated). Pop specs below
                    // are untouched, so Back and its predictive preview still slide.
                    enterTransition = {
                        val grows = taskGrow != null && targetState.destination.hasRoute<NodRoute.TaskDetail>()
                        transitions.enter(navMotion(initialState.destination.isTab(), targetState.destination.isTab(),
                            pop = false, grows = grows), taskGrow ?: TransformOrigin.Center)
                    },
                    exitTransition = {
                        val grows = taskGrow != null && targetState.destination.hasRoute<NodRoute.TaskDetail>()
                        transitions.exit(navMotion(initialState.destination.isTab(), targetState.destination.isTab(),
                            pop = false, grows = grows))
                    },
                    // Pop specs are what predictive Back seeks through while the gesture is held.
                    popEnterTransition = {
                        transitions.enter(navMotion(initialState.destination.isTab(), targetState.destination.isTab(), pop = true))
                    },
                    popExitTransition = {
                        transitions.exit(navMotion(initialState.destination.isTab(), targetState.destination.isTab(), pop = true))
                    },
                ) {
                    composable<NodRoute.Chat> {
                        // A chat picked in the drawer grows out of its row. Outside the key: switching chats swaps
                        // the key twice (at once, then when the thread arrives), and that must not cut the growth short.
                        GrowIn(chatGrow) {
                            key(currentModels, home.botId, home.thread) {
                                ChatScreen(home, repository, padding, chatPrefill, { chatPrefill = null },
                                    { switchTab(NodTab.Tasks) }, { scope.launch { drawerState.open() } }, openArtifacts,
                                    requestedFile?.let { Attachment(it[0], it[1]) }, { requestedFile = null }, openLink)
                            }
                        }
                    }
                    composable<NodRoute.Tasks> {
                        key(currentWork, home.botId) {
                            TasksScreen(home, repository, currentWork, padding, currentTasksHaveRoom,
                                { id, origin ->
                                    taskGrow = origin
                                    nav.navigate(NodRoute.TaskDetail(id))
                                }, currentPrefill,
                                scheduledRequest, { scheduledRequest = false })
                        }
                    }
                    composable<NodRoute.TaskDetail> { detail ->
                        key(currentWork, home.botId) {
                            TaskDetailScreen(detail.toRoute<NodRoute.TaskDetail>().id, home, repository, currentWork,
                                currentModels, currentModelState, padding, currentPrefill)
                        }
                    }
                    composable<NodRoute.Activity> {
                        key(currentWork) { ActivityScreen(home, repository, currentWork, padding) }
                    }
                    composable<NodRoute.Trust> {
                        key(currentTrust) {
                            TrustScreen(home, currentTrust, currentWork, padding, trustRequest, { trustRequest = null },
                                openSkills) { switchTab(NodTab.Activity) }
                        }
                    }
                    composable<NodRoute.Skills> {
                        key(currentTrust) { SkillsScreen(currentTrust, padding, home.online) }
                    }
                    composable<NodRoute.Prepared> { prepared ->
                        key(currentCompanion) {
                            PreparedScreen(prepared.toRoute<NodRoute.Prepared>().id, home, currentCompanion, padding)
                        }
                    }
                    composable<NodRoute.Settings> { settingsEntry ->
                        val section = settingsEntry.toRoute<NodRoute.Settings>().section
                            ?.let { name -> SettingsSection.entries.firstOrNull { it.name == name } }
                        LaunchedEffect(currentModels) {
                            if (currentModelState.snapshot == null) currentModels.load()
                        }
                        SettingsScreen(home, repository, companion = currentCompanion,
                            trust = currentTrust,
                            work = currentWork,
                            library = currentLibrary,
                            appearance = currentAppearance,
                            padding = padding,
                            onThemeModeChange = onThemeModeChange,
                            onAmoledChange = onAmoledChange,
                            onDynamicColorChange = onDynamicColorChange,
                            modelSummary = currentModelState.snapshot?.let {
                                it.describe(it.selection) ?: "No chat model selected"
                            },
                            onOpenModels = { nav.navigate(NodRoute.Models) { launchSingleTop = true } },
                            onOpenApps = openApps,
                            // Pushed on top of Settings, never a tab switch: Back returns to Settings.
                            onOpenSpending = openUsage,
                            onOpenTrust = { segment -> nav.navigate(NodRoute.TrustPage(segment.name)) { launchSingleTop = true } },
                            onOpenNotifications = { nav.navigate(NodRoute.Notifications) { launchSingleTop = true } },
                            onOpenVoice = { nav.navigate(NodRoute.Voice) { launchSingleTop = true } },
                            onOpenSkills = openSkills,
                            onFeedback = { feedback = true },
                            section = section,
                        )
                    }
                    composable<NodRoute.TrustPage> { page ->
                        val segment = trustSegment(page.toRoute<NodRoute.TrustPage>().segment) ?: TrustSegment.Memory
                        key(currentTrust, currentWork) {
                            TrustPageScreen(segment, home, currentTrust, currentWork, padding, openSkills, openUsage)
                        }
                    }
                    composable<NodRoute.Usage> {
                        key(currentWork) { ActivityScreen(home, repository, currentWork, padding) }
                    }
                    composable<NodRoute.Notifications> {
                        key(currentCompanion) {
                            NotificationsScreen(currentCompanion, home.online, padding) {
                                nav.navigate(NodRoute.Channel("telegram")) { launchSingleTop = true }
                            }
                        }
                    }
                    composable<NodRoute.Apps> { apps ->
                        key(currentLibrary) {
                            AppsScreen(currentLibrary, padding, apps.toRoute<NodRoute.Apps>().proposal) {
                                nav.navigate(NodRoute.Channel(it))
                            }
                        }
                    }
                    composable<NodRoute.Channel> { channel ->
                        key(currentLibrary) {
                            ChannelScreen(currentLibrary, channel.toRoute<NodRoute.Channel>().provider, padding)
                        }
                    }
                    composable<NodRoute.Artifacts> {
                        key(currentLibrary) {
                            ArtifactsScreen(currentLibrary, padding, chatName) { file ->
                                requestedFile = arrayListOf(file.id, file.name)
                                switchTab(NodTab.Chat)
                            }
                        }
                    }
                    composable<NodRoute.Voice> {
                        key(currentCompanion) {
                            VoiceScreen(currentCompanion, home.online, padding) {
                                nav.navigate(NodRoute.Models) { launchSingleTop = true }
                            }
                        }
                    }
                    composable<NodRoute.Models> {
                        key(currentModels) {
                            ModelsScreen(currentModels, currentModelState, onboarding = false, onExit = { nav.popBackStack() })
                        }
                    }
                }
            }

            if (settingsChrome) {
                SettingsHeader(haze, onBack = { nav.popBackStack() },
                    title = settingsChromeTitle(inApps, trustPage, inUsage, inNotifications))
            } else if (!inModels) {
                FloatingHeader(haze, home.state, home.step, serverInitial(home.origin),
                    { scope.launch { drawerState.open() } }, openSettings, Modifier.align(Alignment.TopCenter),
                    onBack = if (showsMenu) null else ({ nav.popBackStack() }))
            }
            if (feedback) FeedbackSheet(currentCompanion) { feedback = false }
            chatSheet?.let { sheet ->
                ChatPanel(sheet, home, repository, modelState.snapshot) { chatSheet = null }
            }
            home.error?.takeUnless { inModels }?.let { error ->
                // Floats over content under the header; drops below the Working pill instead of resizing content.
                Surface(Modifier.align(Alignment.TopCenter).padding(top = safe.calculateTopPadding() + topSpace)
                    .offset { IntOffset(0, workingDrop.roundToPx()) }
                    .padding(horizontal = 16.dp), shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.errorContainer) {
                    Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(error, Modifier.weight(1f), maxLines = 3, style = MaterialTheme.typography.bodySmall)
                        TextButton(repository::retry) { Text("Retry") }
                    }
                }
            }
            if (!settingsChrome && !inModels && !inTask) FloatingPillNav(
                hazeState = haze,
                selectedTab = selected,
                badges = navBadges(home, selected),
                onSelectTab = ::switchTab,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(pillShift.roundToPx(), 0) }
                    // Bars only: the pill stays put behind the keyboard instead of riding on top of it.
                    .windowInsetsPadding(barInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(bottom = 12.dp),
            )
        }
    }
    } // ModalNavigationDrawer
}

/**
 * One chat switch started from a drawer row, growing from that row's centre. Compared by identity, so every tap is
 * its own request, and [played] keeps it from replaying when Chat is composed again (a tab switch back).
 */
private class ChatGrow(val origin: TransformOrigin) {
    var played = false
}

/**
 * Grows [content] out of a tapped row once per [request]: container transform, approximated as a fade and scale
 * from that row. Only for chat switches, where the old chat is dropped by its key, so the two are never drawn
 * together. Compose scales the duration by the system animator duration scale and skips it when animations are off.
 * Ends fully shown: a newer request restarts it, and leaving Chat disposes it.
 */
@Composable
private fun GrowIn(request: ChatGrow?, content: @Composable () -> Unit) {
    val grow = remember { Animatable(1f) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    LaunchedEffect(request) {
        if (request == null || request.played) return@LaunchedEffect
        request.played = true
        origin = request.origin
        grow.snapTo(0f)
        grow.animateTo(1f, growInSpec())
    }
    Box(Modifier.graphicsLayer {
        val shown = grow.value
        val scale = GrowScale + (1f - GrowScale) * shown
        alpha = shown
        scaleX = scale
        scaleY = scale
        transformOrigin = origin
    }) { content() }
}
