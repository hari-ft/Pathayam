package com.ftapps.pathayam.ui.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ftapps.pathayam.R
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.appViewModel

@Composable
fun AuthFlow() {
    val nav = rememberNavController()
    val vm = appViewModel { AuthViewModel(it.auth) }
    NavHost(navController = nav, startDestination = "welcome") {
        composable("welcome") {
            WelcomeScreen(
                vm = vm,
                onSignUp = { vm.clearMessages(); nav.navigate("signup") },
                onSignIn = { vm.clearMessages(); nav.navigate("signin") },
            )
        }
        composable("signin") {
            SignInScreen(vm = vm, onBack = { nav.popBackStack() }, onForgot = { vm.clearMessages(); nav.navigate("reset") })
        }
        composable("signup") { SignUpScreen(vm = vm, onBack = { nav.popBackStack() }) }
        composable("reset") { ResetScreen(vm = vm, onBack = { nav.popBackStack() }) }
    }
}

@Composable
private fun WelcomeScreen(vm: AuthViewModel, onSignUp: () -> Unit, onSignIn: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    CenteredScrollColumn {
        Image(painterResource(R.drawable.brand_mark), contentDescription = null, modifier = Modifier.size(120.dp))
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Box(Modifier.height(12.dp))
        Button(
            onClick = { vm.google(context, onNeedsPassword = onSignIn) },
            enabled = !ui.busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (ui.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.auth_continue_google))
        }
        OutlinedButton(onClick = onSignUp, enabled = !ui.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.auth_sign_up_email))
        }
        TextButton(onClick = onSignIn, enabled = !ui.busy) { Text(stringResource(R.string.auth_have_account)) }
        ui.error?.let { ErrorCard(stringResource(it)) }
    }
}

@Composable
private fun CenteredScrollColumn(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
        val viewportHeight = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(min = viewportHeight).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                content = content,
            )
        }
    }
}

@Composable
fun ErrorCard(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun InfoCard(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(16.dp))
    }
}

@Composable
fun EmailField(value: String, onChange: (String) -> Unit, error: String? = null, enabled: Boolean = true) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.auth_email)) },
        leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, error: String? = null, supporting: String? = null) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                    contentDescription = stringResource(if (visible) R.string.auth_hide_password else R.string.auth_show_password),
                )
            }
        },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun AuthForm(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    ScreenScaffold(title = title, onBack = onBack) { padding ->
        Column(
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { content() }
    }
}

@Composable
private fun SignInScreen(vm: AuthViewModel, onBack: () -> Unit, onForgot: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val pending by vm.pendingLink.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf(pending?.email.orEmpty()) }
    var password by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(pending) { pending?.email?.let { if (email.isBlank()) email = it } }
    AuthForm(stringResource(R.string.auth_sign_in_title), onBack) {
        if (pending != null) InfoCard(stringResource(R.string.auth_link_pending))
        EmailField(email, { email = it })
        PasswordField(password, { password = it }, stringResource(R.string.auth_password))
        Button(
            onClick = { vm.signIn(email, password) },
            enabled = !ui.busy && AuthValidation.isEmail(email) && password.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (ui.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.auth_sign_in))
        }
        TextButton(onClick = onForgot) { Text(stringResource(R.string.auth_forgot)) }
        ui.error?.let { if (it != R.string.auth_link_pending) ErrorCard(stringResource(it)) }
    }
}

@Composable
private fun SignUpScreen(vm: AuthViewModel, onBack: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    val emailError = if (email.isNotBlank() && !AuthValidation.isEmail(email)) stringResource(R.string.auth_email_invalid) else null
    val passwordError = if (password.isNotEmpty() && password.length < AuthValidation.MIN_PASSWORD) stringResource(R.string.auth_password_short) else null
    val confirmError = if (confirm.isNotEmpty() && confirm != password) stringResource(R.string.auth_passwords_differ) else null
    AuthForm(stringResource(R.string.auth_sign_up_title), onBack) {
        EmailField(email, { email = it }, emailError)
        PasswordField(password, { password = it }, stringResource(R.string.auth_password), passwordError, stringResource(R.string.auth_password_hint))
        PasswordField(confirm, { confirm = it }, stringResource(R.string.auth_confirm_password), confirmError)
        Button(
            onClick = { vm.signUp(email, password) },
            enabled = !ui.busy && AuthValidation.isEmail(email) && password.length >= AuthValidation.MIN_PASSWORD && confirm == password,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            if (ui.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.auth_create))
        }
        ui.error?.let { ErrorCard(stringResource(it)) }
    }
}

@Composable
private fun ResetScreen(vm: AuthViewModel, onBack: () -> Unit) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var email by rememberSaveable { mutableStateOf("") }
    AuthForm(stringResource(R.string.auth_reset_title), onBack) {
        Text(stringResource(R.string.auth_reset_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
        EmailField(email, { email = it })
        Button(
            onClick = { vm.reset(email) },
            enabled = !ui.busy && AuthValidation.isEmail(email),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text(stringResource(R.string.auth_reset_send)) }
        ui.info?.let { InfoCard(stringResource(it)) }
        ui.error?.let { ErrorCard(stringResource(it)) }
    }
}

@Composable
fun VerifyEmailScreen(email: String) {
    val vm = appViewModel { AuthViewModel(it.auth) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(email) { vm.startInitialCooldown(email) }
    CenteredScrollColumn {
        Icon(Icons.Default.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
        Text(stringResource(R.string.verify_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.verify_body, email), textAlign = TextAlign.Center)
        Text(stringResource(R.string.verify_spam), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Button(onClick = vm::checkVerified, enabled = !ui.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (ui.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.verify_done))
        }
        OutlinedButton(onClick = vm::resend, enabled = !ui.busy && ui.resendWait == 0, modifier = Modifier.fillMaxWidth()) {
            Text(if (ui.resendWait > 0) stringResource(R.string.verify_resend_wait, ui.resendWait) else stringResource(R.string.verify_resend))
        }
        TextButton(onClick = vm::signOut) { Text(stringResource(R.string.verify_wrong)) }
        ui.info?.let { InfoCard(stringResource(it)) }
        ui.error?.let { ErrorCard(stringResource(it)) }
    }
}
