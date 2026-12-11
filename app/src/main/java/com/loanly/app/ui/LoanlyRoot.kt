package com.loanly.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.loanly.app.BuildConfig
import com.loanly.app.data.Expense
import com.loanly.app.data.LoanType
import com.loanly.app.data.Region
import com.loanly.app.domain.BounceGuard
import com.loanly.app.domain.BounceGuardReport
import com.loanly.app.domain.Budgets
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.Lending
import com.loanly.app.domain.LoanClosure
import com.loanly.app.domain.Lookout
import com.loanly.app.domain.Lookouts
import com.loanly.app.domain.NudgeAction
import com.loanly.app.domain.SpendIntel
import com.loanly.app.domain.SpendReport
import com.loanly.app.metrics.Metrics
import com.loanly.app.scan.ScannedCard
import com.loanly.app.ui.components.Intro
import com.loanly.app.ui.components.GlassBackdrop
import com.loanly.app.ui.components.LoadingBox
import com.loanly.app.ui.components.LocalBottomBarPadding
import com.loanly.app.ui.components.LocalRailPadding
import com.loanly.app.ui.components.LocalTour
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.components.NavBarHeight
import com.loanly.app.ui.components.NavRailWidth
import com.loanly.app.ui.components.NavTab
import com.loanly.app.ui.components.NeonNavBar
import com.loanly.app.ui.components.NeonNavRail
import com.loanly.app.ui.components.TourOverlay
import com.loanly.app.ui.components.TourState
import com.loanly.app.ui.components.TourStop
import com.loanly.app.ui.components.WidthClass
import com.loanly.app.ui.components.glassHazeStyle
import com.loanly.app.ui.components.isShortWindow
import com.loanly.app.ui.components.widthClass
import com.loanly.app.ui.screens.BounceGuardScreen
import com.loanly.app.ui.screens.BudgetsScreen
import com.loanly.app.ui.screens.CalculatorScreen
import com.loanly.app.ui.screens.CardDetailScreen
import com.loanly.app.ui.screens.CardEditScreen
import com.loanly.app.ui.screens.CardScanScreen
import com.loanly.app.ui.screens.CardsScreen
import com.loanly.app.ui.screens.CashFlowScreen
import com.loanly.app.ui.screens.DashboardScreen
import com.loanly.app.ui.screens.ExpenseEditScreen
import com.loanly.app.ui.screens.FeesScreen
import com.loanly.app.ui.screens.IncomeEditScreen
import com.loanly.app.ui.screens.LentScreen
import com.loanly.app.ui.screens.LoanDetailScreen
import com.loanly.app.ui.screens.LoanEditScreen
import com.loanly.app.ui.screens.LoansScreen
import com.loanly.app.ui.screens.MessagesScreen
import com.loanly.app.ui.screens.OpeningAnimation
import com.loanly.app.ui.screens.PlanScreen
import com.loanly.app.ui.screens.SettingsScreen
import com.loanly.app.ui.screens.SignInScreen
import com.loanly.app.ui.screens.SpendingScreen
import com.loanly.app.ui.screens.SubscriptionsScreen
import com.loanly.app.ui.screens.WelcomeScreen
import com.loanly.app.util.Fmt
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** A screen a notification asked to open, waiting for the app to be ready. */
object DeepLink {
    val route = MutableStateFlow<String?>(null)
}

object Routes {
    const val DASHBOARD = "dashboard"
    const val LOANS = "loans"
    const val CASHFLOW = "cashflow"
    const val PLAN = "plan"
    const val LOAN_DETAIL = "loan/{id}"
    const val LOAN_EDIT = "loan-edit?id={id}"
    const val EXPENSE_EDIT = "expense-edit?id={id}"
    const val INCOME_EDIT = "income-edit?id={id}"
    const val MESSAGES = "messages"
    const val SETTINGS = "settings"
    const val SIGN_IN = "sign-in"
    const val CALCULATOR = "calculator"
    const val SPENDING = "spending"
    const val BOUNCE_GUARD = "bounce-guard"
    const val BUDGETS = "budgets"
    const val CARDS = "cards"
    const val CARD_DETAIL = "card/{id}"
    const val CARD_EDIT = "card-edit?id={id}"
    const val CARD_SCAN = "card-scan"
    const val FEES = "fees"
    const val SUBSCRIPTIONS = "subscriptions"
    const val LENT = "lent"

