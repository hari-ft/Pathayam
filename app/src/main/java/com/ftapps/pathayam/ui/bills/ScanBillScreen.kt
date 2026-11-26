package com.ftapps.pathayam.ui.bills

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.DraftBuilder
import com.ftapps.pathayam.data.PurchaseService
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.domain.bill.BillParser
import com.ftapps.pathayam.domain.bill.BillRows
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.auth.ErrorCard
import com.ftapps.pathayam.ui.common.Captures
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.main.Routes
import com.ftapps.pathayam.util.BillImages
import com.ftapps.pathayam.util.Ocr
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Page(val uri: Uri, val file: File?) {
    fun encode(): String = uri.toString() + SEPARATOR + file?.absolutePath.orEmpty()

    companion object {
        private const val SEPARATOR = "\u0001"

        fun decode(value: String): Page {
            val uri = value.substringBefore(SEPARATOR)
            val path = value.substringAfter(SEPARATOR, "")
            return Page(Uri.parse(uri), path.takeIf { it.isNotEmpty() }?.let(::File))
        }
    }
}

@Composable
fun ScanBillScreen(nav: NavHostController, session: SessionState.Ready) {
    val container = appContainer()
    val context = LocalContext.current
    val items by container.store.items.collectAsStateWithLifecycle()
    val shops by container.store.shops.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable { mutableStateOf(listOf<String>()) }
    val pages = saved.map(Page::decode)
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var unreadable by remember { mutableStateOf(listOf<Int>()) }

    fun discard() {
        pages.mapNotNull { it.file }.forEach { it.delete() }
        saved = emptyList()
        unreadable = emptyList()
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pending?.let(::File)
        pending = null
        if (file != null) {
            if (ok) saved = saved + Page(Captures.uriFor(context, file), file).encode() else file.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris ->
        saved = saved + uris.map { Page(it, null).encode() }
    }

    suspend fun keepImages(uris: List<Uri>): List<String> = withContext(Dispatchers.IO) {
        uris.take(PurchaseService.MAX_BILL_PAGES).mapNotNull { uri ->
            val bytes = BillImages.compress(context, uri) ?: return@mapNotNull null
            runCatching {
                val file = container.billDraft.newImageFile()
                file.writeBytes(bytes)
                file.absolutePath
            }.onFailure { AppLog.w("Scan", "Bill image could not be kept", it) }.getOrNull()
        }.also { kept -> if (kept.size < uris.size) AppLog.w("Scan", "Kept ${kept.size} of ${uris.size} bill images") }
    }

    fun read() {
        busy = true
        failed = false
        unreadable = emptyList()
        scope.launch {
            try {
                val current = pages
                val results = current.mapIndexed { index, page ->
                    val missing = withContext(Dispatchers.IO) { page.file?.exists() == false }
                    if (missing) null else Ocr.lines(context, page.uri, index)
                }
                val unreadPages = results.indices.filter { results[it] == null }
                if (unreadPages.isNotEmpty()) {
                    val keep = current.filterIndexed { index, _ -> index !in unreadPages }
                    withContext(Dispatchers.IO) { current.filterIndexed { index, _ -> index in unreadPages }.mapNotNull { it.file }.forEach { it.delete() } }
                    saved = keep.map(Page::encode)
                    unreadable = unreadPages.map { it + 1 }
                    return@launch
                }
                val rows = BillRows.build(results.filterNotNull().flatten())
                val parsed = withContext(Dispatchers.Default) { BillParser.parse(rows, DraftBuilder.knownShopNames(shops)) }
                if (parsed.lines.isEmpty()) {
                    failed = true
                } else {
                    val shop = DraftBuilder.matchShop(parsed.shopName, shops)
                    val learned = PurchaseService(session.hid, session.actor).learnedMatches(shop?.id)
                    val imagePaths = keepImages(current.map { it.uri })
                    container.billDraft.set(DraftBuilder.fromParsed(session.hid, parsed, shop, learned, items).copy(imagePaths = imagePaths))
                    AppLog.i("Scan", "Bill read: ${parsed.lines.size} lines")
                    nav.navigate(Routes.REVIEW) {
                        popUpTo(Routes.SCAN) { inclusive = true }
                        launchSingleTop = true
                    }
                    val files = current.mapNotNull { it.file }
                    saved = emptyList()
                    container.app.appScope.launch(Dispatchers.IO) { files.forEach { it.delete() } }
                }
            } catch (error: Exception) {
                AppLog.e("Scan", "Bill reading failed", error)
                failed = true
            } finally {
                busy = false
            }
        }
    }

    BackHandler { discard(); nav.popBackStack() }
    ScreenScaffold(title = stringResource(R.string.scan_title), onBack = { discard(); nav.popBackStack() }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Icon(painterResource(R.drawable.tour_bill), contentDescription = null, modifier = Modifier.size(180.dp), tint = androidx.compose.ui.graphics.Color.Unspecified)
            Text(stringResource(R.string.scan_body), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = {
                    val file = Captures.newFile(context)
                    pending = file.absolutePath
                    camera.launch(Captures.uriFor(context, file))
                }, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_camera), contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.scan_add_photo))
                }
                FilledTonalButton(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy) {
                    Text(stringResource(R.string.scan_add_gallery))
                }
            }
            if (pages.isNotEmpty()) {
                Text(stringResource(R.string.scan_pages, pages.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = ::read, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.scan_read)) }
                TextButton(onClick = ::discard, enabled = !busy) { Text(stringResource(R.string.scan_clear)) }
            }
            if (busy) {
                CircularProgressIndicator()
                Text(stringResource(R.string.scan_reading))
            }
            if (failed) ErrorCard(stringResource(R.string.scan_nothing))
            if (unreadable.isNotEmpty()) ErrorCard(pluralStringResource(R.plurals.scan_unreadable, unreadable.size, unreadable.size))
        }
    }
}
