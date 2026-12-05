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
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Mouse
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.ViewModule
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.ui.screens.PermissionsDiagnosticsScreen
import com.example.ui.screens.ProfilesAndInputsScreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.VirtualMouseTheme

const val ROUTE_DASHBOARD = "dashboard"
const val ROUTE_CURSOR = "cursor"
const val ROUTE_CALIBRATION = "calibration"
const val ROUTE_CAMERA = "camera"
const val ROUTE_EXTERNAL = "external"
const val ROUTE_PROFILES = "profiles"
const val ROUTE_PERMISSIONS = "permissions"

private data class NavTab(
  val route: String,
  val label: String,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
)

private val CompactTabs =
  listOf(
    NavTab(ROUTE_DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    NavTab(ROUTE_CURSOR, "Cursor", Icons.Filled.Mouse, Icons.Outlined.Mouse),
    NavTab(ROUTE_CALIBRATION, "Calibrate", Icons.Filled.Tune, Icons.Outlined.Tune),
    NavTab(ROUTE_EXTERNAL, "API", Icons.Filled.Hub, Icons.Outlined.Hub),
    NavTab(ROUTE_PROFILES, "Profiles", Icons.Filled.ViewModule, Icons.Outlined.ViewModule),
    NavTab(ROUTE_PERMISSIONS, "System", Icons.Filled.Security, Icons.Outlined.Security),
  )

private val RailTabs =
  listOf(
    NavTab(ROUTE_DASHBOARD, "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    NavTab(ROUTE_CURSOR, "Cursor", Icons.Filled.Mouse, Icons.Outlined.Mouse),
    NavTab(ROUTE_CALIBRATION, "Calibrate", Icons.Filled.Tune, Icons.Outlined.Tune),
    NavTab(ROUTE_CAMERA, "Camera", Icons.Filled.Videocam, Icons.Outlined.Videocam),
    NavTab(ROUTE_EXTERNAL, "API", Icons.Filled.Hub, Icons.Outlined.Hub),
    NavTab(ROUTE_PROFILES, "Profiles", Icons.Filled.ViewModule, Icons.Outlined.ViewModule),
    NavTab(ROUTE_PERMISSIONS, "System", Icons.Filled.Security, Icons.Outlined.Security),
  )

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

@Composable
fun VirtualMouseRoot(viewModel: MainViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD
  val snackbarHostState = remember { SnackbarHostState() }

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

  LaunchedEffect(uiState.statusBannerMessage) {
    val msg = uiState.statusBannerMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearBanner()
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavRail = maxWidth >= 600.dp

    Scaffold(
      containerColor = ObsidianBg,
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      bottomBar = {
        if (!useNavRail) {
          NavigationBar(containerColor = SlateSurface) {
            CompactTabs.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationBarItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(ROUTE_DASHBOARD) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
                icon = {
                  Icon(
                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label, maxLines = 1, softWrap = false, fontSize = 10.sp) },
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
            RailTabs.forEach { tab ->
              val selected = currentRoute == tab.route
              NavigationRailItem(
                selected = selected,
                onClick = {
                  navController.navigate(tab.route) {
                    popUpTo(ROUTE_DASHBOARD) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                },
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
              onStartCursor = viewModel::startCursor,
              onStopCursor = viewModel::stopCursor,
              onTogglePause = viewModel::togglePause,
              onEmergencyStop = viewModel::emergencyStop,
              onSelectProfile = viewModel::applyProfile,
              onOpenCalibration = {
                navController.navigate(ROUTE_CALIBRATION) { launchSingleTop = true }
              },
              onOpenCamera = {
                navController.navigate(ROUTE_CAMERA) { launchSingleTop = true }
              },
              onOpenPermissions = {
                navController.navigate(ROUTE_PERMISSIONS) { launchSingleTop = true }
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

          composable(ROUTE_PERMISSIONS) {
            PermissionsDiagnosticsScreen(
              uiState = uiState,
              onSetLowMemoryMode = viewModel::setLowMemoryMode,
              onRefreshDiagnostics = viewModel::refreshDiagnostics,
            )
          }
        }
      }
    }
  }
}
