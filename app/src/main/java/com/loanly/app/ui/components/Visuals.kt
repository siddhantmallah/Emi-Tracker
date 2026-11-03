package com.loanly.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.loanly.app.data.ExpenseCategory
import com.loanly.app.data.ExpenseKind
import com.loanly.app.data.IncomeType
import com.loanly.app.data.LoanType
import com.loanly.app.domain.Severity
import com.loanly.app.ui.theme.FlowColors
import com.loanly.app.ui.theme.Semantic

val LoanType.icon: ImageVector
    @Composable get() = when (this) {
        LoanType.HOME -> Lucide.House
        LoanType.CAR -> Lucide.Car
        LoanType.PERSONAL -> Lucide.User
        LoanType.EDUCATION -> Lucide.GraduationCap
        LoanType.CREDIT_CARD -> Lucide.CreditCard
        LoanType.GOLD -> Lucide.Gem
        LoanType.BUSINESS -> Lucide.Building2
        LoanType.CONSUMER -> Lucide.Smartphone
        LoanType.OTHER -> Lucide.Landmark
    }

val ExpenseCategory.icon: ImageVector
    @Composable get() = when (this) {
        ExpenseCategory.RENT -> Lucide.Building
        ExpenseCategory.GROCERIES -> Lucide.ShoppingBasket
        ExpenseCategory.UTILITIES -> Lucide.Zap
        ExpenseCategory.MOBILE_INTERNET -> Lucide.Wifi
        ExpenseCategory.TRANSPORT -> Lucide.Fuel
        ExpenseCategory.INSURANCE -> Lucide.Shield
        ExpenseCategory.EDUCATION -> Lucide.GraduationCap
        ExpenseCategory.HEALTH -> Lucide.HeartPulse
        ExpenseCategory.HOUSEHOLD -> Lucide.SprayCan
        ExpenseCategory.FAMILY -> Lucide.Users
        ExpenseCategory.SUBSCRIPTIONS -> Lucide.Tv
        ExpenseCategory.DINING -> Lucide.Utensils
        ExpenseCategory.ENTERTAINMENT -> Lucide.Clapperboard
        ExpenseCategory.SHOPPING -> Lucide.ShoppingBag
        ExpenseCategory.PERSONAL_CARE -> Lucide.Dumbbell
        ExpenseCategory.TRAVEL -> Lucide.Plane
        ExpenseCategory.INVESTMENT -> Lucide.PiggyBank
        ExpenseCategory.OTHER -> Lucide.Shapes
    }

val IncomeType.icon: ImageVector
    @Composable get() = when (this) {
        IncomeType.SALARY -> Lucide.Briefcase
        IncomeType.BUSINESS -> Lucide.Store
        IncomeType.FREELANCE -> Lucide.Laptop
        IncomeType.RENTAL -> Lucide.Building
        IncomeType.INTEREST -> Lucide.Percent
        IncomeType.OTHER -> Lucide.Banknote
    }

val ExpenseKind.color: Color
    get() = when (this) {
        ExpenseKind.NEED -> FlowColors.Needs
        ExpenseKind.WANT -> FlowColors.Wants
        ExpenseKind.SAVING -> FlowColors.Savings
    }

val Severity.color: Color
    get() = when (this) {
        Severity.CRITICAL -> Semantic.Bad
        Severity.WARNING -> Semantic.Warn
        Severity.OPPORTUNITY -> Semantic.Info
        Severity.GOOD -> Semantic.Good
    }

val Severity.icon: ImageVector
    @Composable get() = when (this) {
        Severity.CRITICAL -> Lucide.CircleAlert
        Severity.WARNING -> Lucide.TriangleAlert
        Severity.OPPORTUNITY -> Lucide.Lightbulb
        Severity.GOOD -> Lucide.CircleCheck
    }

/** Colour for a 0–100 score. */
fun scoreColor(score: Int): Color = when {
    score >= 80 -> Semantic.Good
    score >= 65 -> Color(0xFF0E9F80)
    score >= 45 -> Semantic.Warn
    else -> Semantic.Bad
}

/** Colour for an EMI-to-income ratio. */
fun dtiColor(ratio: Double): Color = when {
    ratio <= 0.3 -> Semantic.Good
    ratio <= 0.4 -> Semantic.Info
    ratio <= 0.5 -> Semantic.Warn
    else -> Semantic.Bad
}
