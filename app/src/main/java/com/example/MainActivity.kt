package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.MainViewModel
import com.example.ui.screens.CalibrationScreen
import com.example.ui.screens.CameraTrackingScreen
import com.example.ui.screens.CursorConfigScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExternalControlScreen
import com.example.ui.screens.ProfilesAndInputsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.VirtualMouseTheme

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_CURSOR = "cursor"
const val ROUTE_CALIBRATION = "calibration"
const val ROUTE_CAMERA = "camera"
const val ROUTE_EXTERNAL = "external"
const val ROUTE_PROFILES = "profiles"

private data class NavTab(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val TopLevelTabs =
  listOf(
    NavTab(ROUTE_DASHBOARD, "Mouse", Icons.Filled.Mouse, Icons.Outlined.Mouse),
    NavTab(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
  )

private fun subRouteTitle(route: String): String? =
  when (route) {
    ROUTE_CAMERA -> "Hand-Controlled Mouse Settings"
    ROUTE_EXTERNAL -> "API Mouse Settings"
    ROUTE_CURSOR -> "Cursor Appearance & Mapping"
    ROUTE_CALIBRATION -> "Trackpad & Stabilization"
    ROUTE_PROFILES -> "Profiles & Config Backup"
    else -> null
  }

class MainActivity : ComponentActivity() {
  private val viewModel: MainViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      VirtualMouseTheme {
        VirtualMouseRoot(viewModel = viewModel)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VirtualMouseRoot(viewModel: MainViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD
  val snackbarHostState = remember { SnackbarHostState() }
  val subTitle = subRouteTitle(currentRoute)

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshDiagnostics()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(currentRoute) {
    snackbarHostState.currentSnackbarData?.dismiss()
  }

  LaunchedEffect(uiState.statusBannerMessage) {
    val msg = uiState.statusBannerMessage ?: return@LaunchedEffect
    snackbarHostState.currentSnackbarData?.dismiss()
    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
    viewModel.clearBanner()
  }

  val navigateTopTab: (String) -> Unit = { route ->
    if (route == ROUTE_SETTINGS) {
      navController.navigate(ROUTE_SETTINGS) {
        popUpTo(ROUTE_DASHBOARD) { inclusive = false }
        launchSingleTop = true
      }
    } else {
      navController.navigate(ROUTE_DASHBOARD) {
        popUpTo(ROUTE_DASHBOARD) { inclusive = false }
        launchSingleTop = true
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      containerColor = ObsidianBg,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        if (subTitle != null) {
          TopAppBar(
            title = { Text(subTitle, style = MaterialTheme.typography.titleMedium) },
            navigationIcon = {
              IconButton(
                onClick = { navController.popBackStack() },
                modifier = Modifier.testTag("settings_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                  contentDescription = "Back to Settings",
                )
              }
            },
            colors =
              TopAppBarDefaults.topAppBarColors(
                containerColor = SlateSurface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
              ),
          )
        }
      },
      bottomBar = {
        if (!useNavRail && subTitle == null) {
          NavigationBar(containerColor = SlateSurface) {
            TopLevelTabs.forEach { tab ->
              val selected =
                if (tab.route == ROUTE_SETTINGS) currentRoute != ROUTE_DASHBOARD
                else currentRoute == ROUTE_DASHBOARD
              NavigationBarItem(
                selected = selected,
                onClick = { navigateTopTab(tab.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label, maxLines = 1, softWrap = false) },
                modifier = Modifier.testTag("nav_${tab.route}"),
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (useNavRail) {
          NavigationRail(containerColor = SlateSurface) {
            TopLevelTabs.forEach { tab ->
              val selected =
                if (tab.route == ROUTE_SETTINGS) currentRoute != ROUTE_DASHBOARD
                else currentRoute == ROUTE_DASHBOARD
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTopTab(tab.route) },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label, maxLines = 1, softWrap = false) },
                modifier = Modifier.testTag("nav_${tab.route}"),
              )
            }
          }
        }

        NavHost(
          navController = navController,
          startDestination = ROUTE_DASHBOARD,
          modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
          composable(ROUTE_DASHBOARD) {
            DashboardScreen(
              uiState = uiState,
              onSelectMode = viewModel::selectControlMode,
              onReportModeError = viewModel::reportModeError,
              onDismissModeError = viewModel::clearModeError,
              onTogglePause = viewModel::togglePause,
              onEmergencyStop = viewModel::emergencyStop,
              onOpenSettings = {
                navController.navigate(ROUTE_SETTINGS) { launchSingleTop = true }
              },
            )
          }

          composable(ROUTE_SETTINGS) {
            SettingsScreen(
              uiState = uiState,
              onSetLowMemoryMode = viewModel::setLowMemoryMode,
              onRefreshDiagnostics = viewModel::refreshDiagnostics,
              onOpenCameraSettings = {
                navController.navigate(ROUTE_CAMERA) { launchSingleTop = true }
              },
              onOpenApiSettings = {
                navController.navigate(ROUTE_EXTERNAL) { launchSingleTop = true }
              },
              onOpenCursorSettings = {
                navController.navigate(ROUTE_CURSOR) { launchSingleTop = true }
              },
              onOpenCalibration = {
                navController.navigate(ROUTE_CALIBRATION) { launchSingleTop = true }
              },
              onOpenProfiles = {
                navController.navigate(ROUTE_PROFILES) { launchSingleTop = true }
              },
            )
          }

          composable(ROUTE_CURSOR) {
            CursorConfigScreen(
              uiState = uiState,
              onUpdateAppearance = viewModel::updateAppearance,
              onUpdateMapping = viewModel::updateMapping,
            )
          }

          composable(ROUTE_CALIBRATION) {
            CalibrationScreen(
              uiState = uiState,
              onSendNormalized = viewModel::sendTrackpadNormalized,
              onSendDelta = viewModel::sendTrackpadDelta,
              onClickAction = viewModel::testClick,
              onDoubleClickAction = viewModel::testDoubleClick,
              onLongClickAction = viewModel::testLongClick,
              onToggleDragAction = viewModel::testToggleDrag,
              onScrollAction = viewModel::testScroll,
              onSystemAction = viewModel::testSystemAction,
              onSelectPreset = viewModel::selectStabilizationPreset,
              onUpdateStabilization = viewModel::updateStabilization,
              onUpdateMapping = viewModel::updateMapping,
            )
          }

          composable(ROUTE_CAMERA) {
            CameraTrackingScreen(
              uiState = uiState,
              onStartCamera = viewModel::startCameraHandTracking,
              onStopCamera = viewModel::stopCameraHandTracking,
              onUpdateConfig = viewModel::updateHandTrackingConfig,
              onCalibrateHand = viewModel::calibrateHandSkinTone,
              onResetSkinDefaults = viewModel::resetHandSkinBaseline,
              onActivateSource = viewModel::activateHandTrackingSource,
              onRefreshDiagnostics = viewModel::refreshDiagnostics,
            )
          }

          composable(ROUTE_EXTERNAL) {
            ExternalControlScreen(
              uiState = uiState,
              onStartServer = viewModel::startNetworkServer,
              onStopServer = viewModel::stopNetworkServer,
              onUpdateConfig = viewModel::updateNetworkConfig,
              onRegenerateToken = viewModel::regenerateAuthToken,
              onDisconnectClient = viewModel::disconnectNetworkClient,
              onDisconnectAllClients = viewModel::disconnectAllNetworkClients,
              onActivateExternalSource = viewModel::activateExternalInputSource,
              onStartCursor = viewModel::startCursor,
              onEnableWatchdog = viewModel::setWatchdogTimeout,
            )
          }

          composable(ROUTE_PROFILES) {
            ProfilesAndInputsScreen(
              uiState = uiState,
              onSelectInputSource = viewModel::selectInputSource,
              onSetWatchdogTimeout = viewModel::setWatchdogTimeout,
              onApplyProfile = viewModel::applyProfile,
              onSaveCustomProfile = viewModel::saveNewCustomProfile,
              onDeleteCustomProfile = viewModel::deleteCustomProfile,
              onExportSettings = viewModel::exportSettingsToUri,
              onImportSettings = viewModel::importSettingsFromUri,
              onOpenCamera = {
                navController.navigate(ROUTE_CAMERA) { launchSingleTop = true }
              },
            )
          }
        }
      }
    }
  }
}
