package com.ftapps.pathayam.ui.main

import com.ftapps.pathayam.ui.settings.PermissionsScreen
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.ui.auth.ProfileScreen
import com.ftapps.pathayam.ui.bills.BillsTabScreen
import com.ftapps.pathayam.ui.buy.BuyListScreen
import com.ftapps.pathayam.ui.buy.ListEditScreen
import com.ftapps.pathayam.ui.buy.ShopsScreen
import com.ftapps.pathayam.ui.buy.ShoppingModeScreen
import com.ftapps.pathayam.ui.buy.TemplatesScreen
import com.ftapps.pathayam.ui.home.HomeScreen
import com.ftapps.pathayam.ui.household.HouseholdScreen
import com.ftapps.pathayam.ui.household.HouseholdSetupScreen
import com.ftapps.pathayam.ui.items.ActivityScreen
import com.ftapps.pathayam.ui.items.BinScreen
import com.ftapps.pathayam.ui.items.CategoriesScreen
import com.ftapps.pathayam.ui.items.ItemDetailScreen
import com.ftapps.pathayam.ui.items.ItemEditScreen
import com.ftapps.pathayam.ui.items.ItemsScreen
import com.ftapps.pathayam.ui.items.MergeScreen
import com.ftapps.pathayam.ui.items.SearchScreen
import com.ftapps.pathayam.ui.settings.SettingsScreen

@Composable
fun MainNavGraph(nav: NavHostController, session: SessionState.Ready) {
    val back: () -> Unit = { nav.popBackSafely() }
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) { HomeScreen(nav, session) }
        composable(Routes.ITEMS) { ItemsScreen(nav, session) }
        composable(Routes.BUY) { BuyListScreen(nav, session) }
        composable(Routes.BILLS) { BillsTabScreen(nav, session) }
        composable(Routes.MORE) { MoreScreen(nav, session) }
        composable(Routes.ITEM, listOf(navArgument("id") { type = NavType.StringType })) {
            ItemDetailScreen(nav, session, it.arguments?.getString("id").orEmpty())
        }
        composable(
            Routes.ITEM_NEW,
            listOf(
                navArgument("name") { type = NavType.StringType; defaultValue = "" },
                navArgument("buy") { type = NavType.BoolType; defaultValue = false },
            ),
        ) {
            ItemEditScreen(nav, session, null, it.arguments?.getString("name")?.ifBlank { null }, it.arguments?.getBoolean("buy") ?: false)
        }
        composable(Routes.ITEM_EDIT, listOf(navArgument("id") { type = NavType.StringType })) {
            ItemEditScreen(nav, session, it.arguments?.getString("id"), null, false)
        }
        composable(Routes.MERGE, listOf(navArgument("id") { type = NavType.StringType })) {
            MergeScreen(nav, session, it.arguments?.getString("id").orEmpty())
        }
        composable(Routes.BIN) { BinScreen(nav, session) }
        composable(Routes.CATEGORIES) { CategoriesScreen(nav, session) }
        composable(Routes.SEARCH) { SearchScreen(nav, session) }
        composable(Routes.ACTIVITY) { ActivityScreen(nav, session) }
        composable(Routes.SHOPS) { ShopsScreen(nav, session) }
        composable(Routes.SHOPPING) { ShoppingModeScreen(nav, session) }
        composable(Routes.TEMPLATES) { TemplatesScreen(nav, session, dishes = false) }
        composable(Routes.DISHES) { TemplatesScreen(nav, session, dishes = true) }
        composable(Routes.TEMPLATE, listOf(navArgument("id") { type = NavType.StringType })) {
            ListEditScreen(nav, session, it.arguments?.getString("id").orEmpty(), dish = false)
        }
        composable(Routes.DISH, listOf(navArgument("id") { type = NavType.StringType })) {
            ListEditScreen(nav, session, it.arguments?.getString("id").orEmpty(), dish = true)
        }
        composable(Routes.HOUSEHOLD) { HouseholdScreen(onBack = back, onOpenBackup = { nav.navigateSingle(Routes.BACKUP) }) }
        composable(Routes.HOUSEHOLD_ADD) { HouseholdSetupScreen(onBack = back, onDone = back) }
        composable(Routes.PROFILE) { ProfileScreen(session.profile, onBack = back) }
        composable(Routes.SETTINGS) { SettingsScreen(nav, session) }
        composable(Routes.PERMISSIONS) { PermissionsScreen(nav) }
        featureRoutes(nav, session)
    }
}
