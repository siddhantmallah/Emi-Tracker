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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.loanly.app.util.Fmt
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
                "Budgee",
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

private class WelcomePage(val title: String, val accent: String, val body: String, val art: @Composable (active: Boolean) -> Unit)

/** Four pages on what the app does over the same glow as sign-in, ending in "Get started". */
@Composable
fun WelcomeScreen(onGetStarted: () -> Unit) {
    val pages = remember {
        listOf(
            WelcomePage("Every EMI,", "under control.", "What's due, what's left and the day you'll be debt-free, for every loan you have.") { LoansArt(it) },
            WelcomePage("Bank SMS,", "read for you.", "Payments, bills and spends are picked up from bank messages as they arrive. The text never leaves your phone.") { SmsArt(it) },
            WelcomePage("Every card,", "every due date.", "Bills, minimum dues and limits for all your credit cards, so a late fee never catches you out.") { CardsArt(it) },
            WelcomePage("Know where", "every rupee goes.", "Income, EMIs, needs and wants in one picture, and a plan to clear your loans sooner.") { MoneyArt(it) },
        )
    }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Box(Modifier.fillMaxSize().background(Ink)) {
        SignInBackdrop(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandMark(Modifier.size(28.dp), animate = false)
                Spacer(Modifier.width(8.dp))
                Text("Budgee", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Bone)
                Spacer(Modifier.weight(1f))
                AnimatedVisibility(!last, enter = fadeIn(), exit = fadeOut()) {
                    TextButton(onClick = onGetStarted) { Text("Skip", color = Muted) }
                }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                val p = pages[i]
                val offset = (pager.currentPage - i) + pager.currentPageOffsetFraction
                Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                    // The art drifts slower than the page, so the pages feel layered.
                    Box(
                        Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                            translationX = offset * size.width * 0.45f
                            alpha = 1f - kotlin.math.abs(offset).coerceIn(0f, 1f) * 0.8f
                        },
                        contentAlignment = Alignment.Center,
                    ) { p.art(pager.currentPage == i) }
                    Text(p.title, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-1.6).sp, color = Bone)
                    Text(p.accent, fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.6).sp, color = Bento.Lime)
                    Spacer(Modifier.height(12.dp))
                    Text(p.body, style = MaterialTheme.typography.bodyLarge, color = Muted)
                    Spacer(Modifier.height(24.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    pages.indices.forEach { i ->
                        val on = i == pager.currentPage
                        val w by androidx.compose.animation.core.animateDpAsState(if (on) 26.dp else 8.dp, label = "dot")
                        Box(Modifier.height(8.dp).width(w).clip(CircleShape).background(if (on) Bento.Lime else Color.White.copy(alpha = 0.2f)))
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
}

/**
 * Google is the only way in. [onBack] is null when this is the gate in front of the app.
 * [onSkip] appears only in debug builds without Firebase, so the app can still be tried.
 *
 * A stack of floating, card-like tiles over a slow lime glow shows what Budgee keeps track of.
 */
@Composable
fun SignInScreen(vm: AccountViewModel, onBack: (() -> Unit)?, onSignedIn: () -> Unit, onSkip: (() -> Unit)? = null) {
    val activity = LocalActivity.current
    val state by vm.signIn.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    LaunchedEffect(user) { if (user != null) onSignedIn() }
    DisposableEffect(Unit) { onDispose { vm.resetSignIn() } }

    Box(Modifier.fillMaxSize().background(Ink)) {
        SignInBackdrop(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)).clickable(onClickLabel = "Back", role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Lucide.ArrowLeft, contentDescription = "Back", tint = Bone, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(12.dp))
                }
                BrandMark(Modifier.size(28.dp), animate = false)
                Spacer(Modifier.width(8.dp))
                Text("Budgee", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Bone)
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CardStack(maxWidth, maxHeight)
            }
            Text("Your loans,", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 42.sp, letterSpacing = (-1.6).sp, color = Bone, modifier = Modifier.popIn(3))
            Text("sorted.", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-1.6).sp, color = Bento.Lime, modifier = Modifier.popIn(3))
            Spacer(Modifier.height(10.dp))
            Text(
                "Sign in once. Your EMIs, spending and payoff plan follow you to any phone.",
                style = MaterialTheme.typography.bodyLarge,
                color = Muted,
                modifier = Modifier.popIn(4),
            )
            Spacer(Modifier.height(24.dp))
            when {
                vm.accountsAvailable -> GoogleButton(busy = state.busy, modifier = Modifier.popIn(5)) { activity?.let(vm::signInWithGoogle) }
                else -> ErrorCard("Sign-in isn't set up in this build yet.")
            }
            state.error?.let {
                Spacer(Modifier.height(12.dp))
                ErrorCard(it)
            }
            if (onSkip != null && BuildConfig.DEBUG && !vm.accountsAvailable) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Continue without an account (debug build)", color = Muted)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                buildAnnotatedString {
                    append("By continuing you agree to the ")
                    withStyle(SpanStyle(color = Bone, textDecoration = TextDecoration.Underline)) { append("privacy policy") }
                    append(".")
                },
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = "Open privacy policy") { uri.openUri(PRIVACY_POLICY_URL) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}

