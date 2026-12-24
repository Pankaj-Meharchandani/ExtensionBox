package com.extensionbox.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import com.extensionbox.app.ui.components.AppScaffold
import com.extensionbox.app.ui.components.UpdateAvailableDialog
import com.extensionbox.app.ui.components.openReleasePage
import com.extensionbox.app.ui.screens.*
import com.extensionbox.app.ui.theme.ExtensionBoxTheme
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    private val REQUEST_PERMISSION_RESULT_LISTENER = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            // Handle permission result
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeHelper.apply(this)
        enableEdgeToEdge()
        requestPerms()

        // Shizuku setup
        Shizuku.addRequestPermissionResultListener(REQUEST_PERMISSION_RESULT_LISTENER)

        setContent {
            val themeIndex by Prefs.getIntFlow(this, "app_theme", ThemeHelper.DEFAULT).collectAsState(initial = ThemeHelper.DEFAULT)
            val onboardingCompleted by Prefs.getBoolFlow(this, "onboarding_completed", false).collectAsState(initial = null)
            
            // Re-apply activity theme when index changes (for window background etc)
            LaunchedEffect(themeIndex) {
                ThemeHelper.apply(this@MainActivity)
            }

            ExtensionBoxTheme {
                when (onboardingCompleted) {
                    false -> {
                        WelcomeScreen(
                            onFinish = {
                                Prefs.setBool(this@MainActivity, "onboarding_completed", true)
                            }
                        )
                    }
                    true -> {
                        MainApp()
                    }
                    null -> {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {}
                    }
                }
            }
        }
    }

    private fun requestPerms() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACTIVITY_RECOGNITION)
                != PackageManager.PERMISSION_GRANTED
            ) perms.add(Manifest.permission.ACTIVITY_RECOGNITION)
        }
        if (perms.isNotEmpty()) permissionLauncher.launch(perms.toTypedArray())
    }

    override fun onDestroy() {
        super.onDestroy()
        Shizuku.removeRequestPermissionResultListener(REQUEST_PERMISSION_RESULT_LISTENER)
    }
}

sealed class Screen(val route: String, val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    data object Dashboard : Screen("dashboard", "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard)
    data object Extensions : Screen("extensions", "Extensions", Icons.Filled.Extension, Icons.Outlined.Extension)
    data object Tools : Screen("tools", "Tools", Icons.Filled.Build, Icons.Outlined.Build)
    data object Settings : Screen("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    data object About : Screen("about", "About", Icons.Filled.Info, Icons.Outlined.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var availableUpdate by remember { mutableStateOf<UpdateRelease?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val latest = UpdateReleaseChecker.check(BuildConfig.VERSION_NAME)
        if (latest != null) availableUpdate = latest
    }

    availableUpdate?.takeUnless { updateDismissed }?.let { release ->
        UpdateAvailableDialog(
            release = release,
            onLater = {
                updateDismissed = true
            },
            onUpdate = {
                updateDismissed = true
                openReleasePage(context, release.pageUrl)
            }
        )
    }

    val navController = rememberNavController()
    val screens = listOf(Screen.Dashboard, Screen.Extensions, Screen.Tools, Screen.Settings)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    
    val currentScreen = screens.find { it.route == currentDestination?.route } ?: Screen.Dashboard
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val dashboardViewModel: com.extensionbox.app.ui.viewmodel.DashboardViewModel = androidx.lifecycle.viewmodel.compose.viewModel()

    val isTopLevel = currentDestination?.route in screens.map { it.route }
    val title = when {
        isTopLevel -> currentScreen.title
        currentDestination?.route?.startsWith("module/") == true -> {
            val key = navBackStackEntry?.arguments?.getString("key") ?: ""
            com.extensionbox.app.ui.ModuleRegistry.nameFor(key)
        }
        currentDestination?.route == "speedtest" -> "Speed Test"
        currentDestination?.route == "sensor_test" -> "Sensor Test"
        currentDestination?.route == "debloat" -> "Debloat Tools"
        currentDestination?.route == "installer" -> "APK Installer"
        currentDestination?.route == "privacy" -> "Privacy Dashboard"
        currentDestination?.route == Screen.About.route -> Screen.About.title
        else -> ""
    }

    AppScaffold(
        title = title,
        scrollBehavior = scrollBehavior,
        navigationIcon = {
            if (!isTopLevel) {
                IconButton(onClick = { navController.popBackStack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        },
        bottomBar = {
            if (isTopLevel) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.background,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets.navigationBars
                    ) {
                        screens.forEach { screen ->
                            val selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
                            NavigationBarItem(
                                icon = { 
                                    Icon(
                                        if (selected) screen.selectedIcon else screen.unselectedIcon,
                                        contentDescription = screen.title
                                    ) 
                                },
                                label = { Text(screen.title) },
                                selected = selected,
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                ),
                                onClick = {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Dashboard.route,
            modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
            enterTransition = { 
                fadeIn(animationSpec = tween(400)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(400))
            },
            exitTransition = { 
                fadeOut(animationSpec = tween(400)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(400))
            },
            popEnterTransition = { 
                fadeIn(animationSpec = tween(400)) + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(400))
            },
            popExitTransition = { 
                fadeOut(animationSpec = tween(400)) + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(400))
            }
        ) {
            composable(Screen.Dashboard.route) { DashboardScreen(viewModel = dashboardViewModel, onModuleClick = { key ->
                if (key == "privacy") navController.navigate("privacy")
                else navController.navigate("module/$key")
            }) }
            composable(Screen.Extensions.route) { ExtensionsScreen(onModuleClick = { key ->
                if (key == "privacy") navController.navigate("privacy")
                else navController.navigate("module/$key")
            }) }
            composable(Screen.Tools.route) { ToolsScreen(onToolClick = { key ->
                when (key) {
                    "debloat" -> navController.navigate("debloat")
                    "installer" -> navController.navigate("installer")
                    "privacy" -> navController.navigate("privacy")
                    "speedtest" -> navController.navigate("speedtest")
                    "sensor_test" -> navController.navigate("sensor_test")
                    "logcat" -> navController.navigate("logcat")
                    else -> navController.navigate("module/$key")
                }
            }) }
            composable(Screen.Settings.route) { SettingsScreen(onAboutClick = { navController.navigate(Screen.About.route) }) }
            composable(Screen.About.route) { AboutScreen() }
            composable("module/{key}") { backStackEntry ->
                val key = backStackEntry.arguments?.getString("key") ?: return@composable
                ModuleDetailScreen(moduleKey = key, viewModel = dashboardViewModel)
            }
            composable("debloat") { DebloatScreen() }
            composable("installer") { InstallerScreen() }
            composable("privacy") {
                val sys = dashboardViewModel.sysAccess.collectAsState().value
                if (sys != null) {
                    PrivacyScreen(sys = sys)
                }
            }
            composable("speedtest") {
                val sys = dashboardViewModel.sysAccess.collectAsState().value
                if (sys != null) {
                    SpeedTestScreen(sys = sys)
                }
            }
            composable("sensor_test") {
                SensorTestScreen()
            }
            composable("logcat") {
                LogcatScreen()
            }
        }
    }
}
