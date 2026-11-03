package com.loanly.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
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
import com.loanly.app.ui.components.GlassBackdrop
import com.loanly.app.ui.components.LoadingBox
import com.loanly.app.ui.components.LocalBottomBarPadding
import com.loanly.app.ui.components.Lucide
import com.loanly.app.ui.components.glassHazeStyle
import com.loanly.app.ui.screens.CalculatorScreen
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
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource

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

    fun loanDetail(id: Long) = "loan/$id"
    fun loanEdit(id: Long? = null) = if (id == null) "loan-edit" else "loan-edit?id=$id"
    fun expenseEdit(id: Long? = null) = if (id == null) "expense-edit" else "expense-edit?id=$id"
    fun incomeEdit(id: Long? = null) = if (id == null) "income-edit" else "income-edit?id=$id"
}

private enum class TopTab(val route: String, val label: String) {
    HOME(Routes.DASHBOARD, "Home"),
    LOANS(Routes.LOANS, "Loans"),
    CASHFLOW(Routes.CASHFLOW, "Cash flow"),
    PLAN(Routes.PLAN, "Plan");

    val icon: ImageVector
        @Composable get() = when (this) {
            HOME -> Lucide.House
            LOANS -> Lucide.Landmark
            CASHFLOW -> Lucide.Wallet
            PLAN -> Lucide.Target
        }
}

@Composable
fun LoanlyRoot() {
    val nav = rememberNavController()
    val vm: MainViewModel = viewModel(factory = MainViewModel.Factory)
    val account: AccountViewModel = viewModel(factory = AccountViewModel.Factory)
    val backStack by nav.currentBackStackEntryAsState()
    val currentTab = TopTab.entries.firstOrNull { it.route == backStack?.destination?.route }
    val haze = remember { HazeState() }

    RequestNotificationPermission()
    // Each time the app comes to the foreground: read new SMS, notice permission changes made
    // in system settings, and pick up data another phone saved to the account.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        vm.refreshAccess()
        vm.scanMessages()
        account.onAppStart()
    }

    val barHeight = if (currentTab != null) 80.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().hazeSource(haze)) {
            GlassBackdrop()
            CompositionLocalProvider(
                LocalBottomBarPadding provides barHeight,
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
            ) {
                LoanlyNavHost(nav, vm, account, Modifier.fillMaxSize())
            }
        }
        if (currentTab != null) {
            NavigationBar(
                modifier = Modifier.align(Alignment.BottomCenter).hazeBlur(HazeInput.Sources(haze), glassHazeStyle()),
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
            ) {
                TopTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == currentTab,
                        onClick = { nav.navigateToTab(tab.route) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LoanlyNavHost(nav: NavHostController, vm: MainViewModel, account: AccountViewModel, modifier: Modifier) {
    val summary by vm.summary.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val scan by vm.scanState.collectAsStateWithLifecycle()
    val settings by account.settings.collectAsStateWithLifecycle()
    val idArg = navArgument("id") {
        type = NavType.LongType
        defaultValue = -1L
    }

    // Screens are see-through (glass), so the old one fades out before the new one fades in.
    NavHost(
        navController = nav,
        startDestination = Routes.DASHBOARD,
        modifier = modifier,
        enterTransition = { fadeIn(tween(durationMillis = 180, delayMillis = 90)) },
        exitTransition = { fadeOut(tween(durationMillis = 90)) },
        popEnterTransition = { fadeIn(tween(durationMillis = 180, delayMillis = 90)) },
        popExitTransition = { fadeOut(tween(durationMillis = 90)) },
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
                onTickDue = { d -> d.instalment?.let { vm.setEmiPaid(d.refId, it, true) } },
                autoTracking = scan.smsAccess || scan.emailAccess,
                messages = messages,
                onLoadSample = vm::loadSampleData,
            )
        }
        composable(Routes.LOANS) {
            LoansScreen(
                summary = summary,
                onAdd = { nav.navigate(Routes.loanEdit()) },
                onOpen = { nav.navigate(Routes.loanDetail(it)) },
            )
        }
        composable(Routes.CASHFLOW) {
            CashFlowScreen(
                summary = summary,
                onAddExpense = { nav.navigate(Routes.expenseEdit()) },
                onEditExpense = { nav.navigate(Routes.expenseEdit(it)) },
                onAddIncome = { nav.navigate(Routes.incomeEdit()) },
                onEditIncome = { nav.navigate(Routes.incomeEdit(it)) },
            )
        }
        composable(Routes.PLAN) {
            PlanScreen(summary = summary, onOpenLoan = { nav.navigate(Routes.loanDetail(it)) })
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
