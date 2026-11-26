package com.ftapps.pathayam.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.household.HouseholdSwitcherMenu
import com.ftapps.pathayam.widget.BuyListWidget
import com.ftapps.pathayam.work.CleanupService
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import com.ftapps.pathayam.work.ReminderWorker

object Tabs {
    data class Tab(val route: String, val label: Int, val icon: Int)

    val all = listOf(
        Tab(Routes.HOME, R.string.tab_home, R.drawable.ic_tab_home),
        Tab(Routes.BUY, R.string.tab_buy, R.drawable.ic_tab_buy),
        Tab(Routes.SHOPPING, R.string.tab_shopping, R.drawable.ic_cart),
        Tab(Routes.MORE, R.string.tab_more, R.drawable.ic_tab_more),
    )
    val routes = all.map { it.route }.toSet()
    val underMore = setOf(Routes.ITEMS, Routes.BILLS)
}

@Composable
fun MainShell(session: SessionState.Ready) {
    val nav = rememberNavController()
    val container = appContainer()
    val shared by container.pendingShareText.collectAsStateWithLifecycle()
    val pendingRoute by container.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        if (shared != null) nav.navigateSingle(Routes.BULK)
    }
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            container.pendingRoute.value = null
            nav.navigateTab(route)
        }
    }
    val context = LocalContext.current
    NotificationPermissionAsk()
    LaunchedEffect(session.hid) {
        CleanupService.runIfDue(context.applicationContext, session.hid, session.household.recycleBinDays, session.household.billImageMonths, session.isOwner)
    }
    val items by container.store.items.collectAsStateWithLifecycle()
    val buySignature = remember(items) {
        items.filter { it.onBuyList && !it.archived }.joinToString { "${it.id}:${it.neededQuantity}:${it.urgent}" }.hashCode()
    }
    LaunchedEffect(buySignature, session.hid) {
        delay(1_500)
        BuyListWidget.refreshAll(context.applicationContext)
    }
    AppDrawer(nav = nav, session = session) {
        MainNavGraph(nav = nav, session = session)
    }
}

private const val SHELL_PREFS = "shell_prefs"
private const val KEY_NOTIFICATION_ASKED = "notification_permission_asked"

@Composable
private fun NotificationPermissionAsk() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val shellPrefs = remember { context.applicationContext.getSharedPreferences(SHELL_PREFS, Context.MODE_PRIVATE) }
    var showExplanation by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) ReminderWorker.runNow(context.applicationContext)
    }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted && !shellPrefs.getBoolean(KEY_NOTIFICATION_ASKED, false)) {
            delay(800)
            showExplanation = true
        }
    }
    if (showExplanation) {
        val markAsked = {
            showExplanation = false
            shellPrefs.edit { putBoolean(KEY_NOTIFICATION_ASKED, true) }
        }
        AlertDialog(
            onDismissRequest = markAsked,
            title = { Text(stringResource(R.string.notification_ask_title)) },
            text = { Text(stringResource(R.string.notification_ask_body)) },
            confirmButton = {
                TextButton(onClick = {
                    markAsked()
                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }) { Text(stringResource(R.string.notification_ask_allow)) }
            },
            dismissButton = {
                TextButton(onClick = markAsked) { Text(stringResource(R.string.notification_ask_later)) }
            },
        )
    }
}

fun NavHostController.navigateTab(route: String) {
    if (route in Tabs.routes) {
        navigate(route) {
            popUpTo(graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    } else {
        navigateSingle(route)
    }
}

fun NavHostController.navigateTabRoot(route: String) {
    if (route !in Tabs.routes) {
        navigateSingle(route)
        return
    }
    clearBackStack(route)
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = false }
        launchSingleTop = true
        restoreState = false
    }
}

fun NavHostController.navigateSingle(route: String) {
    navigate(route) { launchSingleTop = true }
}

fun NavHostController.popBackSafely(): Boolean {
    val resumed = currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED
    return resumed && popBackStack()
}

@Composable
fun BottomTabs(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val current = if (route in Tabs.underMore) Routes.MORE else route
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tabs.all.forEach { tab ->
            NavigationBarItem(
                selected = current == tab.route,
                onClick = { nav.navigateTab(tab.route) },
                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                label = { Text(stringResource(tab.label)) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HouseholdTopBar(
    session: SessionState.Ready,
    subtitle: String,
    onAddHousehold: () -> Unit,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    val openDrawer = LocalOpenDrawer.current
    TopAppBar(
        navigationIcon = {
            when {
                onBack != null -> IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
                openDrawer != null -> IconButton(onClick = openDrawer) {
                    Icon(Icons.Default.Menu, contentDescription = stringResource(R.string.drawer_open))
                }
            }
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { menu = true }.padding(vertical = 4.dp),
            ) {
                androidx.compose.foundation.layout.Column {
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(
                        session.household.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.household_switch))
            }
            HouseholdSwitcherMenu(expanded = menu, onDismiss = { menu = false }, currentId = session.hid, onAddAnother = onAddHousehold)
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}
