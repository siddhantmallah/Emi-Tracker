@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.ui.AccountViewModel
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic

private enum class Method(val label: String) { GOOGLE("Google"), EMAIL("Email"), PHONE("Phone") }

@Composable
fun SignInScreen(vm: AccountViewModel, onBack: () -> Unit, onSignedIn: () -> Unit) {
    val activity = LocalActivity.current
    val state by vm.signIn.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    var method by rememberSaveable { mutableStateOf(Method.GOOGLE) }

    LaunchedEffect(user) { if (user != null) onSignedIn() }
    DisposableEffect(Unit) { onDispose { vm.resetSignIn() } }

    LoanlyScaffold(title = "Sign in", onBack = onBack) { padding ->
        FormColumn(padding) {
            Text(
                "Back up your loans and EMI ticks to your account and restore them on any phone. " +
                    "SMS and email text stay on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!vm.accountsAvailable) {
                AppCard {
                    Text("Accounts aren't set up in this build yet.", style = MaterialTheme.typography.bodyMedium)
                }
                return@FormColumn
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Method.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = method == m,
                        onClick = {
                            method = m
                            vm.resetSignIn()
                        },
                        shape = SegmentedButtonDefaults.itemShape(i, Method.entries.size),
                    ) { Text(m.label) }
                }
            }
            when (method) {
                Method.GOOGLE -> Button(
                    onClick = { activity?.let(vm::signInWithGoogle) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text("G", fontWeight = FontWeight.Black)
                    Spacer(Modifier.width(10.dp))
                    Text("Continue with Google")
                }
                Method.EMAIL -> EmailForm(vm, state.busy)
                Method.PHONE -> PhoneForm(vm, state.busy, codeSent = state.verificationId != null)
            }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = Semantic.Bad, style = MaterialTheme.typography.bodyMedium) }
            state.info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun EmailForm(vm: AccountViewModel, busy: Boolean) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val valid = email.contains('@') && password.length >= 6

    TextInput(email, { email = it.trim() }, "Email", keyboardType = KeyboardType.Email)
    OutlinedTextField(
        value = password,
        onValueChange = { password = it },
        label = { Text("Password") },
        singleLine = true,
        supportingText = if (creating) { { Text("At least 6 characters") } } else null,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { showPassword = !showPassword }) {
                Icon(if (showPassword) Lucide.EyeOff else Lucide.Eye, contentDescription = if (showPassword) "Hide password" else "Show password")
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        onClick = { if (creating) vm.createEmailAccount(email, password) else vm.signInWithEmail(email, password) },
        enabled = valid && !busy,
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text(if (creating) "Create account" else "Sign in") }
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { creating = !creating }) { Text(if (creating) "I have an account" else "Create an account") }
        if (!creating) {
            TextButton(onClick = { vm.sendPasswordReset(email) }, enabled = email.contains('@') && !busy) { Text("Forgot password?") }
        }
    }
}

@Composable
private fun PhoneForm(vm: AccountViewModel, busy: Boolean, codeSent: Boolean) {
    val activity = LocalActivity.current
    var phone by rememberSaveable { mutableStateOf("+91") }
    var code by rememberSaveable { mutableStateOf("") }
    val e164 = "+" + phone.filter { it.isDigit() }

    TextInput(phone, { phone = it }, "Mobile number", keyboardType = KeyboardType.Phone, supporting = "With country code, e.g. +91 98765 43210")
    if (!codeSent) {
        Button(
            onClick = { activity?.let { vm.sendPhoneCode(it, e164) } },
            enabled = e164.length >= 11 && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Send code") }
    } else {
        NumberInput(code, { code = it.take(6) }, "6-digit code", decimal = false)
        Button(
            onClick = { vm.verifyPhoneCode(code) },
            enabled = code.length == 6 && !busy,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Verify and sign in") }
        TextButton(onClick = { activity?.let { vm.sendPhoneCode(it, e164) } }, enabled = !busy) { Text("Send a new code") }
    }
}
