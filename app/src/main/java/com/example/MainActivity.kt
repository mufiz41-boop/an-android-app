package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.StepSixDatabase
import com.example.data.model.TrackingMode
import com.example.data.model.UiState
import com.example.data.preferences.StepPreferences
import com.example.data.repository.StepSixRepository
import com.example.sensor.DailyStepSensorManager
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LiveRunScreen
import com.example.ui.screens.ProfileSettingsScreen
import com.example.ui.screens.RunHistoryScreen
import com.example.ui.screens.RunReplayDetailScreen
import com.example.ui.theme.StepSixTheme
import com.example.ui.viewmodel.StepSixViewModel

const val ROUTE_HOME = "home"
const val ROUTE_RUN = "live_run"
const val ROUTE_HISTORY = "history"
const val ROUTE_PROFILE = "profile"
const val ROUTE_RUN_DETAIL = "run_detail/{runId}"

private data class BottomNavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

private val navItems = listOf(
    BottomNavItem(
        route = ROUTE_HOME,
        label = "Beranda",
        selectedIcon = Icons.Rounded.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_home",
    ),
    BottomNavItem(
        route = ROUTE_RUN,
        label = "Lari",
        selectedIcon = Icons.AutoMirrored.Rounded.DirectionsRun,
        unselectedIcon = Icons.AutoMirrored.Rounded.DirectionsRun,
        testTag = "nav_run",
    ),
    BottomNavItem(
        route = ROUTE_HISTORY,
        label = "Riwayat",
        selectedIcon = Icons.Rounded.Route,
        unselectedIcon = Icons.Outlined.Route,
        testTag = "nav_history",
    ),
    BottomNavItem(
        route = ROUTE_PROFILE,
        label = "Profil",
        selectedIcon = Icons.Rounded.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_profile",
    ),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            StepSixTheme {
                StepSixAppShell()
            }
        }
    }
}

@Composable
fun StepSixAppShell() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val viewModel: StepSixViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = StepSixDatabase.getInstance(app).stepSixDao()
                val prefs = StepPreferences(app)
                StepSixViewModel(
                    repository = StepSixRepository(dao, prefs),
                    stepPreferences = prefs,
                )
            }
        },
    )

    val stepPreferences = remember(context) { StepPreferences(context.applicationContext) }
    val stepSensorManager = remember(context, stepPreferences) {
        DailyStepSensorManager(context.applicationContext, stepPreferences, scope)
    }

    var hasActivityPerm by remember { mutableStateOf(stepSensorManager.hasActivityPermission()) }
    val sensorAvailable by stepSensorManager.sensorAvailable.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner, stepSensorManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasActivityPerm = stepSensorManager.hasActivityPermission()
                stepSensorManager.startIfPermitted()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                stepSensorManager.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        stepSensorManager.startIfPermitted()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stepSensorManager.stop()
        }
    }

    val profileState by viewModel.userProfile.collectAsStateWithLifecycle()
    val runsState by viewModel.runsState.collectAsStateWithLifecycle()
    val dailyStatsState by viewModel.dailyStatsState.collectAsStateWithLifecycle()
    val trackingState by viewModel.activeTracking.collectAsStateWithLifecycle()
    val preferredMode by viewModel.preferredMode.collectAsStateWithLifecycle()
    val hardwareSteps by viewModel.hardwareTodaySteps.collectAsStateWithLifecycle()
    val actionMessage by viewModel.actionMessage.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    LaunchedEffect(hardwareSteps) {
        if (hardwareSteps > 0L) {
            viewModel.syncHardwareStepsToLocalDb(hardwareSteps)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(actionMessage) {
        val msg = actionMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionMessage()
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in navItems.map { it.route }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = item.label,
                                    )
                                },
                                label = { Text(item.label) },
                                modifier = Modifier.testTag(item.testTag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HOME,
                    ) {
                        composable(ROUTE_HOME) {
                            HomeDashboardScreen(
                                profileState = profileState,
                                runsState = runsState,
                                dailyStatsState = dailyStatsState,
                                hardwareTodaySteps = hardwareSteps,
                                preferredMode = preferredMode,
                                hasActivityPermission = hasActivityPerm,
                                stepSensorAvailable = sensorAvailable,
                                onActivityPermissionResult = {
                                    hasActivityPerm = stepSensorManager.hasActivityPermission()
                                    stepSensorManager.startIfPermitted()
                                },
                                onToggleBatterySaver = { enabled ->
                                    viewModel.selectTrackingMode(
                                        if (enabled) TrackingMode.BATTERY_SAVER else TrackingMode.BALANCED
                                    )
                                },
                                onStartRunClick = { navigateTopLevel(ROUTE_RUN) },
                                onOpenRunDetail = { run ->
                                    navController.navigate("run_detail/${run.id}")
                                },
                                onOpenAllHistory = { navigateTopLevel(ROUTE_HISTORY) },
                            )
                        }

                        composable(ROUTE_RUN) {
                            LiveRunScreen(
                                trackingState = trackingState,
                                isSaving = isSaving,
                                onSelectTrackingMode = { mode ->
                                    viewModel.selectTrackingMode(mode)
                                },
                                onSaveRun = { title, snapshot ->
                                    viewModel.saveFinishedRun(title, snapshot) { newRunId ->
                                        navController.navigate("run_detail/$newRunId")
                                    }
                                },
                                onDiscardRun = { snapshot ->
                                    viewModel.discardFinishedRun(snapshot)
                                },
                            )
                        }

                        composable(ROUTE_HISTORY) {
                            RunHistoryScreen(
                                runsState = runsState,
                                onOpenRunDetail = { run ->
                                    navController.navigate("run_detail/${run.id}")
                                },
                            )
                        }

                        composable(ROUTE_PROFILE) {
                            ProfileSettingsScreen(
                                profileState = profileState,
                                onSavePreferences = { name, goal, weight, saverDefault ->
                                    viewModel.updateUserPreferences(name, goal, weight, saverDefault)
                                },
                            )
                        }

                        composable(
                            route = ROUTE_RUN_DETAIL,
                            arguments = listOf(navArgument("runId") { type = NavType.StringType }),
                        ) { entry ->
                            val runId = entry.arguments?.getString("runId").orEmpty()
                            val runs = (runsState as? UiState.Success)?.data.orEmpty()
                            val selectedRun = runs.firstOrNull { it.id == runId }
                            RunReplayDetailScreen(
                                run = selectedRun,
                                onBack = { navController.popBackStack() },
                                onRenameRun = { newTitle ->
                                    if (selectedRun != null) {
                                        viewModel.renameRun(selectedRun.id, newTitle)
                                    }
                                },
                                onDeleteRun = {
                                    if (selectedRun != null) {
                                        viewModel.deleteRun(selectedRun.id) {
                                            navController.popBackStack()
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
