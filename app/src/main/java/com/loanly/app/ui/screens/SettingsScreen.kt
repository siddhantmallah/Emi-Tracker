@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.BuildConfig
import com.loanly.app.data.CsvExport
import com.loanly.app.data.ThemeMode
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.security.AppLock
import com.loanly.app.ui.AccountViewModel
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Semantic
import com.loanly.app.util.Fmt

/** Where the privacy policy is hosted; Play requires a public link. */
const val PRIVACY_POLICY_URL = "https://siddhantmallah.github.io/Emi-Tracker/"

@Composable
fun SettingsScreen(
    vm: AccountViewModel,
    summary: FinanceSummary?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onOpenAutoTrack: () -> Unit,
    onLoadSample: () -> Unit,
    onClearAll: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val pro by vm.pro.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }

    LoanlyScaffold(title = "Settings", onBack = onBack) { padding ->
        LazyColumn(contentPadding = listPadding(padding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                AppCard {
                    CardTitle("Account & backup", "Keep your loans safe and use them on any phone")
                    val u = user
                    when {
                        !vm.accountsAvailable -> Text(
                            "Accounts aren't set up in this build yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        u == null -> {
                            Text(
                                "Sign in to back up your loans, EMI ticks, expenses and income, and restore them on a new phone. " +
                                    "Your SMS and emails are never uploaded.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Button(onClick = onSignIn) {
                                Icon(Lucide.CircleUser, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Sign in or create account")
                            }
                        }
                        else -> {
                            SettingRow(Lucide.CircleUser, u.label, listOfNotNull(u.email, u.phone).distinct().joinToString(" · ").ifBlank { null })
                            SettingRow(
                                if (sync.error != null) Lucide.CloudOff else Lucide.Cloud,
                                when {
                                    sync.syncing -> "Syncing…"
                                    sync.error != null -> "Sync failed"
                                    settings.lastSyncAt == 0L -> "Not synced yet"
                                    else -> "Synced ${Fmt.dateTime(settings.lastSyncAt)}"
                                },
                                sync.error,
                            )
                            SwitchRow("Sync automatically", "Uploads a few seconds after each change", settings.autoSync, vm::setAutoSync)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = vm::syncNow, enabled = !sync.syncing) {
                                    Icon(Lucide.CloudUpload, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Sync now")
                                }
                                TextButton(onClick = vm::signOut) { Text("Sign out") }
                            }
                            TextButton(onClick = { confirmDelete = true }) { Text("Delete account", color = Semantic.Bad) }
                        }
                    }
                }
            }
            item {
                AppCard {
                    CardTitle("EMI Track Pro", if (pro.isPro || settings.isPro) "Thank you for supporting the app" else "One-time purchase")
                    if (pro.isPro || settings.isPro) {
                        SettingRow(Lucide.Crown, "Pro is active", "No ads, on every phone signed in to your Google Play account")
                    } else {
                        Text("Remove all ads for good with a single purchase. Everything else stays free.", style = MaterialTheme.typography.bodyMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { activity?.let(vm::buyPro) }, enabled = !pro.purchasing) {
                                Icon(Lucide.Crown, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(pro.price?.let { "Remove ads · $it" } ?: "Remove ads")
                            }
                            TextButton(onClick = { vm.restorePro() }) { Text("Restore") }
                        }
                    }
                    pro.message?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        LaunchedEffect(it) {
                            kotlinx.coroutines.delay(6_000)
                            vm.clearProMessage()
                        }
                    }
                }
            }
            item {
                AppCard {
                    CardTitle("Appearance")
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ThemeMode.entries.forEachIndexed { i, mode ->
                            SegmentedButton(
                                selected = settings.themeMode == mode,
                                onClick = { vm.setThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(i, ThemeMode.entries.size),
                                icon = {
                                    Icon(
                                        when (mode) {
                                            ThemeMode.SYSTEM -> Lucide.SunMoon
                                            ThemeMode.LIGHT -> Lucide.Sun
                                            ThemeMode.DARK -> Lucide.Moon
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            ) { Text(mode.label) }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        SwitchRow("Material You colours", "Match the colours of your wallpaper", settings.dynamicColor, vm::setDynamicColor)
                    }
                }
            }
            item {
                AppCard {
                    CardTitle("Privacy & security")
                    val lockAvailable = remember { AppLock.isAvailable(context) }
                    SwitchRow(
                        "App lock",
                        if (lockAvailable) "Ask for fingerprint, face or screen lock when opening the app" else "Set a screen lock on your phone first",
                        settings.appLock && lockAvailable,
                    ) { on -> if (lockAvailable) vm.setAppLock(on) }
                    SettingRow(Lucide.MessageSquareText, "SMS & email tracking", "Choose what the app reads", onClick = onOpenAutoTrack)
                    if (vm.privacyOptionsRequired) {
                        SettingRow(Lucide.ShieldCheck, "Ad privacy choices", "Change your consent for personalised ads", onClick = {
                            activity?.let(vm::showPrivacyOptions)
                        })
                    }
                    SettingRow(Lucide.Info, "Privacy policy", null, onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_POLICY_URL.toUri()))
                    })
                }
            }
            item {
                AppCard {
                    CardTitle("Your data")
                    SettingRow(Lucide.Share, "Export to CSV", "Loans, EMI payments, expenses and income, for Excel or Sheets", onClick = {
                        summary?.let { CsvExport.share(context, it) }
                    })
                    SettingRow(Lucide.Rocket, "Add sample data", "Explore the app with a made-up household", onClick = onLoadSample)
                    SettingRow(Lucide.Trash, "Clear all data on this phone", null, onClick = { confirmClear = true })
                }
            }
            item {
                Text(
                    "EMI Track ${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }

    if (sync.conflict) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Which data should we keep?") },
            text = { Text("Your account already has data from another phone, and this phone has its own. Pick one; the other is replaced.") },
            confirmButton = { TextButton(onClick = { vm.resolveConflict(keepCloud = true) }) { Text("Use account data") } },
            dismissButton = { TextButton(onClick = { vm.resolveConflict(keepCloud = false) }) { Text("Use this phone's") } },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all data?") },
            text = {
                Text(
                    "This removes every loan, expense, income and detected message on this phone. " +
                        if (user != null && settings.autoSync) "Your account's backup is cleared too when it syncs." else "It can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearAll()
                }) { Text("Clear", color = Semantic.Bad) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete your account?") },
            text = { Text("Your account and its cloud backup are deleted for good. The data on this phone stays until you clear it.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteAccount { deleteError = it }
                }) { Text("Delete", color = Semantic.Bad) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    deleteError?.let { msg ->
        AlertDialog(
            onDismissRequest = { deleteError = null },
            title = { Text("Couldn't delete the account") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { deleteError = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String?, onClick: (() -> Unit)? = null) {
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (onClick != null) Icon(Lucide.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
    if (onClick != null) Surface(onClick = onClick, color = androidx.compose.ui.graphics.Color.Transparent) { content() } else content()
}