/** Ink with a slowly drifting lime glow, a dot grid that fades out from it, and solid ink under the text. */
@Composable
private fun SignInBackdrop(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "backdrop")
    val drift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Reverse), label = "drift")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val glow = Offset(w * (0.38f + 0.24f * drift), h * 0.32f)
        drawRect(Brush.radialGradient(listOf(Bento.Lime.copy(alpha = 0.36f), Bento.Lime.copy(alpha = 0.1f), Color.Transparent), center = glow, radius = w * 0.9f))
        drawRect(Brush.radialGradient(listOf(Bento.Lavender.copy(alpha = 0.16f), Color.Transparent), center = Offset(w * (0.95f - 0.25f * drift), h * 0.5f), radius = w * 0.7f))
        val step = 22.dp.toPx()
        val dot = 1.dp.toPx()
        var y = step / 2
        while (y < h * 0.7f) {
            var x = step / 2
            while (x < w) {
                val fade = 1f - (Offset(x, y) - glow).getDistance() / (w * 0.85f)
                if (fade > 0.02f) drawCircle(Color.White.copy(alpha = 0.12f * fade), dot, Offset(x, y))
                x += step
            }
            y += step
        }
        drawRect(Brush.verticalGradient(0.5f to Color.Transparent, 0.78f to Ink, startY = 0f, endY = h))
    }
}

