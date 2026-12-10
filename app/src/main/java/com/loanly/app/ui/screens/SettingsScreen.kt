@file:OptIn(ExperimentalMaterial3Api::class)

package com.loanly.app.ui.screens

import android.content.Intent
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.BuildConfig
import com.loanly.app.data.CsvExport
import com.loanly.app.data.Region
import com.loanly.app.data.ThemeMode
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.security.AppLock
import com.loanly.app.ui.AccountViewModel
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.LocalGlass
import com.loanly.app.ui.theme.Pastel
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
    onReplayTour: () -> Unit,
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
    val ai by vm.ai.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshAi() }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    var themeSheet by remember { mutableStateOf(false) }
    var regionSheet by remember { mutableStateOf(false) }
    val lockAvailable = remember { AppLock.isAvailable(context) }
    val isPro = pro.isPro || settings.isPro

    LoanlyScaffold(title = "Settings", onBack = onBack) { padding ->
        LazyColumn(contentPadding = listPadding(padding, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { ProfileHero(vm, summary, onSignIn, Modifier.popIn(0)) }
            item {
                Column(Modifier.popIn(1), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        QuickTile(
                            when (settings.themeMode) {
                                ThemeMode.SYSTEM -> Lucide.SunMoon
                                ThemeMode.LIGHT -> Lucide.Sun
                                ThemeMode.DARK -> Lucide.Moon
                            },
                            "Theme", settings.themeMode.label, Pastel.Lavender, Modifier.weight(1f),
                        ) { themeSheet = true }
                        QuickTile(null, "Region", settings.region.label, Pastel.Sky, Modifier.weight(1f), big = Fmt.symbol) { regionSheet = true }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val lockOn = settings.appLock && lockAvailable
                        QuickTile(
                            Lucide.Fingerprint, "App lock",
                            if (!lockAvailable) "Set a screen lock first" else if (lockOn) "On" else "Off",
                            if (lockOn) Bento.Lime else MaterialTheme.colorScheme.surfaceContainerLow,
                            Modifier.weight(1f),
                        ) { if (lockAvailable) vm.setAppLock(!lockOn) }
                        if (settings.region.smsTrackingSupported) {
                            QuickTile(Lucide.MessageSquareText, "Auto-track", "SMS & email", Pastel.Mint, Modifier.weight(1f), onClick = onOpenAutoTrack)
                        } else {
                            QuickTile(Lucide.Share, "Export", "CSV for Sheets", Pastel.Mint, Modifier.weight(1f)) { summary?.let { CsvExport.share(context, it) } }
                        }
                    }
                }
            }
            if (!isPro) item { ProTile(pro.price, pro.purchasing, { activity?.let(vm::buyPro) }, { vm.restorePro() }, Modifier.popIn(2)) }
            pro.message?.let { msg ->
                item {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 4.dp))
                    LaunchedEffect(msg) {
                        kotlinx.coroutines.delay(6_000)
                        vm.clearProMessage()
                    }
                }
            }
            item {
                Group("Notifications", Modifier.popIn(3)) {
                    val notifyOk = android.os.Build.VERSION.SDK_INT < 33 ||
                        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!notifyOk) {
                        LinkRow(Lucide.Bell, Pastel.Peach, "Notifications are off", "Turn them on in system settings") {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    }
                    if (com.loanly.app.BuildConfig.DEBUG) {
                        LinkRow(Lucide.Bell, Pastel.Lime, "Run the morning check now", "Debug build: sends today's reminders and recaps") {
                            com.loanly.app.reminders.Reminders.runNow(context)
                        }
                    }
                    com.loanly.app.domain.AlertType.entries.forEach { t ->
                        val (icon, tint) = alertLook(t)
                        ToggleRow(icon, tint, t.label, t.blurb, t.name !in settings.mutedAlerts) { vm.setAlertOn(t, it) }
                    }
                }
            }
            item {
                Group("Privacy", Modifier.popIn(3)) {
                    val learnedCount = settings.learnedGroups.count { it.value != "OTHER" }
                    ToggleRow(
                        Lucide.Sparkles, Pastel.Mint, "Smart categories",
                        when {
                            !settings.smartCategories -> "Off. Only the built-in rules sort your spending"
                            ai.downloading -> "Downloading Gemini Nano to this phone…"
                            ai.engine == com.loanly.app.ai.AiEngine.NONE -> "Learns shops with AI. ${ai.engine.label}"
                            else -> "${ai.engine.label}" + if (learnedCount > 0) " · $learnedCount shops learned" else ""
                        },
                        settings.smartCategories,
                        vm::setSmartCategories,
                    )
                    if (com.loanly.app.metrics.Metrics.available) {
                        ToggleRow(
                            Lucide.ChartColumn, Pastel.Butter, "Usage & crash reports",
                            "Anonymous. Never amounts, lenders or messages",
                            settings.analyticsConsent ?: !settings.region.analyticsNeedsOptIn,
                            vm::setAnalyticsConsent,
                        )
                    }
                    if (vm.privacyOptionsRequired) {
                        LinkRow(Lucide.ShieldCheck, Pastel.Sky, "Ad privacy choices", null) { activity?.let(vm::showPrivacyOptions) }
                    }
                    if (settings.region.smsTrackingSupported) {
                        LinkRow(Lucide.MessageSquareText, Pastel.Mint, "What the app reads", "SMS and email access", onClick = onOpenAutoTrack)
                    }
                    LinkRow(Lucide.Sparkles, Pastel.Butter, "Replay app tour", "A quick look at what's where", onClick = onReplayTour)
                    LinkRow(Lucide.Info, Pastel.Lavender, "Privacy policy", null) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, PRIVACY_POLICY_URL.toUri()))
                    }
                }
            }
            item {
                Group("Your data", Modifier.popIn(4)) {
                    LinkRow(Lucide.Share, Pastel.Mint, "Export to CSV", "Loans, EMIs, expenses and income") { summary?.let { CsvExport.share(context, it) } }
                    if (summary?.isEmpty != false) {
                        LinkRow(Lucide.Rocket, Pastel.Butter, "Try with sample data", "A made-up household to explore", onClick = onLoadSample)
                    }
                    LinkRow(Lucide.Trash, Pastel.Peach, "Clear data on this phone", null, danger = true) { confirmClear = true }
                    if (user != null) LinkRow(Lucide.LogOut, Pastel.Peach, "Delete account", "Removes your cloud backup", danger = true) { confirmDelete = true }
                }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    BrandMark(Modifier.size(44.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("Budgee ${BuildConfig.VERSION_NAME}" + if (isPro) " · Pro" else "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (themeSheet) {
        ModalBottomSheet(onDismissRequest = { themeSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Theme", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                LiquidSegmented(
                    ThemeMode.entries.map { it.label },
                    ThemeMode.entries.indexOf(settings.themeMode),
                    { vm.setThemeMode(ThemeMode.entries[it]) },
                    icons = listOf(Lucide.SunMoon, Lucide.Sun, Lucide.Moon),
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    ToggleRow(Lucide.Palette, Pastel.Rose, "Wallpaper colours", "Use Material You instead of the Budgee palette", settings.dynamicColor, vm::setDynamicColor)
                }
            }
        }
    }
    if (regionSheet) {
        ModalBottomSheet(onDismissRequest = { regionSheet = false }) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Region & currency", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text("Amounts, short forms and dates follow it.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Region.entries.forEach { r ->
                    RegionRow(r, r == settings.region) {
                        vm.setRegion(r)
                        regionSheet = false
                    }
                }
                if (!settings.region.smsTrackingSupported) {
                    Text(
                        "SMS auto-tracking reads Indian bank messages only. Elsewhere, tick EMIs and bills from Home.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

/** Who you are and whether your data is safe: sign-in, sync state and the next step. */
@Composable
private fun ProfileHero(vm: AccountViewModel, summary: FinanceSummary?, onSignIn: () -> Unit, modifier: Modifier) {
    val glass = LocalGlass.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val sync by vm.sync.collectAsStateWithLifecycle()
    val u = user
    BentoTile(modifier.fillMaxWidth(), color = glass.heroColor, contentColor = Bento.Bone, padding = 20.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.matchParentSize().clip(androidx.compose.foundation.shape.CircleShape).background(Bento.Lime))
                if (u != null) {
                    Text(u.label.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black, color = Bento.Ink)
                } else {
                    Icon(Lucide.CircleUser, contentDescription = null, tint = Bento.Ink, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    u?.label ?: "Not signed in",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        u != null -> listOfNotNull(u.email, u.phone).distinct().joinToString(" · ").ifBlank { "Signed in" }
                        !vm.accountsAvailable -> "Backups arrive with accounts in a later build"
                        else -> "Your data lives only on this phone"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.heroMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        when {
            u != null -> {
                val (icon, text) = when {
                    sync.syncing -> Lucide.RefreshCw to "Syncing…"
                    sync.error != null -> Lucide.CloudOff to "Sync failed: ${sync.error}"
                    settings.lastSyncAt == 0L -> Lucide.Cloud to "Not backed up yet"
                    else -> Lucide.Cloud to "Backed up ${Fmt.dateTime(settings.lastSyncAt)}"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = if (sync.error != null) Bento.Coral else Bento.Lime, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    HeroPill("Sync now", Lucide.CloudUpload, Bento.Lime, Bento.Ink, enabled = !sync.syncing, onClick = vm::syncNow)
                    HeroPill(if (settings.autoSync) "Auto-sync on" else "Auto-sync off", Lucide.Repeat, Color.White.copy(alpha = 0.1f), Bento.Bone) { vm.setAutoSync(!settings.autoSync) }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Sign out",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = glass.heroMuted,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = vm::signOut).padding(8.dp),
                    )
                }
            }
            vm.accountsAvailable -> {
                val count = summary?.let { it.loans.size + it.expenses.size + it.incomes.size } ?: 0
                Text(
                    if (count > 0) "Back up your ${Fmt.plural(count, "item")} and restore them on any phone. SMS and emails never leave this one."
                    else "Sign in to back up and use Budgee on any phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.heroMuted,
                )
                Spacer(Modifier.height(12.dp))
                HeroPill("Sign in with Google", Lucide.CircleUser, Bento.Lime, Bento.Ink, onClick = onSignIn)
            }
        }
    }
}

@Composable
private fun HeroPill(text: String, icon: ImageVector, bg: Color, fg: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg.copy(alpha = if (enabled) bg.alpha else bg.alpha * 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** A square bento tile: big icon or symbol, a name and its current value. */
@Composable
private fun QuickTile(
    icon: ImageVector?,
    title: String,
    value: String,
    color: Color,
    modifier: Modifier,
    big: String? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(color, label = "bg")
    val pastel = color != MaterialTheme.colorScheme.surfaceContainerLow
    BentoTile(modifier.height(132.dp), color = bg, contentColor = if (pastel) Bento.Ink else MaterialTheme.colorScheme.onSurface, onClick = onClick, padding = 16.dp) {
        AnimatedContent(
            icon to big,
            transitionSpec = { (scaleIn(spring(dampingRatio = 0.5f)) + fadeIn()) togetherWith (scaleOut() + fadeOut()) },
            label = "icon",
        ) { (i, b) ->
            when {
                b != null -> Text(b, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                i != null -> BlobIcon(i, if (pastel) Color.White.copy(alpha = 0.55f) else Bento.Lime, size = 40.dp)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = LocalContentColor.current.copy(alpha = 0.7f))
    }
}

@Composable
private fun ProTile(price: String?, purchasing: Boolean, onBuy: () -> Unit, onRestore: () -> Unit, modifier: Modifier) {
    BentoTile(modifier.fillMaxWidth(), color = Pastel.Butter, contentColor = Bento.Ink, padding = 0.dp) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BlobIcon(Lucide.Crown, Color.White.copy(alpha = 0.6f), size = 40.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Go ad-free", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        Text("One payment. Everything else stays free.", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HeroPill(price?.let { "Remove ads · $it" } ?: "Remove ads", Lucide.Sparkles, Bento.Ink, Bento.Lime, enabled = !purchasing, onClick = onBuy)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Restore",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onRestore).padding(8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp, top = 6.dp),
        )
        BentoTile(Modifier.fillMaxWidth(), padding = 6.dp, content = content)
    }
}

@Composable
private fun LinkRow(icon: ImageVector, tint: Color, title: String, subtitle: String?, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlobIcon(icon, tint, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = if (danger) Bento.CoralDeep else Color.Unspecified)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Lucide.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun alertLook(t: com.loanly.app.domain.AlertType): Pair<ImageVector, Color> = when (t) {
    com.loanly.app.domain.AlertType.DUES -> Lucide.CalendarClock to Pastel.Sky
    com.loanly.app.domain.AlertType.BOUNCE -> Lucide.TriangleAlert to Pastel.Peach
    com.loanly.app.domain.AlertType.LOAN_EVENTS -> Lucide.Landmark to Pastel.Lavender
    com.loanly.app.domain.AlertType.BUDGETS -> Lucide.PiggyBank to Pastel.Butter
    com.loanly.app.domain.AlertType.SPENDING -> Lucide.Zap to Pastel.Rose
    com.loanly.app.domain.AlertType.INCOME -> Lucide.Wallet to Pastel.Mint
    com.loanly.app.domain.AlertType.DIGEST -> Lucide.Calendar to Pastel.Sand
}

@Composable
private fun ToggleRow(icon: ImageVector, tint: Color, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onChange(!checked) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BlobIcon(icon, tint, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Bento.Lime, checkedThumbColor = Bento.Ink, checkedBorderColor = Bento.Lime),
        )
    }
}

@Composable
private fun RegionRow(r: Region, selected: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Bento.Lime else MaterialTheme.colorScheme.surfaceContainerHigh, label = "bg")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(if (selected) Color.White.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            Text(r.currency.getSymbol(r.formatLocale()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = if (selected) Bento.Ink else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(r.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, color = if (selected) Bento.Ink else MaterialTheme.colorScheme.onSurface)
            Text(
                r.currency.currencyCode + if (r.smsTrackingSupported) " · SMS auto-tracking" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) Bento.Ink.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) Box(Modifier.size(28.dp).clip(CircleShape).background(Bento.Ink), contentAlignment = Alignment.Center) {
            Icon(Lucide.Check, contentDescription = "Selected", tint = Bento.Lime, modifier = Modifier.size(16.dp))
        }
    }
}
