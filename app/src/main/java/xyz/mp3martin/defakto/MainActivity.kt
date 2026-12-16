package xyz.mp3martin.defakto

import xyz.mp3martin.defakto.ui.theme.LocalAppColors

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.draw.drawWithContent
import com.kyant.backdrop.drawPlainBackdrop
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.kyant.backdrop.effects.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import xyz.mp3martin.defakto.ui.components.liquid.LiquidBottomTabs
import xyz.mp3martin.defakto.ui.components.BottomFadeScrim
import xyz.mp3martin.defakto.ui.components.TopBarScrim
import xyz.mp3martin.defakto.ui.components.UpdateDialog
import xyz.mp3martin.defakto.ui.components.liquid.LiquidIconButton
import xyz.mp3martin.defakto.ui.components.liquid.LiquidTopBarIconButton
import xyz.mp3martin.defakto.ui.components.liquid.LocalLiquidBottomTabScale
import xyz.mp3martin.defakto.ui.components.liquid.LocalLiquidBottomTabValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import xyz.mp3martin.defakto.data.db.Entry
import xyz.mp3martin.defakto.data.db.EntryKind
import xyz.mp3martin.defakto.ui.AppViewModel
import xyz.mp3martin.defakto.ui.SyncState
import xyz.mp3martin.defakto.ui.screens.DashboardScreen
import xyz.mp3martin.defakto.ui.screens.EditorScreen
import xyz.mp3martin.defakto.ui.screens.EntriesScreen
import xyz.mp3martin.defakto.ui.screens.EntryDetailSheet
import xyz.mp3martin.defakto.ui.screens.MoreScreen
import xyz.mp3martin.defakto.ui.screens.OnboardingScreen
import xyz.mp3martin.defakto.ui.screens.TaxScreen
import xyz.mp3martin.defakto.ui.theme.DefaktoTheme
import xyz.mp3martin.defakto.ui.theme.Emerald
import kotlin.system.exitProcess

private enum class MainTab(val icon: ImageVector) {
    DASHBOARD(Icons.Filled.Home),
    ENTRIES(Icons.Filled.Description),
    TAX(Icons.Filled.Calculate),
    MORE(Icons.Filled.Settings),
}

