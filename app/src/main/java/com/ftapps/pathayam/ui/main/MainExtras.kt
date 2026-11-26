package com.ftapps.pathayam.ui.main

import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.data.Fs
import androidx.compose.runtime.produceState
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.tasks.await
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.AggregateField
import android.content.Context
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.BuildInfo
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.items.clickableNav

@Composable
fun SyncBanner() {
    val pending by appContainer().store.hasPendingWrites.collectAsStateWithLifecycle()
    AnimatedVisibility(visible = pending) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(painterResource(R.drawable.ic_cloud_off), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.not_synced_banner), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

object StorageEstimate {
    const val DOC_BYTES = 1_200L

    fun bytes(itemCount: Int, thumbBytes: Long, otherDocs: Int): Long = thumbBytes + (itemCount + otherDocs) * DOC_BYTES

    suspend fun billBytes(hid: String): Long? = try {
        withTimeoutOrNull(BILL_SUM_TIMEOUT_MS) {
            Fs.purchases(hid).aggregate(AggregateField.sum("billBytes")).get(AggregateSource.SERVER).await().getLong(AggregateField.sum("billBytes"))
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        AppLog.w("StorageEstimate", "Bill photo size could not be read", error)
        null
    }

    fun label(context: Context, bytes: Long): String = Formatter.formatShortFileSize(context, bytes.coerceAtLeast(MIN_LABEL_BYTES))

    private const val MIN_LABEL_BYTES = 1_024L
    private const val BILL_SUM_TIMEOUT_MS = 15_000L
}

private data class MoreEntry(val label: Int, val route: String, val icon: @Composable () -> Painter, val ownerOnly: Boolean = false)

@Composable
fun MoreScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val items by container.store.allItems.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val templates by container.store.templates.collectAsStateWithLifecycle()
    val refills by container.store.refills.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val billBytes by produceState<Long?>(null, session.hid) {
        value = StorageEstimate.billBytes(session.hid)
    }
    val storage = remember(items, shops, templates, refills, billBytes) {
        StorageEstimate.bytes(items.size, items.sumOf { it.thumbBytes }, shops.size + templates.size + refills.size) + (billBytes ?: 0L)
    }
    val vector: (androidx.compose.ui.graphics.vector.ImageVector) -> @Composable () -> Painter = { image -> { rememberVectorPainter(image) } }
    val drawable: (Int) -> @Composable () -> Painter = { id -> { painterResource(id) } }
    val groups = listOf(
        R.string.tab_more to listOf(
            MoreEntry(R.string.more_money, Routes.MONEY, drawable(R.drawable.ic_chart)),
            MoreEntry(R.string.more_trackers, Routes.TRACKERS, vector(Icons.Default.Build)),
            MoreEntry(R.string.more_templates, Routes.TEMPLATES, vector(Icons.Default.List)),
            MoreEntry(R.string.more_dishes, Routes.DISHES, vector(Icons.Default.DateRange)),
            MoreEntry(R.string.more_shops, Routes.SHOPS, vector(Icons.Default.ShoppingCart)),
            MoreEntry(R.string.more_categories, Routes.CATEGORIES, vector(Icons.Default.List)),
            MoreEntry(R.string.more_pack, Routes.PACK, drawable(R.drawable.ic_wallet)),
            MoreEntry(R.string.more_csv, Routes.CSV, drawable(R.drawable.ic_upload)),
            MoreEntry(R.string.more_bin, Routes.BIN, vector(Icons.Default.Delete)),
        ),
        R.string.household_title to listOf(
            MoreEntry(R.string.more_household, Routes.HOUSEHOLD, vector(Icons.Default.Home)),
            MoreEntry(R.string.more_activity, Routes.ACTIVITY, drawable(R.drawable.ic_history)),
            MoreEntry(R.string.more_backup, Routes.BACKUP, drawable(R.drawable.ic_download), ownerOnly = true),
        ),
        R.string.more_settings to listOf(
            MoreEntry(R.string.more_profile, Routes.PROFILE, vector(Icons.Default.AccountCircle)),
            MoreEntry(R.string.more_settings, Routes.SETTINGS, vector(Icons.Default.Settings)),
            MoreEntry(R.string.more_app_log, Routes.APP_LOG, vector(Icons.Default.Info)),
        ),
    )
    Scaffold(
        topBar = { HouseholdTopBar(session, stringResource(R.string.more_title), onAddHousehold = { nav.navigateTab(Routes.HOUSEHOLD_ADD) }) },
        bottomBar = { BottomTabs(nav) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            groups.forEach { (title, entries) ->
                item { SectionTitle(stringResource(title)) }
                items(entries.filter { !it.ownerOnly || session.isOwner }, key = { it.route + it.label }) { entry ->
                    ListItem(
                        leadingContent = { Icon(entry.icon(), contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(stringResource(entry.label)) },
                        modifier = Modifier.clickableNav { nav.navigateTab(entry.route) },
                    )
                }
            }
            item {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.more_storage, StorageEstimate.label(context, storage)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    billBytes?.takeIf { it > 0 }?.let { bytes ->
                        Text(stringResource(R.string.more_storage_bills, StorageEstimate.label(context, bytes)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(stringResource(R.string.more_version, BuildInfo.versionName(context)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
