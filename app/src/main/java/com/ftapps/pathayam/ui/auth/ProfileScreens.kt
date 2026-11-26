package com.ftapps.pathayam.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ftapps.pathayam.R
import com.ftapps.pathayam.data.auth.AuthState
import com.ftapps.pathayam.data.model.UserProfile
import com.ftapps.pathayam.ui.common.ConfirmDialog
import com.ftapps.pathayam.ui.common.ScreenScaffold
import com.ftapps.pathayam.ui.common.SectionTitle
import com.ftapps.pathayam.ui.common.ThumbImage
import com.ftapps.pathayam.ui.common.appViewModel
import com.ftapps.pathayam.ui.common.rememberPhotoPicker

@Composable
fun RegistrationScreen(signedIn: AuthState.SignedIn) {
    val vm = appViewModel(key = "register_${signedIn.uid}") { ProfileViewModel(it.auth, it.profiles, it.account, null) }
    val form by vm.form.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.register_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.register_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ProfileFields(form, vm)
        Button(onClick = { vm.save {} }, enabled = form.canSave, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (form.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.action_continue))
        }
        form.error?.let { ErrorCard(stringResource(it)) }
        TextButton(onClick = vm::signOut, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(stringResource(R.string.profile_sign_out))
        }
    }
}

@Composable
private fun ProfileFields(form: ProfileForm, vm: ProfileViewModel) {
    var menu by remember { mutableStateOf(false) }
    val picker = rememberPhotoPicker { bytes -> if (bytes != null) vm.setPhoto(bytes) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box {
            ThumbImage(
                bytes = form.photo,
                size = 88.dp,
                modifier = Modifier.clip(CircleShape).clickable { menu = true },
            ) {
                Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_gallery)) }, onClick = { menu = false; picker.pickFromGallery() })
                DropdownMenuItem(text = { Text(stringResource(R.string.photo_camera)) }, onClick = { menu = false; picker.takePhoto() })
                if (form.photo != null) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.profile_photo_remove)) }, onClick = { menu = false; vm.setPhoto(null) })
                }
            }
        }
        TextButton(onClick = { menu = true }) {
            Text(stringResource(if (form.photo == null) R.string.profile_photo_add else R.string.profile_photo_change))
        }
    }
    OutlinedTextField(
        value = form.name,
        onValueChange = vm::setName,
        label = { Text(stringResource(R.string.profile_name)) },
        singleLine = true,
        isError = form.name.isBlank(),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = form.countryCode,
            onValueChange = vm::setCountryCode,
            label = { Text(stringResource(R.string.profile_country_code)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.width(96.dp),
        )
        OutlinedTextField(
            value = form.mobile,
            onValueChange = vm::setMobile,
            label = { Text(stringResource(R.string.profile_mobile)) },
            placeholder = { Text(stringResource(R.string.profile_mobile_hint)) },
            singleLine = true,
            isError = form.mobile.isNotEmpty() && !form.mobileValid,
            supportingText = if (form.mobile.isNotEmpty() && !form.mobileValid) {
                { Text(stringResource(R.string.profile_mobile_invalid)) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    OutlinedTextField(
        value = form.email,
        onValueChange = {},
        readOnly = true,
        enabled = false,
        label = { Text(stringResource(R.string.profile_email_readonly)) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun ProfileScreen(profile: UserProfile, onBack: () -> Unit) {
    val vm = appViewModel(key = "profile_${profile.uid}") { ProfileViewModel(it.auth, it.profiles, it.account, profile) }
    val form by vm.form.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var addPassword by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var reauth by rememberSaveable { mutableStateOf(false) }
    ScreenScaffold(title = stringResource(R.string.profile_title), onBack = onBack) { padding ->
        Column(
            modifier = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ProfileFields(form, vm)
            Button(onClick = { vm.save {} }, enabled = form.canSave, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.action_save))
            }
            form.info?.let { InfoCard(stringResource(it)) }
            form.error?.let { ErrorCard(stringResource(it)) }
            HorizontalDivider()
            SectionTitle(stringResource(R.string.profile_sign_in_methods), Modifier.padding(0.dp))
            MethodRow(stringResource(R.string.profile_method_google), form.hasGoogle) {
                OutlinedButton(onClick = { vm.linkGoogle(context) }, enabled = !form.busy) { Text(stringResource(R.string.profile_link_google)) }
            }
            MethodRow(stringResource(R.string.profile_method_password), form.hasPassword) {
                OutlinedButton(onClick = { addPassword = true }, enabled = !form.busy) { Text(stringResource(R.string.profile_add_password)) }
            }
            HorizontalDivider()
            OutlinedButton(onClick = vm::signOut, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.profile_sign_out)) }
            TextButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.profile_delete_account), color = MaterialTheme.colorScheme.error)
            }
            if (form.busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        }
    }
    if (addPassword) {
        PasswordDialog(
            title = stringResource(R.string.profile_add_password),
            onConfirm = { addPassword = false; vm.addPassword(it) },
            onDismiss = { addPassword = false },
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.profile_delete_title),
            message = stringResource(R.string.profile_delete_body),
            confirmLabel = stringResource(R.string.profile_delete_confirm),
            destructive = true,
            onConfirm = {
                confirmDelete = false
                if (form.hasPassword) reauth = true else vm.deleteAccount(context, null)
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (reauth) {
        PasswordDialog(
            title = stringResource(R.string.profile_reauth_title),
            body = stringResource(R.string.profile_reauth_body),
            onConfirm = { reauth = false; vm.deleteAccount(context, it) },
            onDismiss = { reauth = false },
        )
    }
}

@Composable
private fun MethodRow(label: String, linked: Boolean, action: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (linked) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.profile_linked), color = MaterialTheme.colorScheme.primary)
            }
        } else {
            action()
        }
    }
}

@Composable
private fun PasswordDialog(title: String, body: String? = null, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var password by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (body != null) Text(body)
                PasswordField(password, { password = it }, stringResource(R.string.auth_password), supporting = stringResource(R.string.auth_password_hint))
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.length >= AuthValidation.MIN_PASSWORD) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
