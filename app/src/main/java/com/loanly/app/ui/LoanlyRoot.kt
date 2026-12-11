package com.loanly.app.ui

import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.calculateStartPadding
import com.loanly.app.ui.components.NeonNavRail
import com.loanly.app.ui.components.LocalRailPadding
import com.loanly.app.ui.components.isShortWindow
import com.loanly.app.ui.components.WidthClass
import com.loanly.app.ui.components.widthClass
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.graphics.Brush
import com.loanly.app.BuildConfig
import com.loanly.app.metrics.Metrics
import com.loanly.app.ui.components.NeonNavBar
import com.loanly.app.ui.components.NavTab
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.loanly.app.domain.FinanceSummary
import com.loanly.app.domain.NudgeAction
import com.loanly.app.ui.components.GlassBackdrop
import com.loanly.app.ui.components.LoadingBox
import com.loanly.app.ui.components.LocalBottomBarPadding
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.components.glassHazeStyle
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
import com.loanly.app.ui.screens.IncomeEditScreen
import com.loanly.app.ui.screens.LoanDetailScreen
import com.loanly.app.ui.screens.LoanEditScreen
import com.loanly.app.ui.screens.LoansScreen
import com.loanly.app.ui.screens.MessagesScreen
import com.loanly.app.ui.screens.PlanScreen
import com.loanly.app.ui.screens.SettingsScreen
import com.loanly.app.ui.screens.SignInScreen
import androidx.compose.animation.togetherWith
import com.loanly.app.ui.components.LocalTour
import com.loanly.app.ui.components.TourOverlay
import com.loanly.app.ui.components.TourStop
import com.loanly.app.ui.components.TourState
import com.loanly.app.ui.screens.SpendingScreen
import androidx.compose.runtime.produceState
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

