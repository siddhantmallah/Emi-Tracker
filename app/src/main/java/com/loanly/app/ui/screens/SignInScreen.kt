package com.loanly.app.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loanly.app.BuildConfig
import com.loanly.app.ui.AccountViewModel
import com.loanly.app.ui.components.*
import com.loanly.app.ui.theme.Bento
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Grotesk
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The way into the app: a short opening animation on every cold start, then for anyone not
 * signed in a three-page welcome and a Google sign-in. These screens are always ink, whatever
 * the app's theme, so the system splash hands over to them without a flash.
 */

private val Ink = Bento.Ink
private val Bone = Bento.Bone
private val Muted = Color(0xFF9FA097)

/** The logo draws itself, the name rises under it, then everything lifts away. */
@Composable
fun OpeningAnimation(onDone: () -> Unit) {
    val word = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(650)
        word.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
        delay(380)
        exit.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().background(Ink).alpha(1f - exit.value),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                val s = 1f + 0.08f * exit.value
                scaleX = s
                scaleY = s
            },
        ) {
            BrandMark(Modifier.size(120.dp))
            Spacer(Modifier.height(18.dp))
            Text(
                "EMI Track",
                fontFamily = Grotesk,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
                letterSpacing = (-1).sp,
                color = Bone,
                modifier = Modifier.alpha(word.value).graphicsLayer { translationY = (1f - word.value) * 24.dp.toPx() },
            )
            Text(
                "Every EMI, under control",
                style = MaterialTheme.typography.bodyMedium,
                color = Muted,
                modifier = Modifier.alpha(word.value * 0.9f),
            )
        }
    }
}

private class WelcomePage(val title: String, val accent: String, val body: String, val art: @Composable () -> Unit)

/** Three pages on what the app does, ending in "Get started". */
@Composable
fun WelcomeScreen(onGetStarted: () -> Unit) {
    val pages = remember {
        listOf(
            WelcomePage("Every EMI,", "under control.", "All your loans in one place: what's due, what's left and when you'll be debt-free.") { LoansArt() },
            WelcomePage("Your bank SMS,", "read for you.", "EMIs and spending are picked up from bank messages automatically. The text never leaves your phone.") { SmsArt() },
            WelcomePage("See where", "every rupee goes.", "Income, EMIs, needs and wants in one picture, with a plan to clear your loans sooner.") { MoneyArt() },
        )
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(
        Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandMark(Modifier.size(32.dp), animate = false)
            Spacer(Modifier.width(10.dp))
            Text("EMI Track", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Bone)
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(!last, enter = fadeIn(), exit = fadeOut()) {
                TextButton(onClick = onGetStarted) { Text("Skip", color = Muted) }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
            val p = pages[i]
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { p.art() }
                Text(p.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 40.sp, letterSpacing = (-1.5).sp, color = Bone)
                Text(p.accent, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 38.sp, lineHeight = 42.sp, letterSpacing = (-1.5).sp, color = Bento.Lime)
                Spacer(Modifier.height(12.dp))
                Text(p.body, style = MaterialTheme.typography.bodyLarge, color = Muted)
                Spacer(Modifier.height(24.dp))
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pages.indices.forEach { i ->
                    val on = i == pager.currentPage
                    Box(Modifier.height(8.dp).width(if (on) 26.dp else 8.dp).clip(CircleShape).background(if (on) Bento.Lime else Color.White.copy(alpha = 0.2f)))
                }
            }
            Spacer(Modifier.weight(1f))
            PillButton(if (last) "Get started" else "Next", Bento.Lime, Ink) {
                if (last) onGetStarted() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Google is the only way in. [onBack] is null when this is the gate in front of the app.
 * [onSkip] appears only in debug builds without Firebase, so the app can still be tried.
 */
@Composable
fun SignInScreen(vm: AccountViewModel, onBack: (() -> Unit)?, onSignedIn: () -> Unit, onSkip: (() -> Unit)? = null) {
    val activity = LocalActivity.current
    val state by vm.signIn.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    LaunchedEffect(user) { if (user != null) onSignedIn() }
    DisposableEffect(Unit) { onDispose { vm.resetSignIn() } }

    Column(
        Modifier.fillMaxSize().background(Ink).systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Box(Modifier.height(48.dp)) {
            if (onBack != null) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = Bone, modifier = Modifier.size(20.dp)) }
            }
        }
        Spacer(Modifier.weight(0.6f))
        BrandMark(Modifier.size(84.dp).popIn(0))
        Spacer(Modifier.height(28.dp))
        Text("Sign in to", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-1.5).sp, color = Bone, modifier = Modifier.popIn(1))
        Text("EMI Track", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.5).sp, color = Bento.Lime, modifier = Modifier.popIn(1))
        Spacer(Modifier.height(24.dp))
        Column(Modifier.popIn(2), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Perk(Lucide.CloudUpload, "Your loans and spending back up to your account")
            Perk(Lucide.Smartphone, "Switch phones and pick up where you left off")
            Perk(Lucide.ShieldCheck, "Bank SMS text is read on this phone and never uploaded")
        }
        Spacer(Modifier.weight(1f))
        when {
            vm.accountsAvailable -> GoogleButton(busy = state.busy, modifier = Modifier.popIn(3)) { activity?.let(vm::signInWithGoogle) }
            else -> Text(
                "Sign-in isn't set up in this build yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = Bento.Coral,
            )
        }
        state.error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = Bento.Coral)
        }
        if (onSkip != null && BuildConfig.DEBUG && !vm.accountsAvailable) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Continue without an account (debug build)", color = Muted)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "By continuing you agree to the privacy policy.",
            style = MaterialTheme.typography.bodySmall,
            color = Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Open privacy policy") { uri.openUri(PRIVACY_POLICY_URL) },
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Perk(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.07f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Bento.Lime, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Bone)
    }
}

