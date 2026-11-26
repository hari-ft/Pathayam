package com.ftapps.pathayam.ui.gate

import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ftapps.pathayam.BuildInfo
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.Fs
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.model.AppVersionConfig
import com.ftapps.pathayam.log.AppLog
import com.ftapps.pathayam.ui.common.appContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun AppGates(signedIn: Boolean, content: @Composable () -> Unit) {
    val container = appContainer()
    val context = LocalContext.current
    val biometric by container.prefs.biometricEnabled.collectAsStateWithLifecycle(initialValue = false)
    val tourSeen by container.prefs.tourSeen.collectAsStateWithLifecycle(initialValue = true)
    val session by container.session.state.collectAsStateWithLifecycle()
    var config by remember { mutableStateOf<AppVersionConfig?>(null) }
    var updateDismissed by rememberSaveable { mutableStateOf(false) }
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var backgroundAt by remember { mutableLongStateOf(0L) }
    var stoppedForExternalActivity by remember { mutableStateOf(false) }
    var foregroundCount by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(signedIn, foregroundCount) {
        var attempt = 0
        while (signedIn && config == null && attempt < VERSION_CHECK_ATTEMPTS) {
            config = runCatching { AppVersionConfig.from(Fs.appVersion().get().await()) }
                .onFailure { AppLog.w("Update", "Version check failed", it) }
                .getOrNull()
            attempt++
            if (config == null && attempt < VERSION_CHECK_ATTEMPTS) delay(VERSION_RETRY_BASE_MS * attempt)
        }
    }

    DisposableEffect(Unit) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    backgroundAt = System.currentTimeMillis()
                    stoppedForExternalActivity = ExternalActivityGuard.launchedRecently(backgroundAt)
                }
                Lifecycle.Event.ON_START -> {
                    val away = System.currentTimeMillis() - backgroundAt
                    val allowed = if (stoppedForExternalActivity) EXTERNAL_RELOCK_AFTER_MS else RELOCK_AFTER_MS
                    if (backgroundAt > 0 && away > allowed) unlocked = false
                    stoppedForExternalActivity = false
                    if (config == null) foregroundCount++
                }
                else -> Unit
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(observer)
        onDispose { ProcessLifecycleOwner.get().lifecycle.removeObserver(observer) }
    }

    val versionCode = remember { BuildInfo.versionCode(context) }
    val current = config
    when {
        current != null && current.minVersion > 0 && versionCode < current.minVersion -> BlockedScreen(current.note)
        session is SessionState.Ready && !tourSeen && !(signedIn && biometric && !unlocked) -> TourScreen(onDone = { scope.launch { container.prefs.setTourSeen() } })
        else -> Box(Modifier.fillMaxSize()) {
            content()
            if (signedIn && biometric && !unlocked) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    BackHandler {}
                    LockScreen(onUnlocked = { unlocked = true })
                }
            }
            if (current != null && !updateDismissed && current.latestVersion > versionCode) {
                AlertDialog(
                    onDismissRequest = { updateDismissed = true },
                    title = { Text(stringResource(R.string.update_available_title)) },
                    text = { Text(current.note?.takeIf { it.isNotBlank() } ?: stringResource(R.string.update_available_body)) },
                    confirmButton = { TextButton(onClick = { updateDismissed = true }) { Text(stringResource(R.string.action_ok)) } },
                )
            }
        }
    }
}

private const val RELOCK_AFTER_MS = 60_000L
private const val EXTERNAL_RELOCK_AFTER_MS = 10 * 60_000L
private const val VERSION_CHECK_ATTEMPTS = 4
private const val VERSION_RETRY_BASE_MS = 5_000L

object ExternalActivityGuard {
    private const val LAUNCH_WINDOW_MS = 15_000L

    @Volatile
    private var launchedAt = 0L

    fun markLaunching() {
        launchedAt = System.currentTimeMillis()
    }

    fun launchedRecently(now: Long): Boolean {
        val recent = launchedAt > 0 && now - launchedAt in 0..LAUNCH_WINDOW_MS
        if (recent) launchedAt = 0L
        return recent
    }
}

@Composable
private fun BlockedScreen(note: String?) {
    CenteredMessage(
        icon = Icons.Default.Warning,
        title = stringResource(R.string.update_required_title),
        body = note?.takeIf { it.isNotBlank() } ?: stringResource(R.string.update_required_body),
    )
}

@Composable
private fun CenteredMessage(icon: ImageVector, title: String, body: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(body, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

@Composable
private fun LockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val title = stringResource(R.string.lock_prompt_title)
    val subtitle = stringResource(R.string.lock_prompt_subtitle)
    val prompt = remember(activity) {
        activity?.let {
            BiometricPrompt(it, ContextCompat.getMainExecutor(it), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onUnlocked()
            })
        }
    }
    val info = remember {
        BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()
    }
    val available = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    LaunchedEffect(Unit) {
        if (!available) onUnlocked() else prompt?.authenticate(info)
    }
    CenteredMessage(icon = Icons.Default.Lock, title = stringResource(R.string.lock_title), body = stringResource(R.string.lock_body)) {
        Button(onClick = { prompt?.authenticate(info) }) { Text(stringResource(R.string.lock_unlock)) }
    }
}

private val TOUR_IMAGE_MAX = 220.dp

private data class TourPage(val image: Int, val title: Int, val body: Int)

@Composable
private fun TourScreen(onDone: () -> Unit) {
    val pages = listOf(
        TourPage(R.drawable.tour_stock, R.string.tour_1_title, R.string.tour_1_body),
        TourPage(R.drawable.tour_list, R.string.tour_2_title, R.string.tour_2_body),
        TourPage(R.drawable.tour_bill, R.string.tour_3_title, R.string.tour_3_body),
        TourPage(R.drawable.tour_money, R.string.tour_4_title, R.string.tour_4_body),
    )
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp)) {
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
            val page = pages[index]
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val viewportHeight = maxHeight
                val imageSize = minOf(TOUR_IMAGE_MAX, maxHeight * 0.45f, maxWidth)
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = viewportHeight),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                    ) {
                        Image(painterResource(page.image), contentDescription = null, modifier = Modifier.size(imageSize))
                        Text(stringResource(page.title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Text(stringResource(page.body), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            pages.indices.forEach { index ->
                Box(
                    Modifier.padding(4.dp).size(if (index == pager.currentPage) 12.dp else 8.dp).clip(CircleShape)
                        .then(Modifier),
                ) {
                    Surface(
                        color = if (index == pager.currentPage) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.fillMaxSize(),
                    ) {}
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.action_skip)) }
            Button(
                onClick = {
                    if (pager.currentPage == pages.lastIndex) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                },
                modifier = Modifier.height(48.dp),
            ) {
                Text(stringResource(if (pager.currentPage == pages.lastIndex) R.string.tour_start else R.string.action_next))
            }
        }
    }
}