class MainActivity : ComponentActivity() {
    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        splashScreen.setKeepOnScreenCondition { !appViewModel.uiState.value.isSettingsLoaded }
        val openTab = intent?.getStringExtra("open_tab")
        val taxYear = intent?.getIntExtra("tax_year", -1)?.takeIf { it > 0 }
        setContent {
            val prefs = remember { getSharedPreferences("defakto_ui", Context.MODE_PRIVATE) }
            // Theme mode: SYSTEM by default; migrate the old dark_theme boolean once.
            var themeMode by remember {
                val saved = prefs.getString("theme_mode", null)
                val initial = when {
                    saved != null -> runCatching { xyz.mp3martin.defakto.ui.theme.ThemeMode.valueOf(saved) }
                        .getOrDefault(xyz.mp3martin.defakto.ui.theme.ThemeMode.SYSTEM)
                    prefs.contains("dark_theme") ->
                        if (prefs.getBoolean("dark_theme", true)) xyz.mp3martin.defakto.ui.theme.ThemeMode.DARK
                        else xyz.mp3martin.defakto.ui.theme.ThemeMode.LIGHT
                    else -> xyz.mp3martin.defakto.ui.theme.ThemeMode.SYSTEM
                }
                mutableStateOf(initial)
            }
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                xyz.mp3martin.defakto.ui.theme.ThemeMode.DARK -> true
                xyz.mp3martin.defakto.ui.theme.ThemeMode.LIGHT -> false
                xyz.mp3martin.defakto.ui.theme.ThemeMode.SYSTEM -> systemDark
            }
            DefaktoTheme(darkTheme = darkTheme) {
                DefaktoAppRoot(
                    openTab = openTab,
                    taxYear = taxYear,
                    darkTheme = darkTheme,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themeMode = mode
                        prefs.edit().putString("theme_mode", mode.name).apply()
                    },
                )
            }
        }
    }

    companion object {
        fun restartApp(context: Context) {
            val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(intent)
            exitProcess(0)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaktoAppRoot(
    openTab: String?,
    taxYear: Int?,
    darkTheme: Boolean,
    themeMode: xyz.mp3martin.defakto.ui.theme.ThemeMode,
    onThemeModeChange: (xyz.mp3martin.defakto.ui.theme.ThemeMode) -> Unit,
) {
    val vm: AppViewModel = viewModel()
    val settings by vm.settings.collectAsState()
    val message by vm.message.collectAsState()
    val requestRestart by vm.requestRestart.collectAsState()
    val navController = rememberNavController()
    var searchSignal by remember { mutableIntStateOf(0) }

    val context = androidx.compose.ui.platform.LocalContext.current

    // Show the system notification permission dialog by itself once per process
    // (after onboarding completes, or on cold start for returning users) when
    // reminders are on and the prompt is not snoozed or dismissed. The recovery
    // card appears only after a denial.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.onNotificationPermissionResult(granted)
    }
    var autoNotifPromptAttempted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings?.onboarded, settings?.remindersEnabled, settings?.notifPromptSnoozedUntil, settings?.notifPromptDismissedForever) {
        val s = settings ?: return@LaunchedEffect
        if (autoNotifPromptAttempted) return@LaunchedEffect
        if (!s.onboarded || !s.remindersEnabled || s.notifPromptDismissedForever) return@LaunchedEffect
        if (System.currentTimeMillis() < s.notifPromptSnoozedUntil) return@LaunchedEffect
        if (Build.VERSION.SDK_INT < 33) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        autoNotifPromptAttempted = true
        xyz.mp3martin.defakto.ui.components.markNotificationsRequested(context)
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    LaunchedEffect(message) {
        message?.let {
            val duration = if (it.length > 40) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
            Toast.makeText(context, it, duration).show()
            vm.consumeMessage()
        }
    }

    LaunchedEffect(requestRestart) {
        if (requestRestart) {
            vm.consumeRestart()
            MainActivity.restartApp(context)
        }
    }

    // Status/navigation bar icon tint follows the in-app theme (dark icons on light theme).
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val window = (view.context as android.app.Activity).window
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }

    val appStrings = remember(settings?.appLanguage) {
        xyz.mp3martin.defakto.domain.AppStrings.forLanguage(settings?.appLanguage)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        xyz.mp3martin.defakto.domain.LocalAppStrings provides appStrings,
    ) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.fillMaxSize()) {
            // The start destination is decided ONCE when settings first load.
            // It must never change afterwards: re-launching the wizard from Settings
            // saves onboarded=false mid-wizard, and a changing startDestination
            // would reset the NavHost backstack and bounce the user to step 1.
            val loaded = settings != null
            val startDestination = remember(loaded) {
                if (!loaded) null else if (settings?.onboarded == true) "main" else "onboarding"
            }
            if (!loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Defakto", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        CircularProgressIndicator()
                    }
                }
            } else {
                NavHost(
                    navController = navController,
                    startDestination = startDestination ?: "onboarding",
                ) {
                    composable(
                        route = "onboarding",
                        enterTransition = { fadeIn(tween(150)) },
                        exitTransition = { fadeOut(tween(150)) },
                        popEnterTransition = { fadeIn(tween(150)) },
                        popExitTransition = { fadeOut(tween(150)) },
                    ) {
                        OnboardingScreen(vm = vm, onFinished = {
                            // First launch: onboarding is the root, navigate to main.
                            // Re-launch from Settings: main is already below us, just pop back to it.
                            if (!navController.popBackStack("main", false)) {
                                navController.navigate("main") { popUpTo("onboarding") { inclusive = true } }
                            }
                        })
                    }
                    composable("main") {
                        MainScaffold(
                            vm = vm,
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            initialTab = openTab,
                            taxYear = taxYear,
                            searchSignal = searchSignal,
                            onSearchClick = { searchSignal++ },
                            onNewEntry = { kind ->
                                navController.navigate("editor/new?kind=$kind")
                            },
                            onEditEntry = { entry ->
                                navController.navigate("editor/${entry.id}?kind=${entry.kind}")
                            },
                            onLaunchWizard = {
                                navController.navigate("onboarding")
                            },
                        )
                    }
                    composable(
                        route = "editor/{entryId}?kind={kind}",
                        arguments = listOf(
                            navArgument("entryId") { type = NavType.StringType; nullable = true; defaultValue = "new" },
                            navArgument("kind") { type = NavType.StringType; defaultValue = EntryKind.INVOICE.name },
                        ),
                        enterTransition = { fadeIn(tween(150)) },
                        exitTransition = { fadeOut(tween(150)) },
                        popEnterTransition = { fadeIn(tween(150)) },
                        popExitTransition = { fadeOut(tween(150)) },
                    ) { backStack ->
                        val entryIdRaw = backStack.arguments?.getString("entryId")
                        val kind = backStack.arguments?.getString("kind") ?: EntryKind.INVOICE.name
                        EditorScreen(
                            vm = vm,
                            entryId = if (entryIdRaw.isNullOrBlank() || entryIdRaw == "new") null else entryIdRaw,
                            initialKind = kind,
                            onClose = { navController.popBackStack() },
                            onSaved = { navController.popBackStack() },
                        )
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScaffold(
    vm: AppViewModel,
    themeMode: xyz.mp3martin.defakto.ui.theme.ThemeMode,
    onThemeModeChange: (xyz.mp3martin.defakto.ui.theme.ThemeMode) -> Unit,
    initialTab: String?,
    taxYear: Int?,
    searchSignal: Int,
    onSearchClick: () -> Unit,
    onNewEntry: (String) -> Unit,
    onEditEntry: (Entry) -> Unit,
    onLaunchWizard: () -> Unit = {},
) {
    var tabName by rememberSaveable {
        mutableStateOf(
            when (initialTab) {
                "tax" -> MainTab.TAX.name
                else -> MainTab.DASHBOARD.name
            }
        )
    }
    val tab = runCatching { MainTab.valueOf(tabName) }.getOrDefault(MainTab.DASHBOARD)
    // All four tabs stay composed below (visibility/z-order switching only), so
    // a tab switch never tears down or re-inflates a heavy screen mid-animation,
    // and the bottom bar orb stays independent of destination composition.
    var openDriveSignal by remember { mutableIntStateOf(0) }
    var settingsReselectSignal by remember { mutableIntStateOf(0) }
    var settingsSubpageTitle by remember { mutableStateOf<String?>(null) }
    var settingsSubpageBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var detailEntry by remember { mutableStateOf<Entry?>(null) }
    val settings by vm.settings.collectAsState()
    val syncState by vm.syncState.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val s = settings

    LaunchedEffect(taxYear) { taxYear?.let { vm.setSelectedYear(it) } }
    LaunchedEffect(searchSignal) {
        if (searchSignal > 0) tabName = MainTab.ENTRIES.name
    }

    // Also check filing reminders whenever the app comes back to the foreground,
    // in case the OS delayed the daily background run (battery optimization).
    // Drive sync check is throttled inside the ViewModel (30 s, and the
    // repository skips it while unlinked or restore-pending).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) { vm.refreshSystemStates(); vm.checkFilingRemindersNow(); vm.checkDriveSyncNow() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val strings = xyz.mp3martin.defakto.domain.appStrings()
    fun syncStatusMessage(): String {
        val st = settings
        return when (syncState) {
            SyncState.SYNCING -> strings.syncMsgSyncing
            SyncState.PENDING -> strings.syncMsgPending
            SyncState.SYNCED -> {
                val last = st?.lastSyncedAt
                if (last == null) strings.syncMsgSyncedNone
                else strings.syncMsgSyncedRel.format(relativeTimeCz(last, strings.lang))
            }
            SyncState.ERROR -> strings.syncMsgError
            SyncState.DISCONNECTED -> strings.syncMsgNotConnected
            SyncState.OFFLINE -> if (st?.driveRootFolderId == null) strings.syncMsgNotConnected else strings.syncMsgOffline
        }
    }

    val backdropBackground = MaterialTheme.colorScheme.background
    val backdrop = rememberLayerBackdrop {
        drawRect(backdropBackground)
        drawContent()
    }
    // Edge-to-edge: tab content draws full-screen behind the floating bars and
    // applies these insets itself, so content scrolls underneath the glass.
    val contentPadding = PaddingValues(
        top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 64.dp,
        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp,
    )

    BackHandler(enabled = tab != MainTab.DASHBOARD) {
        tabName = MainTab.DASHBOARD.name
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
            // Keep every tab mounted and cached: switching only flips visibility
            // and z-order, never tearing down or rebuilding a destination screen.
            MainTab.entries.forEach { tabItem ->
                val isActive = tabItem == tab
                Box(
                    Modifier.fillMaxSize()
                        .zIndex(if (isActive) 1f else 0f)
                        .graphicsLayer { alpha = if (isActive) 1f else 0f }
                        .then(if (!isActive) Modifier.clearAndSetSemantics { } else Modifier)
                        .then(if (!isActive) Modifier.consumePointerBlocker() else Modifier)
                ) {
                    when (tabItem) {
                        MainTab.DASHBOARD -> DashboardScreen(
                            vm,
                            onOpenTax = { tabName = MainTab.TAX.name },
                            contentPadding = contentPadding,
                            onCreateInvoice = { onNewEntry(EntryKind.INVOICE.name) },
                        )
                        MainTab.ENTRIES -> EntriesScreen(
                            vm, searchSignal = searchSignal, contentPadding = contentPadding,
                            onCreateInvoice = { onNewEntry(EntryKind.INVOICE.name) },
                            onEntrySelected = { detailEntry = it },
                        )
                        MainTab.TAX -> TaxScreen(vm, initialYear = taxYear, contentPadding = contentPadding)
                        MainTab.MORE -> MoreScreen(
                            vm,
                            themeMode = themeMode,
                            onThemeModeChange = onThemeModeChange,
                            onLaunchWizard = onLaunchWizard,
                            openDriveSignal = openDriveSignal,
                            settingsReselectSignal = settingsReselectSignal,
                            onSubpageChanged = { title, onBack ->
                                settingsSubpageTitle = title
                                settingsSubpageBack = onBack
                            },
                            contentPadding = contentPadding,
                            scaffoldBackdrop = backdrop,
                        )
                    }
                }
            }
        }

        // Progressive gradient scrim over the scrolling content (iOS 26 style top bar):
        // no blur, just a smooth vertical gradient of the theme background
        // (0.90 at the top edge, 0.65 behind the title and buttons, fading to
        // transparent below the header), masked with DstIn, so content
        // scrolling underneath stays sharp.
        // Dark backgrounds stay dark: no milky light tint fogging white text.
        // Plain backdrop: no highlight rim rectangle.
        // The Settings subpage header below is rendered above this scrim in
        // the same zIndex(10) top-bar layer as the TopAppBar title, so the
        // smooth gradient fades scrolled content under it like the main tabs.
        TopBarScrim(backdrop = backdrop, modifier = Modifier.align(Alignment.TopCenter))
        BottomFadeScrim(modifier = Modifier.align(Alignment.BottomCenter))

        // Clean borderless top bar over the content (no glass slab). Inside a
        // Settings subpage it is not rendered at all: the floating back header
        // below replaces it on the left without an overlapping container.
        if (!(tabName == MainTab.MORE.name && settingsSubpageTitle != null)) {
        TopAppBar(
            modifier = Modifier.align(Alignment.TopCenter).zIndex(10f),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
            title = {
                // Inside a Settings subpage the floating back header shows the
                // subpage title instead, so hide the redundant outer title.
                if (!(tabName == MainTab.MORE.name && settingsSubpageTitle != null)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // On the Settings tab the company name would duplicate the
                    // profile card right below, so show the app name there instead.
                    // Light mode only: a faint shadow lifts the dark title over cards.
                    val titleTextStyle = LocalTextStyle.current.copy(
                        fontWeight = FontWeight.Bold,
                        shadow = if (MaterialTheme.colorScheme.background.luminance() >= 0.5f) {
                            Shadow(color = Color.Black.copy(alpha = 0.15f), offset = Offset(0f, 1.5f), blurRadius = 4f)
                        } else {
                            null
                        }
                    )
                    Text(
                        if (tabName == MainTab.MORE.name) "Defakto" else s?.name?.ifBlank { "Defakto" } ?: "Defakto",
                        style = titleTextStyle
                    )
                    if (tabName != MainTab.MORE.name && !s?.ico.isNullOrBlank()) {
                        Box(
                            modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text("IČO ${s.ico}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                }
            },
        )
        }

        // Settings subpage header in the same top-bar layer (zIndex 10, above
        // TopBarScrim) as the TopAppBar and the Drive/Search icons. The back
        // button is a plain IconButton on a surface circle: it must not sample
        // the activity backdrop (no Liquid controls), so it cannot trigger a
        // RenderThread crash. End padding clears the top-right icons.
        settingsSubpageTitle?.let { subpageTitle ->
            if (tabName == MainTab.MORE.name) {
                Row(
                    modifier = Modifier.align(Alignment.TopCenter).zIndex(10f).fillMaxWidth()
                        .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
                        .height(64.dp)
                        .padding(start = 16.dp, end = 96.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Box fixes the visual circle at 40.dp like the top-right
                    // icons; a bare IconButton would expand to its 48.dp
                    // minimum touch target.
                    Box(
                        modifier = Modifier.size(40.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center,
                    ) {
                        IconButton(
                            onClick = { settingsSubpageBack?.invoke() },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.backWord, tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Text(
                        subpageTitle,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            shadow = if (MaterialTheme.colorScheme.background.luminance() >= 0.5f) {
                                Shadow(color = Color.Black.copy(alpha = 0.15f), offset = Offset(0f, 1.5f), blurRadius = 4f)
                            } else {
                                null
                            }
                        ),
                        maxLines = 1,
                    )
                }
            }
        }

        // Unclipped overlay sibling (not TopAppBar actions): TopAppBar clips
        // its actions row to the app bar bounds, which sliced the
        // jelly-stretched icons at a hard trim line mid-gesture.
        Row(
            modifier = Modifier.align(Alignment.TopEnd).zIndex(10f)
                .padding(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp, end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LiquidTopBarIconButton(
                onClick = {
                    // Always open Google Drive settings, regardless of sync state.
                    tabName = MainTab.MORE.name
                    openDriveSignal++
                },
                backdrop = backdrop,
            ) {
                when (syncState) {
                    SyncState.SYNCED -> Icon(Icons.Filled.CloudDone, contentDescription = strings.syncDescSynced, tint = LocalAppColors.current.success)
                    SyncState.SYNCING -> Icon(Icons.Filled.Sync, contentDescription = strings.syncDescSyncing, tint = MaterialTheme.colorScheme.primary)
                    SyncState.PENDING -> Icon(Icons.Filled.CloudUpload, contentDescription = strings.syncDescPending, tint = LocalAppColors.current.warning)
                    SyncState.ERROR -> Icon(Icons.Filled.CloudOff, contentDescription = strings.syncDescError, tint = MaterialTheme.colorScheme.error)
                    SyncState.OFFLINE, SyncState.DISCONNECTED -> Icon(Icons.Filled.CloudOff, contentDescription = strings.syncDescOffline, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LiquidTopBarIconButton(
                onClick = onSearchClick,
                backdrop = backdrop,
            ) {
                Icon(Icons.Filled.Search, contentDescription = strings.searchDocumentsDesc, tint = MaterialTheme.colorScheme.onSurface)
            }
        }

        val selectedTabIndex = remember {
            { runCatching { MainTab.valueOf(tabName) }.getOrDefault(MainTab.DASHBOARD).ordinal }
        }
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(10f)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LiquidBottomTabs(
                selectedTabIndex = selectedTabIndex,
                onTabSelected = { index ->
                    val dest = MainTab.entries[index]
                    if (dest == MainTab.MORE && tabName == MainTab.MORE.name) settingsReselectSignal++
                    tabName = dest.name
                },
                onTabReselected = { index ->
                    if (MainTab.entries[index] == MainTab.MORE && tabName == MainTab.MORE.name) settingsReselectSignal++
                },
                backdrop = backdrop,
                tabsCount = 4,
                modifier = Modifier.weight(1f),
            ) {
                GlassTabItem(
                    index = 0,
                    label = strings.navOverview,
                    icon = MainTab.DASHBOARD.icon,
                    onClick = { tabName = MainTab.DASHBOARD.name },
                )
                GlassTabItem(
                    index = 1,
                    label = strings.navDocuments,
                    icon = MainTab.ENTRIES.icon,
                    onClick = { tabName = MainTab.ENTRIES.name },
                )
                GlassTabItem(
                    index = 2,
                    label = strings.navTaxes,
                    icon = MainTab.TAX.icon,
                    onClick = { tabName = MainTab.TAX.name },
                )
                GlassTabItem(
                    index = 3,
                    label = strings.navMore,
                    icon = MainTab.MORE.icon,
                    onClick = {
                        if (tabName == MainTab.MORE.name) settingsReselectSignal++
                        tabName = MainTab.MORE.name
                    },
                )
            }
            LiquidIconButton(
                onClick = { onNewEntry(EntryKind.INVOICE.name) },
                backdrop = backdrop,
                tint = Emerald,
            ) {
                Icon(Icons.Filled.Add, contentDescription = strings.newDocumentDesc, tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }

        // In-window glass detail sheet overlay above all scaffold chrome; it
        // samples the recorded content layer from outside that subtree.
        detailEntry?.let { selectedEntry ->
            EntryDetailSheet(
                vm = vm,
                entryParam = selectedEntry,
                dialogBackdrop = backdrop,
                onDismiss = { detailEntry = null },
                onEdit = { detailEntry = null; onEditEntry(selectedEntry) },
            )
        }

        if (updateState.release != null) {
            UpdateDialog(vm = vm, state = updateState, backdrop = backdrop)
        }
    }

}

/** Swallows pointer input so inactive cached tabs never receive touches. */
private fun Modifier.consumePointerBlocker(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            event.changes.forEach { it.consume() }
        }
    }
}

@Composable
private fun RowScope.GlassTabItem(index: Int, label: String, icon: ImageVector, onClick: () -> Unit) {
    val currentTabScale = LocalLiquidBottomTabScale.current.invoke()
    val orbValue = LocalLiquidBottomTabValue.current.invoke()
    val proximity = (1f - kotlin.math.abs(index - orbValue)).coerceIn(0f, 1f)
    val tint = androidx.compose.ui.graphics.lerp(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.primary,
        proximity,
    )
    Column(
        modifier = Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = null, indication = null) { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(23.dp).graphicsLayer {
                scaleX = currentTabScale
                scaleY = currentTabScale
            },
        )
        Text(label, color = tint, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Plain relative time in the UI language (date fallback). */
private fun relativeTimeCz(epochMillis: Long, lang: String = "cs"): String {
    val en = lang == "en"
    val diffMin = (System.currentTimeMillis() - epochMillis) / 60_000L
    return when {
        diffMin < 1 -> if (en) "just now" else "právě teď"
        diffMin == 1L -> if (en) "a minute ago" else "před minutou"
        diffMin < 60 -> if (en) "$diffMin min ago" else "před $diffMin min"
        diffMin < 120 -> if (en) "an hour ago" else "před hodinou"
        diffMin < 60 * 48 -> if (en) "${diffMin / 60} h ago" else "před ${diffMin / 60} h"
        diffMin < 60 * 24 * 2 -> if (en) "a day ago" else "před dnem"
        diffMin < 60 * 24 * 30 -> if (en) "${diffMin / (60 * 24)} days ago" else "před ${diffMin / (60 * 24)} dny"
        else -> java.time.LocalDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(epochMillis), java.time.ZoneId.systemDefault(),
        ).format(java.time.format.DateTimeFormatter.ofPattern("d. M. yyyy"))
    }
}
