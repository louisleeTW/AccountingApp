package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.Currency
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetRepository
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.data.db.Account as AccountRow
import com.accountingapp.data.db.Category as CategoryRow
import com.accountingapp.data.db.Record as RecordRow

class SqlDelightAccountRepository(database: AccountingDatabase) : AccountRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Account? = queries.selectAccount(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<Account> = queries.selectAllAccounts().executeAsList().map { it.toDomain() }

    override fun save(account: Account) {
        queries.transaction {
            queries.insertAccountIfMissing(
                id = account.id,
                name = account.name,
                type = account.type.name,
                initial_balance = account.initialBalance,
                maturity_date = account.maturityDate?.toIsoText(),
                interest_rate = account.interestRate?.toString(),
                archived = account.archived.toLong(),
                currency = account.currency.name,
                minimum_balance = account.minimumBalance,
            )
            queries.updateAccount(
                id = account.id,
                name = account.name,
                type = account.type.name,
                initial_balance = account.initialBalance,
                maturity_date = account.maturityDate?.toIsoText(),
                interest_rate = account.interestRate?.toString(),
                archived = account.archived.toLong(),
                currency = account.currency.name,
                minimum_balance = account.minimumBalance,
            )
        }
    }

    private fun AccountRow.toDomain() = Account(
        id = id,
        name = name,
        type = AccountType.valueOf(type),
        initialBalance = initial_balance,
        maturityDate = maturity_date?.let(::parseIsoDate),
        interestRate = interest_rate?.let(InterestRate::parse),
        archived = archived != 0L,
        currency = Currency.valueOf(currency),
        minimumBalance = minimum_balance,
    )
}

class SqlDelightCategoryRepository(database: AccountingDatabase) : CategoryRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Category? = queries.selectCategory(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<Category> = queries.selectAllCategories().executeAsList().map { it.toDomain() }

    override fun save(category: Category) {
        queries.transaction {
            queries.insertCategoryIfMissing(
                id = category.id,
                type = category.type.name,
                name = category.name,
                enabled = category.enabled.toLong(),
                created_order = category.createdOrder,
            )
            queries.updateCategory(
                id = category.id,
                type = category.type.name,
                name = category.name,
                enabled = category.enabled.toLong(),
                created_order = category.createdOrder,
            )
        }
    }

    private fun CategoryRow.toDomain() = Category(
        id = id,
        type = CategoryType.valueOf(type),
        name = name,
        enabled = enabled != 0L,
        createdOrder = created_order,
    )
}

class SqlDelightTransactionRepository(database: AccountingDatabase) : TransactionRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Transaction? = queries.selectRecord(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<Transaction> = queries.selectAllRecords().executeAsList().map { it.toDomain() }

    override fun save(transaction: Transaction) {
        queries.transaction {
            queries.insertRecordIfMissing(
                id = transaction.id,
                type = transaction.type.name,
                date = transaction.date.toIsoText(),
                amount = transaction.amount,
                account_id = transaction.accountId,
                to_account_id = transaction.toAccountId,
                category_id = transaction.categoryId,
                note = transaction.note,
                created_order = transaction.createdOrder,
            )
            queries.updateRecord(
                id = transaction.id,
                type = transaction.type.name,
                date = transaction.date.toIsoText(),
                amount = transaction.amount,
                account_id = transaction.accountId,
                to_account_id = transaction.toAccountId,
                category_id = transaction.categoryId,
                note = transaction.note,
                created_order = transaction.createdOrder,
            )
        }
    }

    override fun delete(id: String) {
        queries.deleteRecord(id)
    }

    private fun RecordRow.toDomain() = Transaction(
        id = id,
        type = TransactionType.valueOf(type),
        date = parseIsoDate(date),
        amount = amount,
        accountId = account_id,
        toAccountId = to_account_id,
        categoryId = category_id,
        note = note,
        createdOrder = created_order,
    )
}

class SqlDelightBudgetRepository(database: AccountingDatabase) : BudgetRepository {
    private val queries = database.accountingQueries

    override fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting> =
        queries.selectBudgetsOf(target.kind.name, target.id).executeAsList().associate { row ->
            parseYearMonth(row.month) to settingOf(row.amount)
        }

    override fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>> =
        queries.selectBudgetsOfKind(kind.name).executeAsList()
            .groupBy { it.target_id }
            .mapValues { (_, rows) -> rows.associate { parseYearMonth(it.month) to settingOf(it.amount) } }

    private fun settingOf(amount: Long?): BudgetSetting = amount?.let { BudgetSetting.Amount(it) } ?: BudgetSetting.Unlimited

    override fun save(target: BudgetTarget, month: YearMonth, setting: BudgetSetting) {
        queries.saveBudget(
            kind = target.kind.name,
            target_id = target.id,
            month = month.toIsoText(),
            amount = (setting as? BudgetSetting.Amount)?.amount,
        )
    }
}

private fun Boolean.toLong(): Long = if (this) 1L else 0L

/** `2026-10-30`. Text order equals date order for years 1000 to 9999. */
private fun CalendarDate.toIsoText(): String =
    "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

private fun parseIsoDate(text: String): CalendarDate {
    val (year, month, day) = text.split('-').map(String::toInt)
    return CalendarDate(year, month, day)
}

/** `2026-10`. Text order equals month order for years 1000 to 9999. */
private fun YearMonth.toIsoText(): String = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}"

private fun parseYearMonth(text: String): YearMonth {
    val (year, month) = text.split('-').map(String::toInt)
    return YearMonth(year, month)
}
