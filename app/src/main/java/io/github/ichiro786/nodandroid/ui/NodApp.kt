package io.github.ichiro786.nodandroid.ui

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavDestination
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.Attachment
import io.github.ichiro786.nodandroid.data.Connection
import io.github.ichiro786.nodandroid.data.ModelSetup
import io.github.ichiro786.nodandroid.data.NodRepository
import io.github.ichiro786.nodandroid.data.NodState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.ui.components.DrawerPlace
import io.github.ichiro786.nodandroid.ui.components.botCycle
import io.github.ichiro786.nodandroid.ui.components.liveStatus
import io.github.ichiro786.nodandroid.ui.components.nextChat
import io.github.ichiro786.nodandroid.ui.components.rememberLocalProfile
import io.github.ichiro786.nodandroid.ui.components.FloatingHeader
import io.github.ichiro786.nodandroid.ui.components.LocalDock
import io.github.ichiro786.nodandroid.ui.components.rememberDock
import io.github.ichiro786.nodandroid.ui.components.FloatingPillNav
import io.github.ichiro786.nodandroid.ui.components.VoicePose
import io.github.ichiro786.nodandroid.ui.components.LocalVoicePose
import io.github.ichiro786.nodandroid.ui.components.LocalPopout
import io.github.ichiro786.nodandroid.ui.components.navBadges
import io.github.ichiro786.nodandroid.ui.components.NodDrawer
import io.github.ichiro786.nodandroid.ui.picker.*
import io.github.ichiro786.nodandroid.data.AskForPage
import io.github.ichiro786.nodandroid.data.browsing
import io.github.ichiro786.nodandroid.data.handoffTurn
import io.github.ichiro786.nodandroid.ui.components.PopoutLayer
import io.github.ichiro786.nodandroid.ui.components.behindPopout
import io.github.ichiro786.nodandroid.ui.components.rememberPopoutState
import androidx.compose.ui.semantics.clearAndSetSemantics
import io.github.ichiro786.nodandroid.ui.components.SettingsHeader
import io.github.ichiro786.nodandroid.ui.screens.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

internal sealed interface NodRoute {
    @Serializable data object Chat : NodRoute
    @Serializable data object Tasks : NodRoute
    @Serializable data class TaskDetail(val id: String) : NodRoute
    @Serializable data object Activity : NodRoute
    @Serializable data object Trust : NodRoute
    @Serializable data object Skills : NodRoute
    @Serializable data object Settings : NodRoute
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
    @Serializable data class Prepared(val id: String) : NodRoute
}

internal fun trustSegment(name: String?): TrustSegment? = TrustSegment.entries.firstOrNull { it.name == name }

/** Header title for a destination drawn with Settings chrome (back arrow, no pill nav). */
internal fun settingsChromeTitle(apps: Boolean, trustPage: TrustSegment?, usage: Boolean, notifications: Boolean) = when {
    apps -> "Apps and channels"
    trustPage != null -> trustPage.title()
    usage -> "All activity"
    notifications -> "Notifications"
    else -> "Settings"
}

internal enum class NodTab(val title: String, val route: NodRoute) {
    Chat("Chat", NodRoute.Chat),
    Tasks("Tasks", NodRoute.Tasks),
    Activity("Activity", NodRoute.Activity),
    Trust("Trust", NodRoute.Trust),
}

/** Screens whose task cards a task page grows out of. */
private enum class Chrome { None, Floating, Settings }

private fun NavDestination.listsTasks() = hasRoute<NodRoute.Tasks>() || hasRoute<NodRoute.Activity>()