/** Three cards: free cash at the back, the next EMI in the middle, and the debt-free date in front. */
@Composable
private fun CardStack(maxW: Dp, maxH: Dp) {
    val t = rememberInfiniteTransition(label = "cards")
    val phase by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "float")
    val sheen by t.animateFloat(-0.6f, 1.6f, infiniteRepeatable(tween(2600, delayMillis = 2200, easing = FastOutSlowInEasing)), label = "sheen")
    val enter = remember { List(3) { Animatable(0f) } }
    val repaid = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enter.forEachIndexed { i, a -> launch { delay(120L * i); a.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow)) } }
        delay(650)
        repaid.animateTo(0.62f, tween(1500, easing = FastOutSlowInEasing))
    }
    // A card is 1.586 times as wide as it is tall; the fanned stack is about 1.2 card widths tall.
    val cardW = minOf(maxW * 0.8f, 310.dp, maxH / 1.25f)
    val cardH = cardW / 1.586f
    val month = remember { java.time.LocalDate.now().month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH) }

    Box(contentAlignment = Alignment.Center) {
        PlasticCard(
            cardW, Brush.linearGradient(listOf(Color(0xFF45463F), Color(0xFF1C1D19))),
            rotation = -15f + 1.2f * sin(phase + 1.3f), x = -cardW * 0.16f, y = -cardH * 0.46f + 5.dp * sin(phase + 2f), enter = enter[0].value,
        ) {
            Column(Modifier.fillMaxSize()) {
                Text("Free cash · $month", style = MaterialTheme.typography.labelMedium, color = Muted)
                Text(Fmt.money(17187.0), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Bento.Lime)
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth()) {
                    Text("•••• 7730", style = MaterialTheme.typography.labelMedium, color = Bone.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                    Text("SAVINGS", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp, color = Bone.copy(alpha = 0.7f))
                }
            }
        }
        PlasticCard(
            cardW, Brush.linearGradient(listOf(Color(0xFFE9E4FF), Color(0xFFB4A8FF))),
            rotation = 9f + 1.4f * sin(phase + 3.6f), x = cardW * 0.14f, y = -cardH * 0.06f + 6.dp * sin(phase + 4f), enter = enter[1].value,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Car loan EMI", style = MaterialTheme.typography.labelLarge, color = Ink.copy(alpha = 0.7f), modifier = Modifier.weight(1f))
                    Text("Due tomorrow", style = MaterialTheme.typography.labelSmall, color = Ink, modifier = Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 3.dp))
                }
                Text(Fmt.money(11370.0), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Ink)
            }
        }
        PlasticCard(
            cardW, Brush.linearGradient(listOf(Color(0xFFDDFF6B), Bento.Lime, Color(0xFFA9D61B))),
            rotation = -4f + 1.6f * sin(phase), x = 0.dp, y = cardH * 0.36f + 7.dp * sin(phase + 0.5f), enter = enter[2].value, sheen = sheen,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Budgee", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Ink, modifier = Modifier.weight(1f))
                    BrandMark(Modifier.size(24.dp), animate = false, background = Color.Transparent, color = Ink)
                }
                Spacer(Modifier.height(8.dp))
                CardChip()
                Spacer(Modifier.weight(1f))
                Text("DEBT-FREE", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.5.sp, color = Ink.copy(alpha = 0.6f))
                Text("Mar 2029", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 28.sp, letterSpacing = (-0.8).sp, color = Ink)
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Ink.copy(alpha = 0.15f))) {
                    Box(Modifier.fillMaxWidth(repaid.value).fillMaxHeight().clip(CircleShape).background(Ink))
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("${(repaid.value * 100).roundToInt()}% repaid", style = MaterialTheme.typography.labelMedium, color = Ink, modifier = Modifier.weight(1f))
                    Text("•••• 4821", style = MaterialTheme.typography.labelMedium, color = Ink.copy(alpha = 0.7f))
                }
            }
        }
    }
}

/** A rounded, shadowed card with a thin edge highlight and, when [sheen] is set, a light sweeping across it. */
@Composable
private fun PlasticCard(
    width: Dp,
    brush: Brush,
    rotation: Float,
    x: Dp,
    y: Dp,
    enter: Float,
    sheen: Float? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val corner = width * 0.07f
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier
            .offset(x, y)
            .graphicsLayer {
                rotationZ = rotation * enter
                alpha = enter.coerceIn(0f, 1f)
                translationY = (1f - enter) * 80.dp.toPx()
            }
            .size(width, width / 1.586f)
            .shadow(22.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(shape)
            .background(brush)
            .drawWithContent {
                drawContent()
                if (sheen != null) {
                    val cx = size.width * sheen
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.38f), Color.Transparent),
                            start = Offset(cx - size.width * 0.25f, 0f),
                            end = Offset(cx + size.width * 0.25f, size.height),
                        ),
                    )
                }
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), Color.White.copy(alpha = 0.04f))),
                    cornerRadius = CornerRadius(corner.toPx()),
                    style = Stroke(1.dp.toPx()),
                )
            }
            .padding(width * 0.065f),
        content = content,
    )
}

/** The gold contact chip of a payment card. */
@Composable
private fun CardChip() {
    Canvas(Modifier.size(34.dp, 26.dp)) {
        val r = CornerRadius(5.dp.toPx())
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFF3DE96), Color(0xFFC9A44B), Color(0xFFE8CC7A))), cornerRadius = r)
        val line = Color(0xFF8C6D22).copy(alpha = 0.55f)
        val sw = 1.dp.toPx()
        drawLine(line, Offset(0f, size.height / 3), Offset(size.width, size.height / 3), sw)
        drawLine(line, Offset(0f, size.height * 2 / 3), Offset(size.width, size.height * 2 / 3), sw)
        drawLine(line, Offset(size.width * 0.38f, 0f), Offset(size.width * 0.38f, size.height), sw)
        drawRoundRect(line, topLeft = Offset(size.width * 0.38f, size.height / 3), size = androidx.compose.ui.geometry.Size(size.width * 0.3f, size.height / 3), cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(sw))
    }
}