/** A screen a notification asked to open, waiting for the app to be ready. */
object DeepLink {
    val route = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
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
    var opening by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    // Debug builds without Firebase can't sign in; this lets them in anyway, and remembers it
    // so the welcome isn't shown on every start. A build with Firebase ignores it.
    var skippedNow by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val skipped = skippedNow || (com.loanly.app.BuildConfig.DEBUG && skippedBefore && !account.accountsAvailable)
    var signInStep by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val stage = when {
        opening -> 0
        user == null && !skipped -> if (signInStep) 2 else 1
        else -> 3
    }
    androidx.compose.animation.AnimatedContent(
        stage,
        transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(380)) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(240)))
        },
        label = "gate",
    ) { s ->
        when (s) {
            0 -> com.loanly.app.ui.screens.OpeningAnimation { opening = false }
            1 -> com.loanly.app.ui.screens.WelcomeScreen { signInStep = true }
            2 -> {
                androidx.activity.compose.BackHandler { signInStep = false }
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
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ -> dest.route?.let(Metrics::screen) }
        nav.addOnDestinationChangedListener(listener)
        onDispose { nav.removeOnDestinationChangedListener(listener) }
    }

    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val useRail = widthClass() != WidthClass.COMPACT || isShortWindow()
    val startInset = WindowInsets.safeDrawing.asPaddingValues().calculateStartPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val barHeight = when {
        currentTab == null -> 0.dp
        useRail -> navInset + 8.dp
        else -> com.loanly.app.ui.components.NavBarHeight + 12.dp + 16.dp + navInset
    }
    val railPadding = if (currentTab != null && useRail) startInset + com.loanly.app.ui.components.NavRailWidth + 16.dp else 0.dp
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

private val tabRoutes = setOf(Routes.DASHBOARD, Routes.LOANS, Routes.CARDS, Routes.CASHFLOW, Routes.PLAN)

@Composable
private fun LoanlyNavHost(nav: NavHostController, vm: MainViewModel, account: AccountViewModel, modifier: Modifier) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val scan by vm.scanState.collectAsStateWithLifecycle()
    val settings by account.settings.collectAsStateWithLifecycle()
    val user by account.user.collectAsStateWithLifecycle()
    val cards by vm.cards.collectAsStateWithLifecycle()
    // Spending history is worked out off the main thread whenever new bank messages land.
    val spendReport by produceState<com.loanly.app.domain.SpendReport?>(null, messages, settings.learnedGroups) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val learned = com.loanly.app.domain.SpendIntel.parseLearned(settings.learnedGroups)
            com.loanly.app.domain.SpendIntel.report(messages, java.time.LocalDate.now(), learned = learned)
        }
    }
    // Which EMIs are about to bounce, from the balances in bank messages.
    val guard by produceState<com.loanly.app.domain.BounceGuardReport?>(null, summary, messages, settings.loanAccounts) {
        val s = summary ?: return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            com.loanly.app.domain.BounceGuard.report(s, messages, java.time.LocalDate.now(), settings.loanAccounts)
        }
    }
    // Budgets against this month's spends, plus suggestions for groups without one.
    val budgets = remember(spendReport, settings.budgets, summary) {
        spendReport?.let { com.loanly.app.domain.Budgets.report(it, settings.budgets, summary?.expenses.orEmpty()) }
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
            NudgeAction.AddCard -> nav.navigate(Routes.cardEdit())
        }
    }

    // Tabs swap with a soft zoom; detail screens slide in from the side and back out.
    val zoom = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
    NavHost(
        navController = nav,
        startDestination = Routes.DASHBOARD,
        modifier = modifier,
        enterTransition = {
            if (targetState.destination.route in tabRoutes && initialState.destination.route in tabRoutes) {
                fadeIn(tween(220)) + scaleIn(zoom, initialScale = 0.96f)
            } else {
                fadeIn(tween(220)) + slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 3 }
            }
        },
        exitTransition = { fadeOut(tween(120)) },
        popEnterTransition = { fadeIn(tween(220)) + scaleIn(zoom, initialScale = 0.97f) },
        popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 3 } },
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
            )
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
            )
        }
        composable(Routes.CARD_SCAN) {
            CardScanScreen(
                onBack = { nav.popBackStack() },
                onFound = { found ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(SCAN_RESULT, encodeScan(found))
                    nav.popBackStack()
                },
            )
        }
        composable(Routes.CARD_EDIT, arguments = listOf(idArg)) { entry ->
            val id = entry.arguments?.getLong("id") ?: -1L
            val o = cards
            if (o == null && id >= 0) {
                LoadingBox(androidx.compose.foundation.layout.PaddingValues())
            } else {
                val scan by entry.savedStateHandle.getStateFlow<String?>(SCAN_RESULT, null).collectAsStateWithLifecycle()
                CardEditScreen(
                    existing = o?.cards?.firstOrNull { it.card.id == id }?.card,
                    onScan = { nav.navigate(Routes.CARD_SCAN) },
                    scanned = scan?.let(::decodeScan),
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
            )
        }
        composable(Routes.PLAN) {
            PlanScreen(summary = summary, onOpenLoan = { nav.navigate(Routes.loanDetail(it)) }, onNudge = onNudge)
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
            )
        }
        composable(Routes.BOUNCE_GUARD) {
            BounceGuardScreen(
                report = guard,
                summary = summary,
                onBack = { nav.popBackStack() },
                onOpenLoan = { nav.navigate(Routes.loanDetail(it)) },
                onChoose = account::setLoanAccount,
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
                ExpenseEditScreen(
                    existing = existing,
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

private fun encodeScan(s: com.loanly.app.scan.ScannedCard) =
    listOf(s.last4, s.network.name, s.issuer.orEmpty(), s.name.orEmpty()).joinToString("\u0001")

private fun decodeScan(v: String): com.loanly.app.scan.ScannedCard? {
    val p = v.split('\u0001')
    if (p.size != 4) return null
    return com.loanly.app.scan.ScannedCard(
        last4 = p[0], network = runCatching { com.loanly.app.data.CardNetwork.valueOf(p[1]) }.getOrDefault(com.loanly.app.data.CardNetwork.OTHER),
        issuer = p[2].ifBlank { null }, name = p[3].ifBlank { null },
    )
}