    fun cardDetail(id: Long) = "card/$id"
    fun cardEdit(id: Long? = null) = if (id == null) "card-edit" else "card-edit?id=$id"

    fun loanDetail(id: Long) = "loan/$id"
    fun loanEdit(id: Long? = null) = if (id == null) "loan-edit" else "loan-edit?id=$id"
    fun expenseEdit(id: Long? = null) = if (id == null) "expense-edit" else "expense-edit?id=$id"
    fun incomeEdit(id: Long? = null) = if (id == null) "income-edit" else "income-edit?id=$id"
}

private enum class TopTab(val route: String, val label: String) {
    HOME(Routes.DASHBOARD, "Home"),
    LOANS(Routes.LOANS, "Loans"),
    CARDS(Routes.CARDS, "Cards"),
    CASHFLOW(Routes.CASHFLOW, "Cash"),
    PLAN(Routes.PLAN, "Plan");

    val icon: ImageVector
        @Composable get() = when (this) {
            HOME -> Lucide.House
            LOANS -> Lucide.Landmark
            CARDS -> Lucide.CreditCard
            CASHFLOW -> Lucide.ArrowDownUp
            PLAN -> Lucide.Target
        }
}

/**
 * What opens first: the opening animation on every cold start, then welcome and Google
 * sign-in for anyone not signed in, then the app.
 */
@Composable
fun AppGate(skippedBefore: Boolean = false) {
    val account: AccountViewModel = viewModel(factory = AccountViewModel.Factory)
    val user by account.user.collectAsStateWithLifecycle()
    var opening by rememberSaveable { mutableStateOf(true) }
    // Debug builds without Firebase can't sign in; this lets them in anyway, and remembers it
    // so the welcome isn't shown on every start. A build with Firebase ignores it.
    var skippedNow by rememberSaveable { mutableStateOf(false) }
    val skipped = skippedNow || (BuildConfig.DEBUG && skippedBefore && !account.accountsAvailable)
    var signInStep by rememberSaveable { mutableStateOf(false) }
    val stage = when {
        opening -> 0
        user == null && !skipped -> if (signInStep) 2 else 1
        else -> 3
    }
    AnimatedContent(
        stage,
        transitionSpec = {
            (fadeIn(tween(380)) togetherWith
                fadeOut(tween(240)))
        },
        label = "gate",
    ) { s ->
        when (s) {
            0 -> OpeningAnimation { opening = false }
            1 -> WelcomeScreen { signInStep = true }
            2 -> {
                BackHandler { signInStep = false }
                SignInScreen(vm = account, onBack = { signInStep = false }, onSignedIn = {}, onSkip = {
                    skippedNow = true
                    account.setSignInSkipped()
                })
            }
            else -> LoanlyRoot()
        }
    }
}

private val tourStops = listOf(
    TourStop("home_hero", "Your month at a glance", "What's left after EMIs and bills, and how your income splits between them."),
    TourStop("home_add", "Add anything", "Add a loan, a monthly bill or income here. Most of it also arrives on its own from your bank SMS."),
    TourStop("tab_1", "Loans", "Every loan with what's left to pay, its rate, and when it ends."),
    TourStop("tab_2", "Cash flow", "Spending by day and category, recurring bills and your income."),
    TourStop("tab_3", "Plan", "A payoff plan that shows how much sooner you can be debt-free, and how much interest you'd keep."),
    TourStop("home_more", "Settings and backup", "Your account, backup, app lock, budgets and region. You can replay this tour from Settings."),
)

