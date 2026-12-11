package com.loanly.app.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.loanly.app.domain.LoanMath
import com.loanly.app.domain.Schedule
import java.time.LocalDate
import kotlin.math.abs

class Converters {
    @TypeConverter
    fun fromDate(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun toDate(epochDay: Long?): LocalDate? = epochDay?.let(LocalDate::ofEpochDay)
}

@Database(
    entities = [
        Loan::class, Expense::class, Income::class, LoanPayment::class, DetectedMessage::class,
        CreditCard::class, CardBill::class, CardPayment::class, LentMoney::class,
    ],
    version = 5,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 2, to = 3, spec = LoanlyDatabase.DropOutstandingOverride::class),
        // v4: credit cards, their entered bills and payments.
        AutoMigration(from = 3, to = 4),
        // v5: money lent, card fee terms, and the gold pledged against a gold loan.
        AutoMigration(from = 4, to = 5),
    ],
)
@TypeConverters(Converters::class)
abstract class LoanlyDatabase : RoomDatabase() {
    abstract fun loanDao(): LoanDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun incomeDao(): IncomeDao
    abstract fun paymentDao(): PaymentDao
    abstract fun messageDao(): MessageDao
    abstract fun cardDao(): CardDao
    abstract fun lentDao(): LentDao

    /** v3: the entered balance became a balance-correction payment, so the column went unused. */
    @DeleteColumn(tableName = "loans", columnName = "outstandingOverride")
    class DropOutstandingOverride : AutoMigrationSpec

    companion object {
        fun build(context: Context): LoanlyDatabase =
            Room.databaseBuilder(context, LoanlyDatabase::class.java, "loanly.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /**
         * Adds EMI ticks and detected messages. Every EMI that version 1 assumed paid is ticked
         * as [PaymentSource.AUTO], and an entered outstanding becomes a balance correction, so
         * existing loans show the same numbers after the upgrade.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `loans` ADD COLUMN `accountTail` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `loan_payments` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`loanId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `instalment` INTEGER, `paidOn` INTEGER NOT NULL, " +
                        "`amount` REAL, `source` TEXT NOT NULL, `note` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_loan_payments_loanId` ON `loan_payments` (`loanId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `detected_messages` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`source` TEXT NOT NULL, `sender` TEXT NOT NULL, `body` TEXT NOT NULL, `receivedAt` INTEGER NOT NULL, " +
                        "`kind` TEXT NOT NULL, `amount` REAL, `lender` TEXT, `accountTail` TEXT, `dueDate` INTEGER, " +
                        "`balance` REAL, `rate` REAL, `merchant` TEXT, `category` TEXT, `autoDebit` INTEGER NOT NULL, " +
                        "`loanId` INTEGER, `instalment` INTEGER, `paymentId` INTEGER, `appliedAction` TEXT, " +
                        "`state` TEXT NOT NULL, `note` TEXT NOT NULL, `fingerprint` TEXT NOT NULL)",
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_detected_messages_fingerprint` ON `detected_messages` (`fingerprint`)",
                )

                val today = LocalDate.now()
                db.query("SELECT id, principal, annualRate, emi, tenureMonths, startDate, dueDay, outstandingOverride FROM loans").use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val principal = c.getDouble(1)
                        val rate = c.getDouble(2)
                        val emi = c.getDouble(3)
                        val tenure = c.getInt(4)
                        val dueDay = c.getInt(6)
                        val first = Schedule.firstDueDate(LocalDate.ofEpochDay(c.getLong(5)), dueDay)
                        val paid = Schedule.countDuesBefore(first, dueDay, 1, today, tenure)
                        for (k in 1..paid) {
                            val due = Schedule.dueDateAt(first, dueDay, (k - 1).toLong())
                            db.execSQL(
                                "INSERT INTO loan_payments (loanId, kind, instalment, paidOn, amount, source, note) " +
                                    "VALUES (?, 'EMI', ?, ?, NULL, 'AUTO', '')",
                                arrayOf<Any>(id, k, due.toEpochDay()),
                            )
                        }
                        if (!c.isNull(7)) {
                            val delta = LoanMath.balanceAfter(principal, rate, emi, paid) - c.getDouble(7)
                            if (abs(delta) >= 1) {
                                db.execSQL(
                                    "INSERT INTO loan_payments (loanId, kind, instalment, paidOn, amount, source, note) " +
                                        "VALUES (?, 'CORRECTION', NULL, ?, ?, 'MANUAL', 'Balance you entered')",
                                    arrayOf<Any>(id, today.toEpochDay(), delta),
                                )
                            }
                        }
                    }
                }
                db.execSQL("UPDATE loans SET outstandingOverride = NULL")
            }
        }
    }
}
