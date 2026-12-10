package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ai.configureAppCheck
import com.example.ui.JannatViewModel
import com.example.ui.screens.AppsScreen
import com.example.ui.screens.ControlsScreen
import com.example.ui.screens.JannatHomeScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.JannatTheme

private const val ROUTE_JANNAT = "jannat"
private const val ROUTE_CONTROLS = "controls"
private const val ROUTE_APPS = "apps"
private const val ROUTE_SETTINGS = "settings"

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val jannatDestinations = listOf(
    NavDestination(
        route = ROUTE_JANNAT,
        labelRes = R.string.nav_assistant,
        selectedIcon = Icons.Filled.GraphicEq,
        unselectedIcon = Icons.Outlined.GraphicEq,
        testTag = "nav_jannat"
    ),
    NavDestination(
        route = ROUTE_CONTROLS,
        labelRes = R.string.nav_controls,
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_controls"
    ),
    NavDestination(
        route = ROUTE_APPS,
        labelRes = R.string.nav_apps,
        selectedIcon = Icons.Filled.Apps,
        unselectedIcon = Icons.Outlined.Apps,
        testTag = "nav_apps"
    ),
    NavDestination(
        route = ROUTE_SETTINGS,
        labelRes = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_settings"
    )
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val viewModel: JannatViewModel = viewModel()
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            JannatTheme(themeStyle = settings.themeStyle) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    JannatAppRoot(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun JannatAppRoot(viewModel: JannatViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_JANNAT

    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val voiceRmsDb by viewModel.voiceRmsDb.collectAsStateWithLifecycle()
    val isBackgroundRunning by viewModel.isBackgroundRunning.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val deviceStatus by viewModel.deviceStatus.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val filteredApps by viewModel.filteredApps.collectAsStateWithLifecycle()
    val totalAppsCount by viewModel.totalInstalledAppsCount.collectAsStateWithLifecycle()
    val appSearchQuery by viewModel.appSearchQuery.collectAsStateWithLifecycle()
    val inputText by viewModel.inputText.collectAsStateWithLifecycle()

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    var pendingStartListening by remember { mutableStateOf(false) }
    var pendingStartBackground by remember { mutableStateOf(false) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (pendingStartBackground) {
            pendingStartBackground = false
            viewModel.setBackgroundServiceEnabled(context, true)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) {
            if (pendingStartBackground) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    pendingStartBackground = false
                    viewModel.setBackgroundServiceEnabled(context, true)
                }
            } else if (pendingStartListening) {
                pendingStartListening = false
                viewModel.startVoiceListening()
            }
        } else {
            pendingStartBackground = false
            pendingStartListening = false
        }
    }

    val requestBackgroundStart: () -> Unit = {
        if (!hasMicPermission) {
            pendingStartBackground = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingStartBackground = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setBackgroundServiceEnabled(context, true)
        }
    }

    val onOrbOrMicTapped: () -> Unit = {
        if (!hasMicPermission) {
            pendingStartListening = true
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.onOrbOrMicTapped()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshDeviceState()
    }

    val navigateTo: (String) -> Unit = { route ->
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
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        jannatDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = if (dest.route == ROUTE_JANNAT) {
                                settings.assistantName
                            } else {
                                stringResource(dest.labelRes)
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        jannatDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = if (dest.route == ROUTE_JANNAT) {
                                settings.assistantName
                            } else {
                                stringResource(dest.labelRes)
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag(dest.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_JANNAT
                    ) {
                        composable(ROUTE_JANNAT) {
                            JannatHomeScreen(
                                assistantName = settings.assistantName,
                                girlVoiceLabel = settings.girlVoice.displayName,
                                voiceState = voiceState,
                                partialTranscript = partialTranscript,
                                voiceRmsDb = voiceRmsDb,
                                isBackgroundRunning = isBackgroundRunning,
                                hasMicPermission = hasMicPermission,
                                lastError = lastError,
                                messages = messages,
                                inputText = inputText,
                                onInputChange = viewModel::updateInputText,
                                onSendCommand = viewModel::sendTextCommand,
                                onQuickPrompt = viewModel::sendQuickCommand,
                                onOrbTapped = onOrbOrMicTapped,
                                onToggleBackground = {
                                    if (isBackgroundRunning) {
                                        viewModel.setBackgroundServiceEnabled(context, false)
                                    } else {
                                        requestBackgroundStart()
                                    }
                                },
                                onRenameAssistant = viewModel::updateAssistantName,
                                onSpeakMessage = viewModel::speakReply,
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onDismissError = viewModel::clearError
                            )
                        }
                        composable(ROUTE_CONTROLS) {
                            ControlsScreen(
                                assistantName = settings.assistantName,
                                deviceStatus = deviceStatus,
                                shortcuts = shortcuts,
                                onQuickControl = viewModel::executeQuickControl,
                                onRunShortcut = { prompt ->
                                    viewModel.sendQuickCommand(prompt)
                                    navigateTo(ROUTE_JANNAT)
                                },
                                onAddShortcut = viewModel::addShortcut,
                                onDeleteShortcut = viewModel::deleteShortcut,
                                onRefreshStatus = viewModel::refreshDeviceState
                            )
                        }
                        composable(ROUTE_APPS) {
                            AppsScreen(
                                assistantName = settings.assistantName,
                                apps = filteredApps,
                                totalCount = totalAppsCount,
                                allowAllApps = settings.allowAllApps,
                                blockedPackages = settings.blockedPackages,
                                searchQuery = appSearchQuery,
                                onSearchQueryChange = viewModel::updateAppSearchQuery,
                                onToggleAllowAll = viewModel::setAllowAllApps,
                                onToggleAppAllowed = viewModel::setPackageAllowed,
                                onQuickOpenByName = { appName ->
                                    viewModel.executeQuickControl("OPEN_APP", appName, "$appName khol rahi hoon.")
                                },
                                onLaunchApp = viewModel::launchInstalledApp
                            )
                        }
                        composable(ROUTE_SETTINGS) {
                            SettingsScreen(
                                settings = settings,
                                isBackgroundRunning = isBackgroundRunning,
                                hasMicPermission = hasMicPermission,
                                hasContactsPermission = hasContactsPermission,
                                onUpdateAssistantName = viewModel::updateAssistantName,
                                onSelectGirlVoice = viewModel::updateGirlVoice,
                                onSelectTheme = viewModel::updateThemeStyle,
                                onToggleCloudGirlVoice = viewModel::updateUseCloudGirlVoice,
                                onToggleBackground = { enable ->
                                    if (enable) {
                                        requestBackgroundStart()
                                    } else {
                                        viewModel.setBackgroundServiceEnabled(context, false)
                                    }
                                },
                                onToggleAllowAllApps = viewModel::setAllowAllApps,
                                onRequestMicPermission = {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onRequestContactsPermission = {
                                    contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                },
                                onToggleContinuous = viewModel::updateContinuousListening,
                                onToggleWakeWord = viewModel::updateWakeWordOnly,
                                onToggleAutoSpeak = viewModel::updateAutoSpeak,
                                onSpeechRateChange = viewModel::updateSpeechRate,
                                onLanguageSelected = viewModel::updateLanguage,
                                onTestVoice = viewModel::testVoice,
                                onClearHistory = viewModel::clearHistory
                            )
                        }
                    }
                }
            }
        }
    }
}