@Composable
fun LoanlyRoot() {
    val nav = rememberNavController()
    val vm: MainViewModel = viewModel(factory = MainViewModel.Factory)
    val account: AccountViewModel = viewModel(factory = AccountViewModel.Factory)
    val backStack by nav.currentBackStackEntryAsState()
    val currentTab = TopTab.entries.firstOrNull { it.route == backStack?.destination?.route }
    val haze = remember { HazeState() }
    val tour = remember { TourState() }
    val appSettings by account.settings.collectAsStateWithLifecycle()
    var touring by remember { mutableStateOf(false) }
    // The tour starts once Home has settled, the first time only (or after "Replay tour").
    LaunchedEffect(appSettings.tourDone, currentTab) {
        if (!appSettings.tourDone && currentTab == TopTab.HOME) {
            kotlinx.coroutines.delay(900)
            touring = true
        }
    }

    RequestNotificationPermission()
    // A tapped notification: go to the screen it's about (tabs switch, others open on top).
    val link by DeepLink.route.collectAsStateWithLifecycle()
    LaunchedEffect(link, backStack != null) {
        val r = link ?: return@LaunchedEffect
        if (backStack == null) return@LaunchedEffect
        DeepLink.route.value = null
        val tab = TopTab.entries.firstOrNull { it.route == r }
        runCatching { if (tab != null) nav.navigateToTab(r) else nav.navigate(r) { launchSingleTop = true } }
    }
    // Each time the app comes to the foreground: read new SMS, notice permission changes made
    // in system settings, and pick up data another phone saved to the account.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        vm.refreshAccess()
        vm.scanMessages()
        account.onAppStart()
    }

    // Usage metrics: one screen_view per destination.
    DisposableEffect(nav) {
        val listener = NavController.OnDestinationChangedListener { _, dest, _ -> dest.route?.let(Metrics::screen) }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val useRail = widthClass() != WidthClass.COMPACT || isShortWindow()
    val startInset = WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(LayoutDirection.Ltr)
    val barHeight = when {
        currentTab == null -> 0.dp
        useRail -> navInset + 8.dp
        else -> NavBarHeight + 12.dp + 16.dp + navInset
    }
    val railPadding = if (currentTab != null && useRail) startInset + NavRailWidth + 16.dp else 0.dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            GlassBackdrop()
            CompositionLocalProvider(
                LocalBottomBarPadding provides barHeight,
                LocalRailPadding provides railPadding,
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                LocalTour provides tour,
            ) {
                LoanlyNavHost(nav, vm, account, Modifier.fillMaxSize())
            }
        }
        if (currentTab != null && useRail) {
            CompositionLocalProvider(LocalTour provides tour) {
                NeonNavRail(
                    tabs = TopTab.entries.map { NavTab(it.label, it.icon) },
                    selected = TopTab.entries.indexOf(currentTab),
                    onSelect = { nav.navigateToTab(TopTab.entries[it].route) },
                    modifier = Modifier.align(Alignment.CenterStart).padding(start = startInset + 12.dp),
                )
            }
        } else if (currentTab != null) {
            // Content fades out under the floating bar instead of being cut off.
            val bg = MaterialTheme.colorScheme.background
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(barHeight + 24.dp)
                    .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg.copy(alpha = 0.92f), bg))),
            )
            val tabs = TopTab.entries.map { NavTab(it.label, it.icon) }
            CompositionLocalProvider(LocalTour provides tour) {
            NeonNavBar(
                tabs = tabs,
                selected = TopTab.entries.indexOf(currentTab),
                onSelect = { nav.navigateToTab(TopTab.entries[it].route) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = navInset + 12.dp)
                    .fillMaxWidth(),
            )
            }
        }
        if (touring && !appSettings.tourDone) {
            TourOverlay(tour, tourStops) {
                touring = false
                account.setTourDone(true)
            }
        }
    }
}

private const val TAB_FADE_IN = 150
private const val TAB_FADE_OUT = 90
private val tabRoutes = setOf(Routes.DASHBOARD, Routes.LOANS, Routes.CARDS, Routes.CASHFLOW, Routes.PLAN)

