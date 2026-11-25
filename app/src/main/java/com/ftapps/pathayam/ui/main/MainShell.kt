package com.ftapps.pathayam.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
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
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

object Tabs {
    data class Tab(val route: String, val label: Int, val icon: Int)

    val all = listOf(
        Tab(Routes.HOME, R.string.tab_home, R.drawable.ic_tab_home),
        Tab(Routes.ITEMS, R.string.tab_items, R.drawable.ic_tab_items),
        Tab(Routes.BUY, R.string.tab_buy, R.drawable.ic_tab_buy),
        Tab(Routes.BILLS, R.string.tab_bills, R.drawable.ic_tab_bills),
        Tab(Routes.MORE, R.string.tab_more, R.drawable.ic_tab_more),
    )
    val routes = all.map { it.route }.toSet()
}

@Composable
fun MainShell(session: SessionState.Ready) {
    val nav = rememberNavController()
    val container = appContainer()
    val shared by container.pendingShareText.collectAsStateWithLifecycle()
    val pendingRoute by container.pendingRoute.collectAsStateWithLifecycle()
    LaunchedEffect(shared) {
        if (shared != null) nav.navigate(Routes.BULK) { launchSingleTop = true }
    }
    LaunchedEffect(pendingRoute) {
        pendingRoute?.let { route ->
            container.pendingRoute.value = null
            nav.navigateTab(route)
        }
    }
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(session.hid) {
        CleanupService.runIfDue(context.applicationContext, session.hid, session.household.recycleBinDays)
    }
    val items by container.store.items.collectAsStateWithLifecycle()
    val buySignature = remember(items) {
        items.filter { it.onBuyList && !it.archived }.joinToString { "${it.id}:${it.neededQuantity}:${it.urgent}" }.hashCode()
    }
    LaunchedEffect(buySignature, session.hid) {
        delay(1_500)
        BuyListWidget.refreshAll(context.applicationContext)
    }
    MainNavGraph(nav = nav, session = session)
}

fun NavHostController.navigateTab(route: String) {
    if (route in Tabs.routes) {
        navigate(route) {
            popUpTo(graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    } else {
        navigate(route) { launchSingleTop = true }
    }
}

@Composable
fun BottomTabs(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Tabs.all.forEach { tab ->
            NavigationBarItem(
                selected = current == tab.route,
                onClick = {
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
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
    actions: @Composable RowScope.() -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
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
