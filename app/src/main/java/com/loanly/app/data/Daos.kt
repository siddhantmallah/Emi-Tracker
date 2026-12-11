package com.loanly.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans ORDER BY annualRate DESC, name")
    fun observeAll(): Flow<List<Loan>>

    @Query("SELECT * FROM loans")
    suspend fun getAll(): List<Loan>

    @Query("SELECT * FROM loans WHERE id = :id")
    suspend fun get(id: Long): Loan?

    @Upsert
    suspend fun upsert(loan: Loan): Long

    @Delete
    suspend fun delete(loan: Loan)

    @Query("DELETE FROM loans")
    suspend fun deleteAll()
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses ORDER BY amount DESC, name")
    fun observeAll(): Flow<List<Expense>>

    @Query("SELECT * FROM expenses")
    suspend fun getAll(): List<Expense>

    @Upsert
    suspend fun upsert(expense: Expense): Long

    @Delete
    suspend fun delete(expense: Expense)

    @Query("DELETE FROM expenses")
    suspend fun deleteAll()
}

@Dao
interface IncomeDao {
    @Query("SELECT * FROM incomes ORDER BY amount DESC, source")
    fun observeAll(): Flow<List<Income>>

    @Query("SELECT * FROM incomes")
    suspend fun getAll(): List<Income>

    @Upsert
    suspend fun upsert(income: Income): Long

    @Delete
    suspend fun delete(income: Income)

    @Query("DELETE FROM incomes")
    suspend fun deleteAll()
}

@Dao
interface PaymentDao {
    @Query("SELECT * FROM loan_payments ORDER BY paidOn, id")
    fun observeAll(): Flow<List<LoanPayment>>

    @Query("SELECT * FROM loan_payments")
    suspend fun getAll(): List<LoanPayment>

    @Query("SELECT * FROM loan_payments WHERE loanId = :loanId")
    suspend fun forLoan(loanId: Long): List<LoanPayment>

    @Query("SELECT * FROM loan_payments WHERE id = :id")
    suspend fun get(id: Long): LoanPayment?

    @Insert
    suspend fun insert(payment: LoanPayment): Long

    @Insert
    suspend fun insertAll(payments: List<LoanPayment>)

    @Update
    suspend fun update(payment: LoanPayment)

    @Query("DELETE FROM loan_payments WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId AND kind = 'EMI' AND instalment = :instalment")
    suspend fun deleteTick(loanId: Long, instalment: Int)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId AND kind = 'EMI' AND instalment > :tenure")
    suspend fun deleteTicksAfter(loanId: Long, tenure: Int)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId AND kind = 'EMI' AND source = 'AUTO'")
    suspend fun deleteAssumedTicks(loanId: Long)

    @Query("UPDATE loan_payments SET amount = :emi WHERE loanId = :loanId AND kind = 'EMI' AND amount IS NULL")
    suspend fun freezeTickAmounts(loanId: Long, emi: Double)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId")
    suspend fun deleteForLoan(loanId: Long)

    @Query("DELETE FROM loan_payments")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM detected_messages WHERE state != 'DISMISSED' ORDER BY receivedAt DESC")
    fun observeVisible(): Flow<List<DetectedMessage>>

    @Query("SELECT COUNT(*) FROM detected_messages WHERE kind = 'LOAN_OFFER'")
    fun observeOfferCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: DetectedMessage): Long

    @Update
    suspend fun update(message: DetectedMessage)

    @Query("SELECT * FROM detected_messages WHERE id = :id")
    suspend fun get(id: Long): DetectedMessage?

    @Query("SELECT * FROM detected_messages WHERE kind = 'SPEND' AND merchant IS NULL")
    suspend fun spendsWithoutMerchant(): List<DetectedMessage>

    @Query("SELECT * FROM detected_messages WHERE state = 'APPLIED' ORDER BY receivedAt DESC")
    suspend fun applied(): List<DetectedMessage>

    @Query("SELECT COUNT(*) > 0 FROM detected_messages WHERE fingerprint IN (:fingerprints)")
    suspend fun anyExists(fingerprints: List<String>): Boolean

    @Query("SELECT * FROM detected_messages")
    suspend fun allMessages(): List<DetectedMessage>

    /** SMS rows a re-read may forget: everything except what the user applied or dismissed by hand. */
    @Query(
        "SELECT * FROM detected_messages WHERE source = 'SMS' AND state != 'DISMISSED' " +
            "AND (appliedAction IS NULL OR appliedAction IN ('TICKED', 'CONFIRMED', 'UNTICKED')) ORDER BY receivedAt DESC",
    )
    suspend fun forgettableSms(): List<DetectedMessage>

    @Query("DELETE FROM detected_messages WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query(
        "UPDATE detected_messages SET loanId = NULL, paymentId = NULL, appliedAction = NULL, removedPayment = NULL, " +
            "state = CASE WHEN state IN ('APPLIED', 'NEW') THEN 'INFO' ELSE state END, note = 'Loan deleted' WHERE loanId = :loanId",
    )
    suspend fun unlinkLoan(loanId: Long)

    @Query("DELETE FROM detected_messages")
    suspend fun deleteAll()
}

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY issuer, name, last4")
    fun observeCards(): Flow<List<CreditCard>>

    @Query("SELECT * FROM card_bills ORDER BY dueDate")
    fun observeBills(): Flow<List<CardBill>>

    @Query("SELECT * FROM card_payments ORDER BY paidOn, id")
    fun observePayments(): Flow<List<CardPayment>>

    @Query("SELECT * FROM cards")
    suspend fun getCards(): List<CreditCard>

    @Query("SELECT * FROM card_bills")
    suspend fun getBills(): List<CardBill>

    @Query("SELECT * FROM card_payments")
    suspend fun getPayments(): List<CardPayment>

    @Upsert
    suspend fun upsert(card: CreditCard): Long

    @Upsert
    suspend fun upsertBill(bill: CardBill): Long

    @Insert
    suspend fun insertPayment(payment: CardPayment): Long

    @Query("DELETE FROM card_payments WHERE id = :id")
    suspend fun deletePayment(id: Long)

    @Query("DELETE FROM card_bills WHERE id = :id")
    suspend fun deleteBill(id: Long)

    @Query("DELETE FROM cards WHERE id = :id")
    suspend fun deleteCard(id: Long)

    @Query("DELETE FROM card_bills WHERE cardId = :cardId")
    suspend fun deleteBillsFor(cardId: Long)

    @Query("DELETE FROM card_payments WHERE cardId = :cardId")
    suspend fun deletePaymentsFor(cardId: Long)

    @Query("DELETE FROM cards")
    suspend fun deleteAllCards()

    @Query("DELETE FROM card_bills")
    suspend fun deleteAllBills()

    @Query("DELETE FROM card_payments")
    suspend fun deleteAllPayments()
}

@Dao
interface LentDao {
    @Query("SELECT * FROM money_lent ORDER BY lentOn DESC, id DESC")
    fun observe(): Flow<List<LentMoney>>

    @Query("SELECT * FROM money_lent")
    suspend fun getAll(): List<LentMoney>

    @Upsert
    suspend fun upsert(lent: LentMoney): Long

    @Query("DELETE FROM money_lent WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM money_lent")
    suspend fun deleteAll()
}