@Composable
private fun LoanlyNavHost(nav: NavHostController, vm: MainViewModel, account: AccountViewModel, modifier: Modifier) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val scan by vm.scanState.collectAsStateWithLifecycle()
    val settings by account.settings.collectAsStateWithLifecycle()
    val user by account.user.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    val lent by vm.lent.collectAsStateWithLifecycle()
    val gold by vm.gold.collectAsStateWithLifecycle()
    // The gold price is fetched only when a gold loan has its weight entered.
    val watchesGold = summary?.activeLoans?.any { it.loan.type == LoanType.GOLD && (it.loan.goldGrams ?: 0.0) > 0 } == true
    LaunchedEffect(watchesGold, settings.region) {
        if (watchesGold) vm.refreshGold(settings.region.currencyCode)
    }
    // Spending history is worked out off the main thread whenever new bank messages land.
    val spendReport by produceState<SpendReport?>(null, messages, settings.learnedGroups) {
        value = withContext(Dispatchers.Default) {
            val learned = SpendIntel.parseLearned(settings.learnedGroups)
            SpendIntel.report(messages, LocalDate.now(), learned = learned)
        }
    }
    // Which EMIs are about to bounce, from the balances in bank messages.
    val guard by produceState<BounceGuardReport?>(null, summary, messages, settings.loanAccounts) {
        val s = summary ?: return@produceState
        value = withContext(Dispatchers.Default) {
            BounceGuard.report(s, messages, LocalDate.now(), settings.loanAccounts)
        }
    }
    // Longer loans, bank fees, yearly bills, card statements and loan loose ends, from the user's own data.
    val lookout by produceState<Lookout?>(null, summary, messages, cards, settings.closureSteps, settings.region, lent, gold, guard) {
        val s = summary ?: return@produceState
        value = withContext(Dispatchers.Default) {
            Lookouts.find(
                s, messages, cards, settings.closureSteps, settings.region == Region.INDIA, LocalDate.now(),
                lent = lent.orEmpty(), gold = gold, guard = guard,
            )
        }
    }
    val lookoutNudges = remember(lookout, Fmt.region) { lookout?.let { Lookouts.nudges(it, LocalDate.now()) }.orEmpty() }
    // A new expense filled in from a nudge, waiting for the expense form to open.
    var expenseDraft by remember { mutableStateOf<Expense?>(null) }
    // Budgets against this month's spends, plus suggestions for groups without one.
    val budgets = remember(spendReport, settings.budgets, summary) {
        spendReport?.let { Budgets.report(it, settings.budgets, summary?.expenses.orEmpty()) }
    }
    val idArg = navArgument("id") {
        type = NavType.LongType
        defaultValue = -1L
    }

    // Context cards ask for a next step; this is where each one goes.
    val onNudge: (NudgeAction) -> Unit = { a ->
        when (a) {
            is NudgeAction.OpenLoan -> nav.navigate(Routes.loanDetail(a.id))
            is NudgeAction.OpenExpense -> nav.navigate(Routes.expenseEdit(a.id))
            NudgeAction.AddIncome -> nav.navigate(Routes.incomeEdit())
            NudgeAction.AddExpense -> nav.navigate(Routes.expenseEdit())
            NudgeAction.AddLoan -> nav.navigate(Routes.loanEdit())
            NudgeAction.OpenPlan -> nav.navigateToTab(Routes.PLAN)
            is NudgeAction.OpenCard -> nav.navigate(Routes.cardDetail(a.id))
            NudgeAction.OpenFees -> nav.navigate(Routes.FEES)
            NudgeAction.OpenGuard -> nav.navigate(Routes.BOUNCE_GUARD)
            NudgeAction.OpenSubscriptions -> nav.navigate(Routes.SUBSCRIPTIONS)
            NudgeAction.OpenLent -> nav.navigate(Routes.LENT)
            is NudgeAction.AddYearlyBill -> {
                expenseDraft = a.bill.toExpense()
                nav.navigate(Routes.expenseEdit())
            }
        }
    }

    // Tabs swap with a quick crossfade, going back from a tab to Home too: it's a tab change, not a
    // screen closing. Detail screens slide in from the side and back out.
    fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSwap() =
        initialState.destination.route in tabRoutes && targetState.destination.route in tabRoutes
    // The first screen's entrance plays once; after that, screens appear finished.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2_500)
        Intro.played = true
    }
    NavHost(
        navController = nav,
        startDestination = Routes.DASHBOARD,
        modifier = modifier,
        enterTransition = {
            if (tabSwap()) fadeIn(tween(TAB_FADE_IN, delayMillis = TAB_FADE_OUT / 2))
            else fadeIn(tween(200)) + slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 4 }
        },
        exitTransition = { if (tabSwap()) fadeOut(tween(TAB_FADE_OUT)) else fadeOut(tween(120)) },
        popEnterTransition = {
            if (tabSwap()) fadeIn(tween(TAB_FADE_IN, delayMillis = TAB_FADE_OUT / 2))
            else fadeIn(tween(200)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.98f)
        },
        popExitTransition = {
            if (tabSwap()) fadeOut(tween(TAB_FADE_OUT))
            else fadeOut(tween(160)) + slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 }
        },
        // The back swipe follows the same transitions; the library's own default shrinks the page.
        predictivePopEnterTransition = {
            if (tabSwap()) fadeIn(tween(TAB_FADE_IN))
            else fadeIn(tween(200)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.98f)
        },
        predictivePopExitTransition = {
            if (tabSwap()) fadeOut(tween(TAB_FADE_OUT))
            else fadeOut(tween(160)) + slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 4 }
        },
    ) {
        composable(Routes.DASHBOARD) {
            DashboardScreen(
                summary = summary,
                onAddIncome = { nav.navigate(Routes.incomeEdit()) },
                onAddLoan = { nav.navigate(Routes.loanEdit()) },
                onAddExpense = { nav.navigate(Routes.expenseEdit()) },
                onOpenLoan = { nav.navigate(Routes.loanDetail(it)) },
                onOpenExpense = { nav.navigate(Routes.expenseEdit(it)) },
                onOpenPlan = { nav.navigateToTab(Routes.PLAN) },
                onOpenCashFlow = { nav.navigateToTab(Routes.CASHFLOW) },
                onOpenMessages = { nav.navigate(Routes.MESSAGES) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
                onOpenCalculator = { nav.navigate(Routes.CALCULATOR) },
                onOpenSpending = { nav.navigate(Routes.SPENDING) },
                spend = spendReport,
                guard = guard,
                onOpenGuard = { nav.navigate(Routes.BOUNCE_GUARD) },
                budgets = budgets,
                onOpenBudgets = { nav.navigate(Routes.BUDGETS) },
                onTickDue = { d -> d.instalment?.let { vm.setEmiPaid(d.refId, it, true) } },
                autoTracking = scan.smsAccess || scan.emailAccess,
                messages = messages,
                onLoadSample = vm::loadSampleData,
                region = settings.region,
                onRegionChange = account::setRegion,
                signedIn = user != null,
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                askAnalytics = BuildConfig.FIREBASE_CONFIGURED && settings.analyticsConsent == null && settings.region.analyticsNeedsOptIn,
                onAnswerAnalytics = account::setAnalyticsConsent,
                cards = cards,
                onOpenCard = { nav.navigate(Routes.cardDetail(it)) },
                lookouts = lookoutNudges,
                onNudge = onNudge,
            )
        }
        composable(Routes.FEES) {
            FeesScreen(report = lookout?.fees, onBack = { nav.popBackStack() })
        }
        composable(Routes.SUBSCRIPTIONS) {
            SubscriptionsScreen(report = lookout?.subscriptions, autoTracking = scan.smsAccess || scan.emailAccess, onBack = { nav.popBackStack() })
        }
        composable(Routes.LENT) {
            val hints = remember(spendReport, lent, user, messages) {
                spendReport?.let { Lending.hints(it.txns, lent.orEmpty(), LocalDate.now(), user?.name, Lending.credits(messages)) }.orEmpty()
            }
            LentScreen(lent = lent, hints = hints, onSave = vm::saveLent, onDelete = vm::deleteLent, onBack = { nav.popBackStack() })
        }
        composable(Routes.CARDS) {
            CardsScreen(
                overview = cards,
                summary = summary,
                onAdd = { nav.navigate(Routes.cardEdit()) },
                onOpen = { nav.navigate(Routes.cardDetail(it)) },
                onAddFound = { vm.saveCard(it.toCard()) },
                onNudge = onNudge,
            )
        }
        composable(Routes.CARD_DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            CardDetailScreen(
                status = cards?.cards?.firstOrNull { it.card.id == id },
                overview = cards,
                summary = summary,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.cardEdit(id)) },
                onPay = vm::addCardPayment,
                onDeletePayment = vm::deleteCardPayment,
                onSaveBill = vm::saveCardBill,
                onDeleteBill = vm::deleteCardBill,
                onNudge = onNudge,
                waiver = lookout?.waivers?.firstOrNull { it.status.card.id == id },
            )
        }
        composable(Routes.CARD_SCAN) {
            CardScanScreen(
                onBack = { nav.popBackStack() },
                onFound = { found ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(SCAN_RESULT, found)
                    nav.popBackStack()
                },
            )
        }
        composable(Routes.CARD_EDIT, arguments = listOf(idArg)) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            val o = cards
            if (o == null && id >= 0) {
                LoadingBox(PaddingValues())
            } else {
                val scan by entry.savedStateHandle.getStateFlow<ScannedCard?>(SCAN_RESULT, null).collectAsStateWithLifecycle()
                CardEditScreen(
                    existing = o?.cards?.firstOrNull { it.card.id == id }?.card,
                    onScan = { nav.navigate(Routes.CARD_SCAN) },
                    scanned = scan,
                    onScanUsed = { entry.savedStateHandle[SCAN_RESULT] = null },
                    onBack = { nav.popBackStack() },
                    onSave = { card ->
                        vm.saveCard(card)
                        nav.popBackStack()
                    },
                    onDelete = { card ->
                        vm.deleteCard(card.id)
                        nav.popBackStack(Routes.CARDS, inclusive = false)
                    },
                )
            }
        }
        composable(Routes.LOANS) {
            LoansScreen(
                summary = summary,
                onAdd = { nav.navigate(Routes.loanEdit()) },
                onOpen = { nav.navigate(Routes.loanDetail(it)) },
                onNudge = onNudge,
                guard = guard,
                onOpenGuard = { nav.navigate(Routes.BOUNCE_GUARD) },
            )
        }
        composable(Routes.CASHFLOW) {
            CashFlowScreen(
                summary = summary,
                onAddExpense = { nav.navigate(Routes.expenseEdit()) },
                onEditExpense = { nav.navigate(Routes.expenseEdit(it)) },
                onAddIncome = { nav.navigate(Routes.incomeEdit()) },
                onEditIncome = { nav.navigate(Routes.incomeEdit(it)) },
                onNudge = onNudge,
                spend = spendReport,
                onOpenSpending = { nav.navigate(Routes.SPENDING) },
                subscriptionsMonthly = lookout?.subscriptions?.monthly,
                lentOut = lent?.let(Lending::outstanding),
                onOpenSubscriptions = { nav.navigate(Routes.SUBSCRIPTIONS) },
                onOpenLent = { nav.navigate(Routes.LENT) },
            )
        }
        composable(Routes.PLAN) {
            PlanScreen(
                summary = summary,
                onOpenLoan = { nav.navigate(Routes.loanDetail(it)) },
                onNudge = onNudge,
                // Only worth showing when a loan's interest can cut tax: a home or education loan.
                showTax = settings.region == Region.INDIA &&
                    summary?.activeLoans?.any { it.loan.type == LoanType.HOME || it.loan.type == LoanType.EDUCATION } == true,
                tax = settings.taxProfile,
                onTax = account::setTaxProfile,
            )
        }
        composable(Routes.LOAN_DETAIL, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            LoanDetailScreen(
                summary = summary,
                loanId = id,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.loanEdit(id)) },
                onDelete = {
                    vm.deleteLoan(it)
                    nav.popBackStack()
                },
                onTick = { instalment, paid -> vm.setEmiPaid(id, instalment, paid) },
                onMarkOverduePaid = { vm.markOverduePaid(id) },
                onAddPayment = vm::addPayment,
                onDeletePayment = vm::deletePayment,
                guard = guard,
                onChooseAccount = account::setLoanAccount,
                onOpenGuard = { nav.navigate(Routes.BOUNCE_GUARD) },
                creep = lookout?.creeps?.firstOrNull { it.status.loan.id == id },
                closure = summary?.loans?.firstOrNull { it.loan.id == id }
                    ?.let { LoanClosure.plan(it, settings.closureSteps, LocalDate.now(), settings.region == Region.INDIA) },
                onClosureStep = { step, done -> account.setClosureStep(id, step, done) },
                gold = lookout?.gold?.firstOrNull { it.status.loan.id == id },
                onRetryGold = { vm.refreshGold(settings.region.currencyCode) },
            )
        }
        composable(Routes.BOUNCE_GUARD) {
            BounceGuardScreen(
                report = guard,
                summary = summary,
                onBack = { nav.popBackStack() },
                onOpenLoan = { nav.navigate(Routes.loanDetail(it)) },
                onChoose = account::setLoanAccount,
                salary = lookout?.salary,
            )
        }
        composable(Routes.SPENDING) {
            SpendingScreen(
                report = spendReport,
                autoTracking = scan.smsAccess || scan.emailAccess,
                onBack = { nav.popBackStack() },
                onOpenMessages = { nav.navigate(Routes.MESSAGES) },
                budgets = budgets,
                onOpenBudgets = { nav.navigate(Routes.BUDGETS) },
            )
        }
        composable(Routes.BUDGETS) {
            BudgetsScreen(
                report = budgets,
                onBack = { nav.popBackStack() },
                onSet = account::setBudget,
                onSetAll = account::setBudgets,
                autoTracking = scan.smsAccess || scan.emailAccess,
                onOpenMessages = { nav.navigate(Routes.MESSAGES) },
            )
        }
        composable(Routes.MESSAGES) {
            val offerCount by vm.offerCount.collectAsStateWithLifecycle()
            MessagesScreen(
                summary = summary,
                messages = messages,
                offerCount = offerCount,
                scan = scan,
                onBack = { nav.popBackStack() },
                disclosureAccepted = settings.trackingDisclosureAccepted,
                onAcceptDisclosure = vm::acceptTrackingDisclosure,
                onRefreshAccess = vm::refreshAccess,
                onScan = vm::scanMessages,
                onRescan = vm::rescanMessages,
                onApply = vm::applyMessage,
                onDismiss = vm::dismissMessage,
                onUndo = vm::undoMessage,
                onOpenLoan = { nav.navigate(Routes.loanDetail(it)) },
                onAddLoan = { nav.navigate(Routes.loanEdit()) },
                onAddExpense = vm::saveExpense,
            )
        }
        composable(Routes.LOAN_EDIT, arguments = listOf(idArg)) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            EditHost(summary, id, find = { s -> s.loans.firstOrNull { it.loan.id == id } }) { existing ->
                LoanEditScreen(
                    existingStatus = existing,
                    onSave = { loan, target ->
                        vm.saveLoan(loan, target)
                        nav.popBackStack()
                    },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable(Routes.EXPENSE_EDIT, arguments = listOf(idArg)) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            EditHost(summary, id, find = { s -> s.expenses.firstOrNull { it.expense.id == id }?.expense }) { existing ->
                // A draft from a nudge is used once, then forgotten when the form closes.
                val draft = remember { expenseDraft.takeIf { existing == null } }
                DisposableEffect(Unit) { onDispose { expenseDraft = null } }
                ExpenseEditScreen(
                    existing = existing,
                    draft = draft,
                    summary = summary,
                    onSave = {
                        vm.saveExpense(it)
                        nav.popBackStack()
                    },
                    onDelete = {
                        vm.deleteExpense(it)
                        nav.popBackStack()
                    },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable(Routes.INCOME_EDIT, arguments = listOf(idArg)) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            EditHost(summary, id, find = { s -> s.incomes.firstOrNull { it.id == id } }) { existing ->
                IncomeEditScreen(
                    existing = existing,
                    summary = summary,
                    onSave = {
                        vm.saveIncome(it)
                        nav.popBackStack()
                    },
                    onDelete = {
                        vm.deleteIncome(it)
                        nav.popBackStack()
                    },
                    onBack = { nav.popBackStack() },
                )
            }
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                vm = account,
                summary = summary,
                onBack = { nav.popBackStack() },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onReplayTour = {
                    account.setTourDone(false)
                    nav.navigateToTab(Routes.DASHBOARD)
                },
                onOpenAutoTrack = { nav.navigate(Routes.MESSAGES) },
                onLoadSample = vm::loadSampleData,
                onClearAll = vm::clearAll,
            )
        }
        composable(Routes.SIGN_IN) {
            SignInScreen(vm = account, onBack = { nav.popBackStack() }, onSignedIn = { nav.popBackStack() })
        }
        composable(Routes.CALCULATOR) {
            CalculatorScreen(onBack = { nav.popBackStack() })
        }
    }
}

private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Waits for data before showing an edit form so its fields start from the saved values. */
@Composable
private fun <T> EditHost(summary: FinanceSummary?, id: Long, find: (FinanceSummary) -> T?, content: @Composable (T?) -> Unit) {
    when {
        id < 0 -> content(null)
        summary == null -> LoadingBox(PaddingValues())
        else -> content(find(summary))
    }
}

@Composable
private fun RequestNotificationPermission() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

/** A scan handed back to the card form: only what the scan keeps, never a card number. */
private const val SCAN_RESULT = "card_scan"
