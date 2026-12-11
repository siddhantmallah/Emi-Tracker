package com.loanly.app.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate

enum class LoanType(val label: String) {
    HOME("Home loan"),
    CAR("Car / vehicle loan"),
    PERSONAL("Personal loan"),
    EDUCATION("Education loan"),
    CREDIT_CARD("Credit card EMI"),
    GOLD("Gold loan"),
    BUSINESS("Business loan"),
    CONSUMER("Consumer durable EMI"),
    OTHER("Other loan"),
}

/** How an expense is treated by the 50/30/20 budget rule. */
enum class ExpenseKind(val label: String, val description: String) {
    NEED("Need", "Essential: rent, bills, groceries"),
    WANT("Want", "Lifestyle: can be trimmed"),
    SAVING("Saving", "SIP, RD or investments"),
}

enum class ExpenseCategory(val label: String, val defaultKind: ExpenseKind) {
    RENT("Rent / housing", ExpenseKind.NEED),
    GROCERIES("Groceries", ExpenseKind.NEED),
    UTILITIES("Electricity, water & gas", ExpenseKind.NEED),
    MOBILE_INTERNET("Mobile & internet", ExpenseKind.NEED),
    TRANSPORT("Fuel & transport", ExpenseKind.NEED),
    INSURANCE("Insurance premium", ExpenseKind.NEED),
    EDUCATION("School / education fees", ExpenseKind.NEED),
    HEALTH("Health & medicines", ExpenseKind.NEED),
    HOUSEHOLD("Household help & upkeep", ExpenseKind.NEED),
    FAMILY("Family support", ExpenseKind.NEED),
    SUBSCRIPTIONS("Subscriptions & OTT", ExpenseKind.WANT),
    DINING("Dining & food delivery", ExpenseKind.WANT),
    ENTERTAINMENT("Entertainment & outings", ExpenseKind.WANT),
    SHOPPING("Shopping", ExpenseKind.WANT),
    PERSONAL_CARE("Gym & personal care", ExpenseKind.WANT),
    TRAVEL("Travel", ExpenseKind.WANT),
    INVESTMENT("SIP / investments", ExpenseKind.SAVING),
    OTHER("Other", ExpenseKind.WANT),
}

enum class Frequency(val label: String, val months: Int) {
    MONTHLY("Monthly", 1),
    QUARTERLY("Quarterly", 3),
    HALF_YEARLY("Half-yearly", 6),
    YEARLY("Yearly", 12),
}

enum class IncomeType(val label: String) {
    SALARY("Salary"),
    BUSINESS("Business"),
    FREELANCE("Freelance"),
    RENTAL("Rental"),
    INTEREST("Interest / dividends"),
    OTHER("Other"),
}

/**
 * A loan repaid through EMIs.
 *
 * [startDate] is the loan start / first EMI date; the first EMI falls on [dueDay] on or after it.
 * The balance comes from the [LoanPayment]s recorded against the loan. [accountTail] (last
 * digits of the loan account) helps match lender messages to this loan.
 */
@Entity(tableName = "loans")
data class Loan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lender: String = "",
    val type: LoanType = LoanType.PERSONAL,
    val principal: Double,
    val annualRate: Double,
    val emi: Double,
    val tenureMonths: Int,
    val startDate: LocalDate,
    val dueDay: Int,
    val notes: String = "",
    @ColumnInfo(defaultValue = "") val accountTail: String = "",
    /** Gold loans: the weight pledged, in grams. */
    val goldGrams: Double? = null,
    /** Gold loans: the purity pledged, in karats (22 for most jewellery). */
    val goldKarat: Int? = null,
)

enum class PaymentKind(val label: String) {
    EMI("EMI"),
    PREPAYMENT("Prepayment"),
    /** Signed balance fix: positive lowers the balance, negative raises it (charges, penalties). */
    CORRECTION("Balance correction"),
}

enum class PaymentSource(val label: String) {
    /** Assumed paid because the due date passed before the loan was tracked. */
    AUTO("Assumed paid"),
    MANUAL("Ticked by you"),
    SMS("Confirmed by SMS"),
    EMAIL("Confirmed by email"),
}

/**
 * A payment against a loan. EMI ticks carry their 1-based [instalment] number; a null [amount]
 * means "the loan's regular EMI", so fixing a mistyped EMI fixes every tick. When the lender
 * really changes the EMI, existing ticks are frozen at the old amount first.
 */
@Entity(tableName = "loan_payments", indices = [Index("loanId")])
data class LoanPayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val loanId: Long,
    val kind: PaymentKind = PaymentKind.EMI,
    val instalment: Int? = null,
    val paidOn: LocalDate,
    val amount: Double? = null,
    val source: PaymentSource = PaymentSource.MANUAL,
    val note: String = "",
)

/** A recurring expense. [tenureMonths] null means it is ongoing with no end date. */
@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: ExpenseCategory,
    val kind: ExpenseKind = category.defaultKind,
    val amount: Double,
    val frequency: Frequency = Frequency.MONTHLY,
    val dueDay: Int,
    val startDate: LocalDate,
    val tenureMonths: Int? = null,
    val autoDebit: Boolean = false,
    val notes: String = "",
)

