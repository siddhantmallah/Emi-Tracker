@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.ui.AccountViewModel
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Semantic

private enum class Method(val label: String) { EMAIL("Email"), PHONE("Phone") }

@Composable
fun SignInScreen(vm: AccountViewModel, onBack: () -> Unit, onSignedIn: () -> Unit) {
    val activity = LocalActivity.current
    val state by vm.signIn.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    var method by rememberSaveable { mutableStateOf(Method.EMAIL) }
    var otherWays by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(user) { if (user != null) onSignedIn() }
    DisposableEffect(Unit) { onDispose { vm.resetSignIn() } }

    LoanlyScaffold(title = "", onBack = onBack) { padding ->
        FormColumn(padding) {
            val g = LocalGlass.current
            BentoTile(Modifier.fillMaxWidth().popIn(0), color = g.heroColor, contentColor = g.onHero, padding = 22.dp) {
                Box(Modifier.fillMaxWidth()) {
                    SpinningCookie(Bento.Lime, Modifier.size(96.dp).align(Alignment.TopEnd).offset(x = 34.dp, y = (-44).dp))
                    Column {
                        Text("Your money,", style = MaterialTheme.typography.displaySmall)
                        Text("synced.", style = MaterialTheme.typography.displaySmall, color = Bento.Lime)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Back up loans, EMI ticks, expenses and income, and restore them on any phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = g.heroMuted,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().popIn(1), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Perk(Lucide.CloudUpload, "Auto backup", Bento.Lime, Modifier.weight(1f))
                Perk(Lucide.Smartphone, "Any phone", Bento.Lavender, Modifier.weight(1f))
                Perk(Lucide.ShieldCheck, "SMS stays here", Color(0xFFFFD9CC), Modifier.weight(1f))
            }
            if (!vm.accountsAvailable) {
                AppCard { Text("Accounts aren't set up in this build yet.", style = MaterialTheme.typography.bodyMedium) }
                return@FormColumn
            }
            GoogleButton(enabled = !state.busy, modifier = Modifier.popIn(2)) { activity?.let(vm::signInWithGoogle) }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it, color = Semantic.Bad, style = MaterialTheme.typography.bodyMedium) }
            state.info?.let { Text(it, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium) }
            TextButton(onClick = { otherWays = !otherWays }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(if (otherWays) "Hide other ways" else "Use email or phone instead")
            }
            AnimatedVisibility(otherWays, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        Method.EMAIL -> EmailForm(vm, state.busy)
                        Method.PHONE -> PhoneForm(vm, state.busy, codeSent = state.verificationId != null)
                    }
                }
            }
            Text(
                "SMS and email text never leave this phone. You can delete your account and its backup any time in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Perk(icon: ImageVector, label: String, color: Color, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(color).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = Bento.Ink, maxLines = 2)
    }
}

/** The main call to action: a tall ink pill that springs when pressed. */
@Composable
private fun GoogleButton(enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .height(60.dp)
            .springPress(interaction, 0.96f)
            .clip(RoundedCornerShape(30.dp))
            .background(if (enabled) Bento.Ink else Bento.Ink.copy(alpha = 0.5f))
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
            Text("G", fontWeight = FontWeight.Black, color = Color(0xFF4285F4), style = MaterialTheme.typography.titleLarge)
        }
        Text(
            "Continue with Google",
            style = MaterialTheme.typography.titleMedium,
            color = Bento.Lime,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(40.dp))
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
    var phone by rememberSaveable { mutableStateOf(com.loanly.app.util.Fmt.region.dialCode) }
    var code by rememberSaveable { mutableStateOf("") }
    val e164 = "+" + phone.filter { it.isDigit() }

    TextInput(phone, { phone = it }, "Mobile number", keyboardType = KeyboardType.Phone, supporting = "Start with your country code (${com.loanly.app.util.Fmt.region.dialCode})")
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
