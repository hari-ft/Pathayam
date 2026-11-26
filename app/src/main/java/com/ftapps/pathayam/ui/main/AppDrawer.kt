package com.ftapps.pathayam.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import kotlinx.coroutines.launch

val LocalOpenDrawer = staticCompositionLocalOf<(() -> Unit)?> { null }

private data class DrawerEntry(val label: Int, val route: String, val icon: @Composable () -> Painter, val ownerOnly: Boolean = false)

@Composable
fun AppDrawer(nav: NavHostController, session: SessionState.Ready, content: @Composable () -> Unit) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val entry by nav.currentBackStackEntryAsState()
    val onTabRoot = entry?.destination?.route in Tabs.routes
    val open: () -> Unit = remember(drawerState, scope) { { scope.launch { drawerState.open() } } }
    val groups = listOf(
        listOf(
            DrawerEntry(R.string.home_scan_bill, Routes.SCAN, { painterResource(R.drawable.ic_receipt) }),
            DrawerEntry(R.string.items_add, Routes.itemNew(), { rememberVectorPainter(Icons.Default.Add) }),
            DrawerEntry(R.string.more_pack, Routes.PACK, { painterResource(R.drawable.ic_wallet) }),
        ),
        listOf(
            DrawerEntry(R.string.more_bin, Routes.BIN, { rememberVectorPainter(Icons.Default.Delete) }),
            DrawerEntry(R.string.more_household, Routes.HOUSEHOLD, { rememberVectorPainter(Icons.Default.Home) }),
            DrawerEntry(R.string.more_activity, Routes.ACTIVITY, { painterResource(R.drawable.ic_history) }),
            DrawerEntry(R.string.more_backup, Routes.BACKUP, { painterResource(R.drawable.ic_download) }, ownerOnly = true),
        ),
        listOf(
            DrawerEntry(R.string.more_profile, Routes.PROFILE, { rememberVectorPainter(Icons.Default.AccountCircle) }),
            DrawerEntry(R.string.more_settings, Routes.SETTINGS, { rememberVectorPainter(Icons.Default.Settings) }),
            DrawerEntry(R.string.more_app_log, Routes.APP_LOG, { rememberVectorPainter(Icons.Default.Info) }),
        ),
    )
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = onTabRoot || drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    )
                    Text(
                        session.household.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
                    )
                    groups.forEachIndexed { index, group ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 28.dp, vertical = 8.dp))
                        group.filter { !it.ownerOnly || session.isOwner }.forEach { item ->
                            NavigationDrawerItem(
                                label = { Text(stringResource(item.label)) },
                                icon = { Icon(item.icon(), contentDescription = null) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    nav.navigateSingle(item.route)
                                },
                                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                            )
                        }
                    }
                }
            }
        },
    ) {
        CompositionLocalProvider(LocalOpenDrawer provides open) { content() }
    }
}