private fun NavDestination.isTab() = NodTab.entries.any { hasRoute(it.route::class) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodApp(
    alertIntent: android.content.Intent?,
    consumeAlert: () -> Unit,
    repository: NodRepository,
    appearance: Appearance,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onShowMessageInfoChange: (Boolean) -> Unit = {},
    onContentReady: () -> Unit = {},
    pickProfilePhoto: (((Uri?) -> Unit) -> Boolean)? = null,
) {
    // Root-level registration for tests/previews; MainActivity supplies its own
    // pre-STARTED launcher in production.
    var profilePhotoResult by remember { mutableStateOf<((Uri?) -> Unit)?>(null) }
    val rootPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        profilePhotoResult?.invoke(uri); profilePhotoResult = null
    }
    val pickPhoto: ((Uri?) -> Unit) -> Boolean = pickProfilePhoto ?: { result ->
        profilePhotoResult = result
        launchProfilePhotoPicker(primary = { rootPhotoPicker.launch(arrayOf("image/*")) })
            .also { if (!it) profilePhotoResult = null }
    }
    // The shell needs stream membership and turn identity, never each incoming token.
    val shell = remember(repository) { repository.home.map { it.withoutReplyText() } }
    val initial = remember(repository) { repository.home.value.withoutReplyText() }
    val home by shell.collectAsStateWithLifecycle(initial)
    if (home.connection == Connection.Loading) return
    val pairLink by repository.pairLink.collectAsStateWithLifecycle()
    pairLink?.let { PairLinkPrompt(it, home, repository) }
    if (home.origin == null) {
        PairScreen(home, repository)
        SideEffect(onContentReady)
        return
    }
    val models = repository.models ?: return
    val work = repository.work ?: return
    val library = repository.library ?: return
    val trust = repository.trust ?: return
    val companion = repository.companion ?: return
    val modelState by models.state.collectAsStateWithLifecycle()
    if (modelState.setup != ModelSetup.None) {
        key(models) {
            ModelsScreen(models, modelState, onboarding = true, limits = work,
                onExit = { models.deferSetup { repository.finishSetup(defer = true) } },
                onFinish = { models.finishSetup { repository.finishSetup() } })
        }
        SideEffect(onContentReady)
        return
    }
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    if (entry != null) SideEffect(onContentReady)
    val inSkills = entry?.destination?.hasRoute<NodRoute.Skills>() == true
    val selected = if (inSkills) NodTab.Trust else NodTab.entries.firstOrNull { entry?.destination?.hasRoute(it.route::class) == true }
    val inTask = entry?.destination?.hasRoute<NodRoute.TaskDetail>() == true
    val settings = entry?.destination?.hasRoute<NodRoute.Settings>() == true
    val inApps = entry?.destination?.hasRoute<NodRoute.Apps>() == true
    val inChannel = entry?.destination?.hasRoute<NodRoute.Channel>() == true
    val inArtifacts = entry?.destination?.hasRoute<NodRoute.Artifacts>() == true
    val trustPage = entry?.takeIf { it.destination.hasRoute<NodRoute.TrustPage>() }
        ?.let { trustSegment(it.toRoute<NodRoute.TrustPage>().segment) ?: TrustSegment.Memory }
    val inUsage = entry?.destination?.hasRoute<NodRoute.Usage>() == true
    val inNotifications = entry?.destination?.hasRoute<NodRoute.Notifications>() == true
    val settingsChrome = settings || inApps || trustPage != null || inUsage || inNotifications
    val inVoice = entry?.destination?.hasRoute<NodRoute.Voice>() == true
    val inModels = entry?.destination?.hasRoute<NodRoute.Models>() == true
    val inPrepared = entry?.destination?.hasRoute<NodRoute.Prepared>() == true
    val haze = rememberHazeState()
    val agent = io.github.ichiro786.nodandroid.ui.components.rememberAgentSheetState()
    var handoff by remember(home.origin, home.botId) { mutableStateOf<String?>(null) }
    var chatPrefill by rememberSaveable(home.origin, home.botId) { mutableStateOf<String?>(null) }
    var requestedFile by rememberSaveable(home.origin, home.botId, home.thread) { mutableStateOf<ArrayList<String>?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    fun openDrawer() {
        focus.clearFocus()
        scope.launch { drawer.open() }
    }
    val memory by repository.drawer.collectAsStateWithLifecycle()
    val profile = rememberLocalProfile(home.origin)
    val cycle = remember(home.bots, home.botId, home.liveStatus(), memory.botOrder) { botCycle(home, memory.botOrder) }
    val drafts = remember(models) { mutableMapOf<Pair<String?, String>, androidx.compose.ui.text.input.TextFieldValue>() }
    val reads = remember(work) { mutableMapOf<String, WorkRead<*>>() }
    var taskSegment by remember(work) { mutableStateOf<TaskSegment?>(null) }
    var chatPanel by remember(models, home.botId) { mutableStateOf<String?>(null) }
    var searchTerm by remember(models, home.botId) { mutableStateOf("") }
    var targetSection by remember(home.origin) { mutableStateOf<SettingsSection?>(null) }
    val openSettings: () -> Unit = { targetSection = null; nav.navigate(NodRoute.Settings) { launchSingleTop = true } }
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
    var taskOrigin by remember { mutableStateOf<Rect?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(home.refreshCount, home.refreshing, home.botId) {
        io.github.ichiro786.nodandroid.data.PhoneAlerts(context.applicationContext).viewed(home)
    }
    LaunchedEffect(alertIntent, home.online, home.bots) {
        val intent = alertIntent ?: return@LaunchedEffect
        val generation = intent.getStringExtra("generation") ?: return@LaunchedEffect
        val local = io.github.ichiro786.nodandroid.data.PhoneAlerts(context.applicationContext)
        if (generation != local.generation || !home.online) return@LaunchedEffect
        consumeAlert()
        val bot = intent.getStringExtra("bot")
        if (bot != null && home.bots.none { it.id == bot }) {
            switchTab(NodTab.Tasks)
            return@LaunchedEffect
        }
        repository.selectChat(bot)
        val task = intent.getStringExtra("task")
        if (task == null) switchTab(NodTab.Chat)
        else {
            switchTab(NodTab.Tasks)
            if (runCatching { java.util.UUID.fromString(task) }.isSuccess) {
                taskOrigin = null
                nav.navigate(NodRoute.TaskDetail(task)) { launchSingleTop = true }
            }
        }
    }
    val prefill: (String) -> Unit = { text ->
        if (repository.safeInput(text)) {
            chatPrefill = text
            switchTab(NodTab.Chat)
        }
    }
    val safe = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val keyboard = WindowInsets.ime.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val topSpace by animateDpAsState(
        targetValue = headerClearance(settingsChrome),
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Header clearance",
    )
    // Destination content reads current state even when NavHost keeps the same graph.
    val currentAppearance by rememberUpdatedState(appearance)
    val currentModels by rememberUpdatedState(models)
    val currentWork by rememberUpdatedState(work)
    val currentLibrary by rememberUpdatedState(library)
    val currentTrust by rememberUpdatedState(trust)
    val currentCompanion by rememberUpdatedState(companion)
    var feedback by remember { mutableStateOf(false) }
    val openUsage: () -> Unit = { nav.navigate(NodRoute.Usage) { launchSingleTop = true } }
    val openSkills: () -> Unit = { nav.navigate(NodRoute.Skills) { launchSingleTop = true } }
    val chatName by rememberUpdatedState(home.bot?.name ?: "chat")
    val currentPrefill by rememberUpdatedState(prefill)
    val currentModelState by rememberUpdatedState(modelState)
    var changeAddress by remember { mutableStateOf(false) }
    var bannerHeight by remember { mutableStateOf(72.dp) }
    val density = LocalDensity.current
    val slide = with(density) { 30.dp.roundToPx() } * if (layoutDirection == LayoutDirection.Rtl) -1 else 1
    val motion = MaterialTheme.motionScheme
    val transitions = remember(slide, motion) { NavTransitions(slide, motion.defaultSpatialSpec(), motion.defaultSpatialSpec()) }
    val gate = remember { DestinationGate() }

    val pillNav = !settingsChrome && !inModels && !inTask
    val chromePadding = ChromePadding(safe, keyboard,
        top = topSpace + if (home.error != null) bannerHeight else 0.dp,
        pillNav = pillNav, side = 16.dp)

    val popout = rememberPopoutState()
    val picker = remember { PickerState() }
    val voice = remember { VoicePose() }
    val tray = repository.uploads
    val hasAttachments by remember(tray) { tray.files.map { it.isNotEmpty() } }
        .collectAsStateWithLifecycle(remember(tray) { tray.files.value.isNotEmpty() })
    val chat = selected == NodTab.Chat
    val dock = rememberDock(safe, keyboard, chat,
        drawer.isOpen || drawer.isAnimationRunning || picker.request != null || popout.current != null ||
            agent.visible || voice.recording != null || chatPanel != null || handoff != null)
    val phoneSettings = key(companion) { rememberPhoneSettings(companion, home.online) }
    CompositionLocalProvider(LocalPhoneSettings provides phoneSettings, LocalDock provides dock, LocalVoicePose provides voice, LocalConnection provides home.connection, LocalChrome provides (entry?.id to chromePadding), LocalPopout provides popout, LocalPicker provides picker, LocalReads provides reads,
        io.github.ichiro786.nodandroid.ui.components.LocalAgentSheet provides agent) {
    Box(Modifier.fillMaxSize()) {
    ModalNavigationDrawer(
        modifier = Modifier.behindPopout(popout).then(if (popout.current == null && picker.request == null) Modifier else Modifier.clearAndSetSemantics { }),
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen || (selected != null && !inSkills),
        drawerContent = {
            NodDrawer(drawer, haze, home, memory, selected, repository::safeInput, repository::chatVisited, repository::togglePin,
                onChat = { repository.selectChat(it); switchTab(NodTab.Chat) },
                onManage = { switchTab(NodTab.Chat); chatPanel = "Chats" },
                onSearch = {
                    switchTab(NodTab.Chat)
                    searchTerm = it
                    chatPanel = "Search chat"
                },
                cycle = cycle, machine = profile.machine, onReorder = repository::reorderBots,
                onPlace = {
                    when (it) {
                        DrawerPlace.Apps -> openApps()
                        DrawerPlace.Artifacts -> openArtifacts()
                        DrawerPlace.Settings -> openSettings()
                    }
                },
            )
        },
    ) {
    Surface(
        Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Box(Modifier.fillMaxSize()) {
            val source = if (Build.VERSION.SDK_INT >= 31) Modifier.hazeSource(haze) else Modifier
            Box(
                Modifier.fillMaxSize().then(source).background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.TopCenter,
            ) {
                NavHost(
                    navController = nav,
                    startDestination = NodRoute.Chat,
                    enterTransition = {
                        val row = taskOrigin.takeIf {
                            initialState.destination.listsTasks() && targetState.destination.hasRoute<NodRoute.TaskDetail>()
                        }
                        if (row == null) gate.switching() else gate.growing(targetState, row)
                        transitions.enter(navMotion(initialState.destination.isTab(), targetState.destination.isTab(),
                            pop = false, grows = row != null))
                    },
                    exitTransition = {
                        val grows = taskOrigin != null && initialState.destination.listsTasks() &&
                            targetState.destination.hasRoute<NodRoute.TaskDetail>()
                        transitions.exit(navMotion(initialState.destination.isTab(), targetState.destination.isTab(),
                            pop = false, grows = grows))
                    },
                    popEnterTransition = {
                        val folds = gate.grewFrom(initialState) && targetState.destination.listsTasks()
                        if (folds) gate.growing(initialState) else gate.switching()
                        transitions.enter(navMotion(initialState.destination.isTab(), targetState.destination.isTab(), pop = true, grows = folds))
                    },
                    popExitTransition = {
                        val folds = gate.grewFrom(initialState) && targetState.destination.listsTasks()
                        transitions.exit(navMotion(initialState.destination.isTab(), targetState.destination.isTab(), pop = true, grows = folds))
                    },
                    predictivePopEnterTransition = { edge ->
                        gate.swiping(initialState, edge)
                        transitions.swipeEnter(gate.direction)
                    },
                    predictivePopExitTransition = { transitions.swipeExit(gate.direction) },
                ) {
                    place<NodRoute.Chat>(gate) {
                        key(currentModels, home.botId, home.thread) {
                            VoiceHost(repository) {
                                ChatScreen(home, repository, padding, chatPrefill, { chatPrefill = null },
                                    { switchTab(NodTab.Tasks) }, { chatPanel = "Chats" }, openArtifacts,
                                    requestedFile?.let { Attachment(it[0], it[1], it.getOrNull(2)?.ifEmpty { null }) }, { requestedFile = null },
                                    { nav.navigate(NodRoute.Channel(it)) { launchSingleTop = true } }, {
                                    nav.navigate(NodRoute.Apps(it)) { launchSingleTop = true }
                                }, { nav.navigate(NodRoute.Models) { launchSingleTop = true } }, openUsage,
                                    { taskOrigin = null; nav.navigate(NodRoute.TaskDetail(it)) { launchSingleTop = true } },
                                    handoff = handoff, drafts = drafts, showMessageInfo = appearance.showMessageInfo,
                                    openPage = { page ->
                                        when (page) {
                                            "/" -> switchTab(NodTab.Chat)
                                            "/apps", "/channels" -> openApps()
                                            "/vault", "/settings/memory" -> {
                                                val segment = if (page == "/vault") TrustSegment.Vault else TrustSegment.Memory
                                                nav.navigate(NodRoute.TrustPage(segment.name)) { launchSingleTop = true }
                                            }
                                            "/settings/voice" -> nav.navigate(NodRoute.Voice) { launchSingleTop = true }
                                            "/settings/notifications" -> nav.navigate(NodRoute.Notifications) { launchSingleTop = true }
                                            "/settings", "/settings/privacy", "/settings/computer-use", "/settings/server" -> {
                                                targetSection = when (page) {
                                                    "/settings/server" -> SettingsSection.Server
                                                    "/settings/privacy" -> SettingsSection.Privacy
                                                    "/settings/computer-use" -> SettingsSection.ComputerUse
                                                    else -> null
                                                }
                                                nav.navigate(NodRoute.Settings) { launchSingleTop = true }
                                            }
                                        }
                                    },
                                    openPrepared = { id -> nav.navigate(NodRoute.Prepared(id)) { launchSingleTop = true } })
                            }
                        }
                    }
                    place<NodRoute.Tasks>(gate) {
                        key(currentWork, home.botId) {
                            TasksScreen(home, repository, currentWork, padding,
                                { id, origin ->
                                    taskOrigin = origin
                                    nav.navigate(NodRoute.TaskDetail(id))
                                }, currentPrefill, taskSegment) { taskSegment = null }
                        }
                    }
                    place<NodRoute.TaskDetail>(gate) { detail ->
                        key(currentWork, home.botId) {
                            TaskDetailScreen(detail.toRoute<NodRoute.TaskDetail>().id, home, repository, currentWork,
                                currentModels, currentModelState, padding, currentPrefill,
                                { switchTab(NodTab.Chat) },
                                { botId -> repository.selectChat(botId); switchTab(NodTab.Chat) })
                        }
                    }
                    place<NodRoute.Activity>(gate) {
                        key(currentWork) {
                            val made = workRead(currentLibrary, home.refreshCount, keep = "artifactRail") { currentLibrary.artifacts("", null, "newest") }
                            val rails = ActivityRails(made,
                                openTask = { id, origin -> taskOrigin = origin; nav.navigate(NodRoute.TaskDetail(id)) },
                                openTasks = { taskSegment = it; switchTab(NodTab.Tasks) },
                                openArtifacts = openArtifacts, openHistory = openUsage,
                                openPrepared = { id -> nav.navigate(NodRoute.Prepared(id)) { launchSingleTop = true } })
                            ActivityScreen(home, repository, currentWork, padding, rails) { switchTab(NodTab.Chat) }
                        }
                    }
                    place<NodRoute.Trust>(gate) {
                        key(currentTrust) {
                            TrustScreen(home, currentTrust, currentWork, padding, null, {},
                                openSkills, { taskOrigin = null; nav.navigate(NodRoute.TaskDetail(it)) { launchSingleTop = true } }) { switchTab(NodTab.Activity) }
                        }
                    }
                    place<NodRoute.Skills>(gate) {
                        key(currentTrust) { SkillsScreen(currentTrust, padding, home.online) }
                    }
                    place<NodRoute.Settings>(gate) {
                        LaunchedEffect(currentModels) {
                            if (currentModelState.snapshot == null) currentModels.load()
                        }
                        SettingsScreen(home, repository, companion = currentCompanion,
                            trust = currentTrust, work = currentWork, library = currentLibrary,
                            appearance = currentAppearance,
                            padding = padding,
                            onThemeModeChange = onThemeModeChange,
                            onAmoledChange = onAmoledChange,
                            onDynamicColorChange = onDynamicColorChange,
                            onShowMessageInfoChange = onShowMessageInfoChange,
                            modelSummary = currentModelState.snapshot?.let {
                                it.describe(it.selection) ?: "No chat model selected"
                            },
                            onOpenModels = { nav.navigate(NodRoute.Models) { launchSingleTop = true } },
                            section = targetSection,
                            onOpenApps = openApps,
                            onOpenNotifications = { nav.navigate(NodRoute.Notifications) { launchSingleTop = true } },
                            onOpenVoice = { nav.navigate(NodRoute.Voice) { launchSingleTop = true } },
                            onFeedback = { feedback = true },
                            onOpenArtifacts = openArtifacts,
                            onReconnect = { repository.clearPairErrors(); changeAddress = true },
                            onOpenSpending = openUsage,
                            onOpenTrust = { nav.navigate(NodRoute.TrustPage(it.name)) { launchSingleTop = true } },
                            onOpenSkills = openSkills,
                            pickProfilePhoto = pickPhoto,
                        )
                    }
                    place<NodRoute.TrustPage>(gate) { page ->
                        val segment = trustSegment(page.toRoute<NodRoute.TrustPage>().segment) ?: TrustSegment.Memory
                        key(currentTrust, currentWork) {
                            TrustPageScreen(segment, home, currentTrust, currentWork, padding, openSkills, { taskOrigin = null; nav.navigate(NodRoute.TaskDetail(it)) { launchSingleTop = true } }, openUsage)
                        }
                    }
                    place<NodRoute.Usage>(gate) {
                        key(currentWork) { ActivityScreen(home, repository, currentWork, padding, null) { switchTab(NodTab.Chat) } }
                    }
                    place<NodRoute.Notifications>(gate) {
                        key(currentCompanion) {
                            NotificationsScreen(currentCompanion, currentWork, home.online, padding) {
                                nav.navigate(NodRoute.Channel("telegram")) { launchSingleTop = true }
                            }
                        }
                    }
                    place<NodRoute.Apps>(gate) { apps ->
                        key(currentLibrary) {
                            AppsScreen(currentLibrary, padding, apps.toRoute<NodRoute.Apps>().proposal) {
                                nav.navigate(NodRoute.Channel(it))
                            }
                        }
                    }
                    place<NodRoute.Channel>(gate) { channel ->
                        key(currentLibrary) {
                            ChannelScreen(currentLibrary, channel.toRoute<NodRoute.Channel>().provider, padding)
                        }
                    }
                    place<NodRoute.Artifacts>(gate) {
                        key(currentLibrary) {
                            ArtifactsScreen(currentLibrary, padding, chatName) { file ->
                                requestedFile = arrayListOf(file.id, file.name, file.mimeType.orEmpty())
                                switchTab(NodTab.Chat)
                            }
                        }
                    }
                    place<NodRoute.Voice>(gate) {
                        key(currentCompanion) {
                            VoiceScreen(currentCompanion, home.online, padding) {
                                nav.navigate(NodRoute.Models) { launchSingleTop = true }
                            }
                        }
                    }
                    place<NodRoute.Models>(gate) {
                        key(currentModels) {
                            ModelsScreen(currentModels, currentModelState, onboarding = false, health = repository.health.collectAsStateWithLifecycle().value, onExit = { nav.popBackStack() })
                        }
                    }
                    place<NodRoute.Prepared>(gate) { page ->
                        key(currentCompanion) {
                            PreparedScreen(page.toRoute<NodRoute.Prepared>().id, home, currentCompanion, padding, repository)
                        }
                    }
                }
            }

            // The two headers and the pill belong to this scaffold. They change hands like everything else: one leaves, then the other arrives.
            val header = if (settingsChrome) Chrome.Settings else if (inModels) Chrome.None else Chrome.Floating
            val headerTitle = remember { arrayOf("Settings") }
            if (settingsChrome) headerTitle[0] = settingsChromeTitle(inApps, trustPage, inUsage, inNotifications)
            AnimatedContent(header, Modifier.align(Alignment.TopCenter), transitionSpec = { chromeThrough() }, label = "Header") { chrome ->
                when (chrome) {
                    Chrome.Settings -> SettingsHeader(haze, onBack = { nav.popBackStack() }, title = headerTitle[0])
                    Chrome.None -> Spacer(Modifier.fillMaxWidth())
                    Chrome.Floating -> FloatingHeader(haze, if (selected == NodTab.Chat) voice.over(home.state) else home.state, null, ::openDrawer, openSettings,
                        onBack = if (inTask || inChannel || inArtifacts || inSkills || inVoice || inPrepared) ({ nav.popBackStack() }) else null,
                        chat = home.bot?.name?.takeIf { selected == NodTab.Chat }, onChat = { chatPanel = "Chats" },
                        profile = profile, agent = agent, browserActive = home.handoffTurn != null || home.browsing != null,
                        next = cycle.nextChat()?.takeIf {
                            selected == NodTab.Chat && !hasAttachments && !voice.mediaBusy && !agent.visible
                        },
                        switchChat = { id ->
                            // Recheck live state at release, including a send started mid-gesture.
                            if (repository.uploads.files.value.isEmpty() && !voice.mediaBusy) {
                                focus.clearFocus()
                                repository.selectChat(id)
                            }
                        })
                }
            }
            if (feedback) FeedbackSheet(currentCompanion, repository.remote) { feedback = false }
            chatPanel?.let { action ->
                ChatPanel(action, home, repository, modelState.snapshot, searchTerm) { chatPanel = null }
            }
            home.error?.let { error ->
                Surface(Modifier.align(Alignment.TopCenter).padding(top = safe.calculateTopPadding() + topSpace)
                    .padding(horizontal = 16.dp).widthIn(max = 640.dp).fillMaxWidth().onSizeChanged { bannerHeight = with(density) { it.height.toDp() + 8.dp } }, shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(if (home.connection == Connection.Unauthorized) "This phone isn’t paired any more" else "Can’t reach your computer", style = MaterialTheme.typography.titleMedium)
                        Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({ repository.clearPairErrors(); changeAddress = true }) { Text(if (home.connection == Connection.Unauthorized) "Pair again" else "Find it again") }
                            TextButton(repository::retry, enabled = !home.refreshing) { Text(if (home.refreshing) "Trying…" else "Try again") }
                        }
                    }
                }
            }
            AnimatedVisibility(pillNav, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(motion.defaultSpatialSpec()) { it } + fadeIn(motion.defaultEffectsSpec()),
                exit = slideOutVertically(motion.defaultSpatialSpec()) { it } + fadeOut(pillOutSpec()),
            ) {
                Box(Modifier.fillMaxWidth().then(if (chat) Modifier else Modifier.dockShade(MaterialTheme.colorScheme.background, nav = true)), contentAlignment = Alignment.BottomCenter) {
                    FloatingPillNav(
                        hazeState = haze,
                        selectedTab = selected,
                        badges = navBadges(home, selected),
                        onSelectTab = ::switchTab,
                        modifier = Modifier
                            .windowInsetsPadding(
                                WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
                            )
                            .bottomPadding(dock.navPadding),
                    )
                }
            }
        }
    }
    }
    io.github.ichiro786.nodandroid.ui.components.CallTransfer(agent, voice.over(home.state))
    AgentSheet(agent, home, work, if (selected == NodTab.Chat) voice.over(home.state) else home.state,
        models = models, health = repository.health.collectAsStateWithLifecycle().value,
        takeOver = { agent.close(); handoff = it }, ask = { repository.send(AskForPage); agent.close() }, stop = repository::stop,
        openTask = { agent.close(); taskOrigin = null; nav.navigate(NodRoute.TaskDetail(it)) }, openTasks = { agent.close(); switchTab(NodTab.Tasks) },
        openArtifacts = { agent.close(); openArtifacts() })
    handoff?.let { HandoffViewer(it, repository) { handoff = null } }
    PopoutLayer(popout)
    PickerLayer(picker, haze)
    AnimatedVisibility(changeAddress, enter = slideInVertically(motion.defaultSpatialSpec()) { it / 6 } + fadeIn(motion.defaultEffectsSpec()),
        exit = slideOutVertically(motion.fastSpatialSpec()) { it / 6 } + fadeOut(motion.fastEffectsSpec())) {
        PairScreen(home, repository) { changeAddress = false }
    }
    }
    }
}
