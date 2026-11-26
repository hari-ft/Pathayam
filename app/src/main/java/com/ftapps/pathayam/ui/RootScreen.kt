package com.ftapps.pathayam.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.SessionState
import com.ftapps.pathayam.data.WriteErrors
import com.ftapps.pathayam.ui.auth.AuthFlow
import com.ftapps.pathayam.ui.auth.RegistrationScreen
import com.ftapps.pathayam.ui.auth.VerifyEmailScreen
import com.ftapps.pathayam.ui.common.appContainer
import com.ftapps.pathayam.ui.gate.AppGates
import com.ftapps.pathayam.ui.household.HouseholdSetupScreen
import com.ftapps.pathayam.ui.main.MainShell
import kotlinx.coroutines.flow.collectLatest

@Composable
fun RootScreen() {
    val container = appContainer()
    val context = LocalContext.current
    val raw by container.session.state.collectAsStateWithLifecycle()
    var lastReady by remember { mutableStateOf<SessionState.Ready?>(null) }
    val writeErrorSnackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        WriteErrors.errors.collectLatest {
            writeErrorSnackbar.showSnackbar(context.getString(R.string.error_write_failed), duration = SnackbarDuration.Long)
        }
    }
    val state = when (val current = raw) {
        is SessionState.Ready -> current.also { lastReady = it }
        SessionState.Loading -> lastReady ?: current
        else -> current.also { lastReady = null }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            AppGates(signedIn = state !is SessionState.SignedOut && state !is SessionState.Loading) {
                when (val s = state) {
                    SessionState.Loading -> Splash()
                    SessionState.SignedOut -> AuthFlow()
                    is SessionState.NeedsVerification -> VerifyEmailScreen(s.email)
                    is SessionState.NeedsProfile -> RegistrationScreen(s.auth)
                    is SessionState.NoHousehold -> HouseholdSetupScreen()
                    is SessionState.Ready -> MainShell(s)
                }
            }
            SnackbarHost(
                hostState = writeErrorSnackbar,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp),
            )
        }
    }
}

@Composable
fun Splash() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.brand_mark), contentDescription = null, modifier = Modifier.size(96.dp))
    }
}
