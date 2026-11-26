package com.ftapps.pathayam.ui.main

import com.ftapps.pathayam.ui.bills.MonthPurchasesScreen
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.ui.backup.BackupScreen
import com.ftapps.pathayam.ui.bills.ManualPurchaseScreen
import com.ftapps.pathayam.ui.bills.PurchaseDetailScreen
import com.ftapps.pathayam.ui.bills.ReviewScreen
import com.ftapps.pathayam.ui.bills.ScanBillScreen
import com.ftapps.pathayam.ui.bills.TripSummaryScreen
import com.ftapps.pathayam.ui.input.BulkAddScreen
import com.ftapps.pathayam.ui.input.CsvScreen
import com.ftapps.pathayam.ui.money.MoneyScreen
import com.ftapps.pathayam.ui.money.PackCalculatorScreen
import com.ftapps.pathayam.ui.money.PricesScreen
import com.ftapps.pathayam.ui.bills.BillImageScreen
import com.ftapps.pathayam.ui.settings.AppLogScreen
import com.ftapps.pathayam.ui.trackers.TrackersScreen

fun NavGraphBuilder.featureRoutes(nav: NavHostController, session: SessionState.Ready) {
    val idArg = listOf(navArgument("id") { type = NavType.StringType })
    composable(Routes.BULK) { BulkAddScreen(nav, session) }
    composable(Routes.CSV) { CsvScreen(nav, session) }
    composable(Routes.SCAN) { ScanBillScreen(nav, session) }
    composable(Routes.REVIEW) { ReviewScreen(nav, session) }
    composable(Routes.MANUAL_PURCHASE) { ManualPurchaseScreen(nav, session) }
    composable(Routes.PURCHASE, idArg) { PurchaseDetailScreen(nav, session, it.arguments?.getString("id").orEmpty()) }
    composable(Routes.SUMMARY, idArg) { TripSummaryScreen(nav, session, it.arguments?.getString("id").orEmpty()) }
    composable(Routes.BILL_IMAGES, idArg) { BillImageScreen(nav, session, it.arguments?.getString("id").orEmpty()) }
    composable(Routes.MONTH_PURCHASES, listOf(navArgument("month") { type = NavType.StringType })) {
        MonthPurchasesScreen(nav, session, it.arguments?.getString("month").orEmpty())
    }
    composable(Routes.MONEY) { MoneyScreen(nav, session) }
    composable(Routes.PRICES, idArg) { PricesScreen(nav, session, it.arguments?.getString("id").orEmpty()) }
    composable(Routes.PACK) { PackCalculatorScreen(nav) }
    composable(Routes.APP_LOG) { AppLogScreen(nav) }
    composable(Routes.TRACKERS) { TrackersScreen(nav, session) }
    composable(Routes.BACKUP) { BackupScreen(nav, session) }
}