@Composable
private fun PillButton(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .height(52.dp)
            .springPress(interaction, 0.94f)
            .clip(RoundedCornerShape(26.dp))
            .background(bg)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 26.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleMedium, color = fg) }
}

/** Google's standard light button: white pill, the four-colour G, "Continue with Google". */
@Composable
private fun GoogleButton(busy: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .springPress(interaction, 0.96f)
            .clip(RoundedCornerShape(28.dp))
            .background(Color.White)
            .clickable(interaction, indication = null, enabled = !busy, role = Role.Button, onClickLabel = "Continue with Google", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(22.dp), color = Color(0xFF1F1F1F), strokeWidth = 2.dp)
        } else {
            GoogleG(Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text("Continue with Google", style = MaterialTheme.typography.titleMedium, color = Color(0xFF1F1F1F))
        }
    }
}

private val gPaths = listOf(
    Color(0xFFEA4335) to "M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z",
    Color(0xFF4285F4) to "M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z",
    Color(0xFFFBBC05) to "M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z",
    Color(0xFF34A853) to "M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z",
)

@Composable
private fun GoogleG(modifier: Modifier) {
    val paths = remember { gPaths.map { (c, d) -> c to PathParser().parsePathString(d).toPath() } }
    Canvas(modifier) {
        val s = size.minDimension / 48f
        drawContext.transform.scale(s, s, androidx.compose.ui.geometry.Offset.Zero)
        paths.forEach { (c, p) -> drawPath(p, c) }
    }
}

/* ---- Welcome illustrations, built from the app's own charts ---- */

@Composable
private fun LoansArt() {
    Box(contentAlignment = Alignment.Center) {
        RingGauge(0.62f, Bento.Lime, Modifier.size(190.dp), stroke = 14.dp, track = Color.White.copy(alpha = 0.08f), tickColor = Color.White.copy(alpha = 0.18f)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("62%", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 36.sp, color = Bone)
                Text("repaid", style = MaterialTheme.typography.labelMedium, color = Muted)
            }
        }
        ArtChip("Car loan · due in 3 days", FlowColors.Emi, Modifier.align(Alignment.TopStart).offset((-70).dp, (-10).dp))
        ArtChip("Debt-free Mar 2029", Bento.Lime, Modifier.align(Alignment.BottomEnd).offset(60.dp, 6.dp))
    }
}

@Composable
private fun SmsArt() {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth(0.86f).clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(Color.White.copy(alpha = 0.07f)).padding(16.dp)) {
            Text(
                "Your a/c XX4821 is debited for Rs 11,370 towards loan EMI on 05-Jan. Avl bal Rs 42,310.",
                style = MaterialTheme.typography.bodyMedium,
                color = Bone.copy(alpha = 0.85f),
            )
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ArtChip("EMI paid", Bento.Lime)
            ArtChip("Car loan", FlowColors.Needs)
            ArtChip("−11,370", FlowColors.Emi)
        }
    }
}

@Composable
private fun MoneyArt() {
    Waterfall(
        listOf(
            WaterStep("Income", 100.0, Bento.Lime, total = true),
            WaterStep("EMIs", 35.0, FlowColors.Emi),
            WaterStep("Needs", 25.0, FlowColors.Needs),
            WaterStep("Wants", 20.0, FlowColors.Wants),
            WaterStep("Left", 20.0, Bento.Lime, total = true),
        ),
        height = 200.dp,
        showAmounts = false,
    )
}

@Composable
private fun ArtChip(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = Ink,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color).padding(horizontal = 12.dp, vertical = 7.dp),
    )
}