@Entity(tableName = "incomes")
data class Income(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val type: IncomeType = IncomeType.SALARY,
    val amount: Double,
    val creditDay: Int = 1,
    val notes: String = "",
)

enum class MessageSource(val label: String) {
    SMS("SMS"),
    EMAIL("Email"),
}

enum class MessageKind(val label: String, val loanRelated: Boolean = true) {
    EMI_PAID("EMI paid"),
    EMI_DUE("EMI due"),
    EMI_MISSED("EMI bounced / overdue"),
    LOAN_BALANCE("Loan balance"),
    RATE_CHANGE("Rate change"),
    LOAN_DISBURSED("Loan disbursed"),
    LOAN_CLOSED("Loan closed"),
    LOAN_CHARGE("Penalty / charges"),
    CARD_BILL("Bill due", loanRelated = false),
    /** The card issuer confirming a bill payment. */
    CARD_PAYMENT("Card payment", loanRelated = false),
    LOAN_OFFER("Loan offer"),
    SPEND("Spend", loanRelated = false),
    /** Money in, or between own accounts: kept only for the balance it shows. */
    BALANCE("Balance update", loanRelated = false),
    /** An autopay, e-mandate or standing instruction set up, cancelled, or about to charge. */
    MANDATE("Autopay", loanRelated = false),
}

enum class ReviewState {
    /** Needs the user's decision. */
    NEW,
    /** Changed a loan (automatically or by the user); can be undone. */
    APPLIED,
    /** Informational only, nothing to do. */
    INFO,
    DISMISSED,
}

/** What applying a message changed, so it can be undone. */
enum class AppliedAction { TICKED, CONFIRMED, UNTICKED, CORRECTED, PREPAID, LOAN_UPDATED }

/** A financial SMS or email that the app read and classified. */
@Entity(tableName = "detected_messages", indices = [Index(value = ["fingerprint"], unique = true)])
data class DetectedMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: MessageSource,
    val sender: String,
    val body: String,
    /** Epoch millis. */
    val receivedAt: Long,
    val kind: MessageKind,
    val amount: Double? = null,
    val lender: String? = null,
    val accountTail: String? = null,
    val dueDate: LocalDate? = null,
    /** Outstanding / total due quoted in the message. */
    val balance: Double? = null,
    val rate: Double? = null,
    val merchant: String? = null,
    val category: ExpenseCategory? = null,
    val autoDebit: Boolean = false,
    val loanId: Long? = null,
    val instalment: Int? = null,
    val paymentId: Long? = null,
    val appliedAction: AppliedAction? = null,
    /** The tick an [AppliedAction.UNTICKED] removed, so undo can put it back exactly. */
    val removedPayment: String? = null,
    val state: ReviewState = ReviewState.INFO,
    val note: String = "",
    val fingerprint: String,
)

enum class CardNetwork(val label: String) {
    VISA("Visa"),
    MASTERCARD("Mastercard"),
    RUPAY("RuPay"),
    AMEX("American Express"),
    DINERS("Diners Club"),
    OTHER("Other"),
}

/**
 * A credit card. Bills and payments come from the issuer's SMS (matched on [issuer] and [last4])
 * and from what the user enters. [design] is a card finish key, or empty for the issuer's own look.
 */
@Entity(tableName = "cards")
data class CreditCard(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val issuer: String,
    /** The card's own name, like "Regalia" or "Amazon Pay". */
    val name: String = "",
    val last4: String = "",
    val network: CardNetwork = CardNetwork.OTHER,
    val creditLimit: Double? = null,
    /** Day of the month the statement is generated, when known. */
    val statementDay: Int? = null,
    /** Day of the month the bill is due, when known. */
    val dueDay: Int? = null,
    val design: String = "",
    val notes: String = "",
    /** The yearly fee, when the user set it; null means the usual fee for the card, if known. */
    val annualFee: Double? = null,
    /** Spend in a card year that waives the fee; null means the card's usual threshold. */
    val feeWaiverSpend: Double? = null,
    /** Month (1-12) the annual fee is charged; the card year ends then. */
    val feeMonth: Int? = null,
)

/** A statement the user entered by hand. SMS statements are read from the messages instead. */
@Entity(tableName = "card_bills", indices = [Index("cardId")])
data class CardBill(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val dueDate: LocalDate,
    val totalDue: Double,
    val minDue: Double? = null,
    val statementDate: LocalDate? = null,
)

/** A payment towards a card the user recorded ("Mark paid", "Paid part"). */
@Entity(tableName = "card_payments", indices = [Index("cardId")])
data class CardPayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Long,
    val paidOn: LocalDate,
    val amount: Double,
    val note: String = "",
)

/**
 * Money the user lent to a friend or relative. [returned] grows as it comes back; the loan is
 * settled when it reaches [amount], or when the user lets the rest go ([closedOn] set).
 */
@Entity(tableName = "money_lent")
data class LentMoney(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val person: String,
    val amount: Double,
    val lentOn: LocalDate,
    /** When they said they'd pay it back, if they did. */
    val dueOn: LocalDate? = null,
    val returned: Double = 0.0,
    val closedOn: LocalDate? = null,
    val note: String = "",
) {
    val left: Double get() = (amount - returned).coerceAtLeast(0.0)
    val isOpen: Boolean get() = closedOn == null && left >= 1
}