/** A sign-in problem, in a coral card so it reads as an error and not as fine print. */
@Composable
private fun ErrorCard(message: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Bento.Coral.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Lucide.CircleAlert, contentDescription = null, tint = Bento.Coral, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Bone)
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
internal fun GoogleG(modifier: Modifier) {
    val paths = remember { gPaths.map { (c, d) -> c to PathParser().parsePathString(d).toPath() } }
    Canvas(modifier) {
        val s = size.minDimension / 48f
        drawContext.transform.scale(s, s, androidx.compose.ui.geometry.Offset.Zero)
        paths.forEach { (c, p) -> drawPath(p, c) }
    }
}

/* ---- Welcome illustrations, built from the app's own charts ---- */

/** A gentle float for art pieces, each at its own pace. */
@Composable
private fun floatY(periodMs: Int, amplitude: Dp, phase: Float = 0f): Dp {
    val t = rememberInfiniteTransition(label = "float")
    val v by t.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(periodMs, easing = LinearEasing)), label = "f")
    return amplitude * sin(v + phase)
}

/** A frosted panel the art sits on. */
@Composable
private fun Glass(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.03f))))
            .drawWithContent {
                drawContent()
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.02f))),
                    cornerRadius = CornerRadius(28.dp.toPx()), style = Stroke(1.dp.toPx()),
                )
            },
        content = content,
    )
}

@Composable
private fun LoansArt(active: Boolean) {
    val repaid = remember { Animatable(0f) }
    LaunchedEffect(active) { if (active) { repaid.snapTo(0f); repaid.animateTo(0.62f, tween(1600, easing = FastOutSlowInEasing)) } }
    Box(contentAlignment = Alignment.Center) {
        Glass(Modifier.size(250.dp)) {
            RingGauge(repaid.value, Bento.Lime, Modifier.size(190.dp).align(Alignment.Center), stroke = 16.dp, track = Color.White.copy(alpha = 0.08f), tickColor = Color.White.copy(alpha = 0.18f)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(repaid.value * 100).roundToInt()}%", fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 40.sp, letterSpacing = (-1).sp, color = Bone)
                    Text("repaid", style = MaterialTheme.typography.labelMedium, color = Muted)
                }
            }
        }
        LogoChip("hdfc", "Car loan · due in 3 days", FlowColors.Emi, Modifier.align(Alignment.TopStart).offset((-34).dp, (-14).dp + floatY(5200, 5.dp)))
        ArtChip("Debt-free Mar 2029", Bento.Lime, Modifier.align(Alignment.BottomEnd).offset(30.dp, 4.dp + floatY(6100, 6.dp, 2f)))
        ArtChip("₹38K interest saved", Bento.Lavender, Modifier.align(Alignment.CenterEnd).offset(40.dp, (-40).dp + floatY(7000, 4.dp, 4f)))
    }
}

/** A chip with a bank's logo. */
@Composable
private fun LogoChip(bank: String, text: String, color: Color, modifier: Modifier = Modifier) {
    val brand = remember(bank) { Brands.find(bank) }
    Row(modifier.clip(RoundedCornerShape(50)).background(color).padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (brand != null) BrandLogo(brand, size = 24.dp) else Spacer(Modifier.width(8.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge, color = Ink)
    }
}

private class Sms(val bank: String, val sender: String, val body: String, val result: String, val color: Color)

/** Bank messages arrive one by one and each turns into something tracked. */
@Composable
private fun SmsArt(active: Boolean) {
    val msgs = remember {
        listOf(
            Sms("hdfc", "HDFC Bank", "Rs 11,370 debited from a/c XX4821 towards loan EMI.", "Car loan EMI paid", Bento.Lime),
            Sms("sbi", "SBI Card", "Total amt due Rs 16,750, min Rs 840. Due 22 Dec.", "Card bill · due 22 Dec", Bento.Amber),
            Sms("icici", "ICICI Bank", "Rs 640 spent on card XX1093 at Swiggy.", "Food · ₹640", Bento.Lavender),
        )
    }
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        while (true) {
            shown = 0
            delay(300)
            for (i in 1..msgs.size * 2) { shown = i; delay(650) }
            delay(2600)
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        msgs.forEachIndexed { i, m ->
            val bubble = shown >= i * 2 + 1
            val tick = shown >= i * 2 + 2
            val a by animateFloatAsState(if (bubble) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessLow), label = "b")
            val t by animateFloatAsState(if (tick) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow), label = "t")
            Column(Modifier.graphicsLayer { alpha = a; translationY = (1f - a) * 40.dp.toPx() }) {
                Glass(Modifier.fillMaxWidth(0.92f)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Brands.find(m.bank)?.let { BrandLogo(it, size = 34.dp) }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(m.sender, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Bone)
                            Text(m.body, style = MaterialTheme.typography.bodySmall, color = Bone.copy(alpha = 0.75f), maxLines = 2)
                        }
                    }
                }
                Row(
                    Modifier.align(Alignment.End).padding(top = 6.dp).graphicsLayer { alpha = t; scaleX = 0.8f + 0.2f * t; scaleY = 0.8f + 0.2f * t },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "✓  ${m.result}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Ink,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(m.color).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

/** Three of the user's cards fanned out, each with its due chip. */
@Composable
private fun CardsArt(active: Boolean) {
    val cards = remember {
        listOf(
            com.loanly.app.data.CreditCard(issuer = "SBI Card", name = "SimplyCLICK", last4 = "7730", network = com.loanly.app.data.CardNetwork.VISA),
            com.loanly.app.data.CreditCard(issuer = "Axis Bank", name = "Magnus", last4 = "5521", network = com.loanly.app.data.CardNetwork.MASTERCARD),
            com.loanly.app.data.CreditCard(issuer = "HDFC Bank", name = "Regalia", last4 = "4821", network = com.loanly.app.data.CardNetwork.VISA),
        )
    }
    val enter = remember { List(3) { Animatable(0f) } }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        enter.forEach { it.snapTo(0f) }
        enter.forEachIndexed { i, a -> launch { delay(110L * i); a.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow)) } }
    }
    val chips = listOf("Due 22 Dec" to urgencyColor(0.3f), "Paid" to urgencyColor(0f), "Due in 2 days" to urgencyColor(0.9f))
    val rot = listOf(-12f, 7f, -3f)
    val x = listOf((-34).dp, 34.dp, 0.dp)
    val y = listOf((-92).dp, (-30).dp, 52.dp)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val w = minOf(maxWidth * 0.78f, 300.dp)
        cards.forEachIndexed { i, c ->
            val e = enter[i].value
            Box(
                Modifier.offset(x[i], y[i] + floatY(6000 + i * 900, 6.dp, i * 1.7f)).width(w).graphicsLayer {
                    rotationZ = rot[i] * e
                    alpha = e.coerceIn(0f, 1f)
                    translationY = (1f - e) * 90.dp.toPx()
                },
            ) {
                CreditCardFace(c, glow = chips[i].second.takeIf { i == 2 }, shine = i == 2)
                Text(
                    chips[i].first, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Ink,
                    modifier = Modifier.align(if (i == 2) Alignment.BottomEnd else Alignment.TopEnd).offset(8.dp, if (i == 2) 10.dp else (-10).dp).clip(RoundedCornerShape(50)).background(chips[i].second).padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun MoneyArt(active: Boolean) {
    val left = remember { Animatable(0f) }
    LaunchedEffect(active) { if (active) { left.snapTo(0f); left.animateTo(17_187f, tween(1400, easing = FastOutSlowInEasing)) } }
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Left this month", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Text("₹" + "%,d".format(left.value.roundToInt()), fontFamily = Grotesk, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-1).sp, color = Bento.Lime)
                }
                ArtChip("Health 72", Bento.Lavender)
            }
            Spacer(Modifier.height(10.dp))
            Waterfall(
                listOf(
                    WaterStep("Income", 100.0, Bento.Lime, total = true),
                    WaterStep("EMIs", 35.0, FlowColors.Emi),
                    WaterStep("Needs", 25.0, FlowColors.Needs),
                    WaterStep("Wants", 20.0, FlowColors.Wants),
                    WaterStep("Left", 20.0, Bento.Lime, total = true),
                ),
                height = 170.dp,
                showAmounts = false,
            )
        }
    }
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
