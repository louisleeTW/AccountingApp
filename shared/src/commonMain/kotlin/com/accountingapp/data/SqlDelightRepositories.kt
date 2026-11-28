package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.isoText
import com.accountingapp.domain.account.InterestRate
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetRepository
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationRepository
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationTarget
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreRepository
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.ItemsNotRead
import com.accountingapp.domain.transaction.LineItem
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.data.db.Account as AccountRow
import com.accountingapp.data.db.Card as CardRow
import com.accountingapp.data.db.Card_payment as CardPaymentRow
import com.accountingapp.data.db.Category as CategoryRow
import com.accountingapp.data.db.Line_item as LineItemRow
import com.accountingapp.data.db.Points_record as PointsRecordRow
import com.accountingapp.data.db.Record as RecordRow
import com.accountingapp.data.db.Reconciliation as ReconciliationRow
import com.accountingapp.data.db.Recurring_rule as RecurringRuleRow
import com.accountingapp.data.db.Store as StoreRow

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
                maturity_date = account.maturityDate?.isoText(),
                interest_rate = account.interestRate?.toString(),
                archived = account.archived.toLong(),
                currency = account.currency.name,
                minimum_balance = account.minimumBalance,
                initial_rate = account.initialRate?.micros,
                points_unit = account.pointsUnit,
                initial_points = account.initialPoints,
            )
            queries.updateAccount(
                id = account.id,
                name = account.name,
                type = account.type.name,
                initial_balance = account.initialBalance,
                maturity_date = account.maturityDate?.isoText(),
                interest_rate = account.interestRate?.toString(),
                archived = account.archived.toLong(),
                currency = account.currency.name,
                minimum_balance = account.minimumBalance,
                initial_rate = account.initialRate?.micros,
                points_unit = account.pointsUnit,
                initial_points = account.initialPoints,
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
        initialRate = initial_rate?.let(ExchangeRate::ofMicros),
        pointsUnit = points_unit,
        initialPoints = initial_points,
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
                fixed = category.fixed.toLong(),
            )
            queries.updateCategory(
                id = category.id,
                type = category.type.name,
                name = category.name,
                enabled = category.enabled.toLong(),
                created_order = category.createdOrder,
                fixed = category.fixed.toLong(),
            )
        }
    }

    private fun CategoryRow.toDomain() = Category(
        id = id,
        type = CategoryType.valueOf(type),
        name = name,
        enabled = enabled != 0L,
        createdOrder = created_order,
        fixed = fixed != 0L,
    )
}

class SqlDelightTransactionRepository(database: AccountingDatabase) : TransactionRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Transaction? =
        queries.selectRecord(id).executeAsOneOrNull()?.toDomain(queries.selectLineItemsOf(id).executeAsList().map { it.toDomain() })

    override fun getAll(): List<Transaction> = queries.selectAllRecords().executeAsList().map { it.toDomain(ItemsNotRead) }

    override fun getAllWithItems(): List<Transaction> {
        val itemsByRecord = queries.selectAllLineItems().executeAsList().groupBy({ it.record_id }, { it.toDomain() })
        return queries.selectAllRecords().executeAsList().map { it.toDomain(itemsByRecord[it.id].orEmpty()) }
    }

    /**
     * The record and its line items are written together: the items of an earlier save are replaced. A record that
     * [getAll] gave has no items to write, so the stored items stay.
     */
    override fun save(transaction: Transaction) {
        queries.transaction {
            queries.insertRecordIfMissing(
                id = transaction.id,
                type = transaction.type.name,
                date = transaction.date.isoText(),
                amount = transaction.amount,
                account_id = transaction.accountId,
                to_account_id = transaction.toAccountId,
                category_id = transaction.categoryId,
                note = transaction.note,
                created_order = transaction.createdOrder,
                recurring = transaction.recurring.toLong(),
                rate = transaction.rate?.micros,
                amount_in = transaction.amountIn,
                saved_at = transaction.savedAt,
                store_id = transaction.storeId,
                receipt_discount = transaction.receiptDiscount,
                card_id = transaction.cardId,
                consumption_currency = transaction.consumptionCurrency.name.takeIf { transaction.cardId != null },
                twd_amount = transaction.twdAmount,
                reward = transaction.reward,
                reward_manual = transaction.rewardManual.toLong(),
                reward_for_id = transaction.rewardForId,
                fee = transaction.fee,
            )
            queries.updateRecord(
                id = transaction.id,
                type = transaction.type.name,
                date = transaction.date.isoText(),
                amount = transaction.amount,
                account_id = transaction.accountId,
                to_account_id = transaction.toAccountId,
                category_id = transaction.categoryId,
                note = transaction.note,
                created_order = transaction.createdOrder,
                recurring = transaction.recurring.toLong(),
                rate = transaction.rate?.micros,
                amount_in = transaction.amountIn,
                saved_at = transaction.savedAt,
                store_id = transaction.storeId,
                receipt_discount = transaction.receiptDiscount,
                card_id = transaction.cardId,
                consumption_currency = transaction.consumptionCurrency.name.takeIf { transaction.cardId != null },
                twd_amount = transaction.twdAmount,
                reward = transaction.reward,
                reward_manual = transaction.rewardManual.toLong(),
                reward_for_id = transaction.rewardForId,
                fee = transaction.fee,
            )
            if (transaction.lineItems !== ItemsNotRead) {
                queries.deleteLineItemsOf(transaction.id)
                transaction.lineItems.forEachIndexed { position, item ->
                    queries.insertLineItem(
                        record_id = transaction.id,
                        position = position.toLong(),
                        name = item.name,
                        unit_price = item.unitPrice,
                        quantity = item.quantity.toLong(),
                        discount = item.discount,
                    )
                }
            }
        }
    }

    override fun delete(id: String) {
        queries.transaction {
            queries.deleteLineItemsOf(id)
            queries.deleteRecord(id)
        }
    }

    private fun RecordRow.toDomain(lineItems: List<LineItem>) = Transaction(
        id = id,
        type = TransactionType.valueOf(type),
        date = parseIsoDate(date),
        amount = amount,
        accountId = account_id,
        toAccountId = to_account_id,
        categoryId = category_id,
        note = note,
        createdOrder = created_order,
        recurring = recurring != 0L,
        rate = rate?.let(ExchangeRate::ofMicros),
        amountIn = amount_in,
        savedAt = saved_at,
        storeId = store_id,
        lineItems = lineItems,
        receiptDiscount = receipt_discount,
        cardId = card_id,
        consumptionCurrency = consumption_currency?.let(Currency::valueOf) ?: Currency.TWD,
        twdAmount = twd_amount,
        reward = reward,
        rewardManual = reward_manual != 0L,
        rewardForId = reward_for_id,
        fee = fee,
    )

    private fun LineItemRow.toDomain() = LineItem(name = name, unitPrice = unit_price, quantity = quantity.toInt(), discount = discount)
}

/** The writes of one call of the record service in one database transaction: an exception rolls back every one of them. */
class SqlDelightAtomicWrite(private val database: AccountingDatabase) : AtomicWrite {
    override fun <T> run(block: () -> T): T = database.transactionWithResult { block() }
}

class SqlDelightStoreRepository(database: AccountingDatabase) : StoreRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Store? = queries.selectStore(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<Store> = queries.selectAllStores().executeAsList().map { it.toDomain() }

    override fun save(store: Store) {
        queries.transaction {
            queries.insertStoreIfMissing(
                id = store.id,
                name = store.name,
                latitude = store.location?.latitude,
                longitude = store.location?.longitude,
                note = store.note,
                enabled = store.enabled.toLong(),
            )
            queries.updateStore(
                id = store.id,
                name = store.name,
                latitude = store.location?.latitude,
                longitude = store.location?.longitude,
                note = store.note,
                enabled = store.enabled.toLong(),
            )
        }
    }

    private fun StoreRow.toDomain() = Store(
        id = id,
        name = name,
        location = if (latitude != null && longitude != null) GeoPoint(latitude, longitude) else null,
        note = note,
        enabled = enabled != 0L,
    )
}

class SqlDelightPointsRecordRepository(database: AccountingDatabase) : PointsRecordRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): PointsRecord? = queries.selectPointsRecord(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<PointsRecord> = queries.selectAllPointsRecords().executeAsList().map { it.toDomain() }

    override fun getOf(accountId: String): List<PointsRecord> =
        queries.selectPointsRecordsOf(accountId).executeAsList().map { it.toDomain() }

    override fun save(record: PointsRecord) {
        queries.transaction {
            queries.insertPointsRecordIfMissing(
                id = record.id,
                account_id = record.accountId,
                type = record.type.name,
                points = record.points,
                date = record.date.isoText(),
                note = record.note,
                origin = record.origin.name,
                saved_at = record.savedAt,
                created_order = record.createdOrder,
                reward_for_id = record.rewardForId,
            )
            queries.updatePointsRecord(
                id = record.id,
                account_id = record.accountId,
                type = record.type.name,
                points = record.points,
                date = record.date.isoText(),
                note = record.note,
                origin = record.origin.name,
                saved_at = record.savedAt,
                created_order = record.createdOrder,
                reward_for_id = record.rewardForId,
            )
        }
    }

    override fun delete(id: String) {
        queries.deletePointsRecord(id)
    }

    private fun PointsRecordRow.toDomain() = PointsRecord(
        id = id,
        accountId = account_id,
        type = PointsRecordType.valueOf(type),
        points = points,
        date = parseIsoDate(date),
        note = note,
        origin = PointsRecordOrigin.valueOf(origin),
        savedAt = saved_at,
        createdOrder = created_order,
        rewardForId = reward_for_id,
    )
}

class SqlDelightCardRepository(database: AccountingDatabase) : CardRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): Card? = queries.selectCard(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<Card> = queries.selectAllCards().executeAsList().map { it.toDomain() }

    override fun save(card: Card) {
        queries.transaction {
            queries.insertCardIfMissing(
                id = card.id,
                name = card.name,
                bound_account_id = card.boundAccountId,
                closing_day = card.closingDay?.toLong(),
                due_day = card.dueDay?.toLong(),
                reward_rate = card.rewardRate?.hundredths?.toLong(),
                reward_account_id = card.rewardAccountId,
                initial_unpaid = card.initialUnpaid,
                archived = card.archived.toLong(),
            )
            queries.updateCard(
                id = card.id,
                name = card.name,
                bound_account_id = card.boundAccountId,
                closing_day = card.closingDay?.toLong(),
                due_day = card.dueDay?.toLong(),
                reward_rate = card.rewardRate?.hundredths?.toLong(),
                reward_account_id = card.rewardAccountId,
                initial_unpaid = card.initialUnpaid,
                archived = card.archived.toLong(),
            )
        }
    }

    private fun CardRow.toDomain() = Card(
        id = id,
        name = name,
        boundAccountId = bound_account_id,
        closingDay = closing_day?.toInt(),
        dueDay = due_day?.toInt(),
        rewardRate = reward_rate?.let { RewardRate.ofHundredths(it.toInt()) },
        rewardAccountId = reward_account_id,
        initialUnpaid = initial_unpaid,
        archived = archived != 0L,
    )
}

class SqlDelightCardPaymentRepository(database: AccountingDatabase) : CardPaymentRepository {
    private val queries = database.accountingQueries

    override fun get(id: String): CardPayment? = queries.selectCardPayment(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<CardPayment> = queries.selectAllCardPayments().executeAsList().map { it.toDomain() }

    override fun getOf(cardId: String): List<CardPayment> =
        queries.selectCardPaymentsOf(cardId).executeAsList().map { it.toDomain() }

    override fun save(payment: CardPayment) {
        queries.transaction {
            queries.insertCardPaymentIfMissing(
                id = payment.id,
                card_id = payment.cardId,
                amount = payment.amount,
                date = payment.date.isoText(),
                account_id = payment.accountId,
                note = payment.note,
                created_order = payment.createdOrder,
                saved_at = payment.savedAt,
            )
            queries.updateCardPayment(
                id = payment.id,
                card_id = payment.cardId,
                amount = payment.amount,
                date = payment.date.isoText(),
                account_id = payment.accountId,
                note = payment.note,
                created_order = payment.createdOrder,
                saved_at = payment.savedAt,
            )
        }
    }

    override fun delete(id: String) {
        queries.deleteCardPayment(id)
    }

    private fun CardPaymentRow.toDomain() = CardPayment(
        id = id,
        cardId = card_id,
        amount = amount,
        date = parseIsoDate(date),
        accountId = account_id,
        note = note,
        createdOrder = created_order,
        savedAt = saved_at,
    )
}

class SqlDelightRecurringRuleRepository(private val database: AccountingDatabase) : RecurringRuleRepository {
    private val queries = database.accountingQueries
    private val transactions = SqlDelightTransactionRepository(database)

    override fun get(id: String): RecurringRule? = queries.selectRecurringRule(id).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<RecurringRule> = queries.selectAllRecurringRules().executeAsList().map { it.toDomain() }

    override fun save(rule: RecurringRule) {
        queries.transaction {
            queries.insertRecurringRuleIfMissing(
                id = rule.id,
                type = rule.type.name,
                amount = rule.amount,
                account_id = rule.accountId,
                to_account_id = rule.toAccountId,
                category_id = rule.categoryId,
                period = rule.period.name,
                start_date = rule.startDate.isoText(),
                anchor_date = rule.anchorDate.isoText(),
                note = rule.note,
                state = rule.state.name,
                created_order = rule.createdOrder,
                last_processed_due = rule.lastProcessedDue?.isoText(),
                generated = rule.generated.toLong(),
                rate = rule.rate?.micros,
                amount_in = rule.amountIn,
                interval_days = rule.intervalDays?.toLong(),
                card_id = rule.cardId,
                consumption_currency = rule.consumptionCurrency.name.takeIf { rule.cardId != null },
                fee = rule.fee,
            )
            queries.updateRecurringRule(
                id = rule.id,
                type = rule.type.name,
                amount = rule.amount,
                account_id = rule.accountId,
                to_account_id = rule.toAccountId,
                category_id = rule.categoryId,
                period = rule.period.name,
                start_date = rule.startDate.isoText(),
                anchor_date = rule.anchorDate.isoText(),
                note = rule.note,
                state = rule.state.name,
                created_order = rule.createdOrder,
                last_processed_due = rule.lastProcessedDue?.isoText(),
                generated = rule.generated.toLong(),
                rate = rule.rate?.micros,
                amount_in = rule.amountIn,
                interval_days = rule.intervalDays?.toLong(),
                card_id = rule.cardId,
                consumption_currency = rule.consumptionCurrency.name.takeIf { rule.cardId != null },
                fee = rule.fee,
            )
        }
    }

    override fun delete(id: String) {
        queries.deleteRecurringRule(id)
    }

    /** One database transaction: an exception rolls back every record and rule of the call. */
    override fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>) {
        database.transaction {
            transactions.forEach(this@SqlDelightRecurringRuleRepository.transactions::save)
            rules.forEach(::save)
        }
    }

    private fun RecurringRuleRow.toDomain() = RecurringRule(
        id = id,
        type = TransactionType.valueOf(type),
        amount = amount,
        accountId = account_id,
        toAccountId = to_account_id,
        categoryId = category_id,
        period = RecurringPeriod.valueOf(period),
        startDate = parseIsoDate(start_date),
        note = note,
        state = RecurringState.valueOf(state),
        createdOrder = created_order,
        anchorDate = parseIsoDate(anchor_date),
        lastProcessedDue = last_processed_due?.let(::parseIsoDate),
        generated = generated != 0L,
        rate = rate?.let(ExchangeRate::ofMicros),
        amountIn = amount_in,
        intervalDays = interval_days?.toInt(),
        cardId = card_id,
        consumptionCurrency = consumption_currency?.let(Currency::valueOf) ?: Currency.TWD,
        fee = fee,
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

/** The kind of the object in the column `kind` of the table `reconciliation`. */
private const val KIND_ACCOUNT = "ACCOUNT"
private const val KIND_CARD = "CARD"

class SqlDelightReconciliationRepository(database: AccountingDatabase) : ReconciliationRepository {
    private val queries = database.accountingQueries

    override fun get(key: ReconciliationKey): ReconciliationEntry? =
        queries.selectReconciliation(key.target.kind(), key.target.id, key.month.toIsoText()).executeAsOneOrNull()?.toDomain()

    override fun getAll(): List<ReconciliationEntry> = queries.selectAllReconciliations().executeAsList().map { it.toDomain() }

    override fun getOfMonth(month: YearMonth): List<ReconciliationEntry> =
        queries.selectReconciliationsOfMonth(month.toIsoText()).executeAsList().map { it.toDomain() }

    override fun save(entry: ReconciliationEntry) {
        val key = entry.key
        queries.transaction {
            queries.insertReconciliationIfMissing(
                kind = key.target.kind(),
                target_id = key.target.id,
                month = key.month.toIsoText(),
                actual_amount = entry.actualAmount,
                status = entry.status.name,
                reconcile_date = entry.reconcileDate?.isoText(),
            )
            queries.updateReconciliation(
                kind = key.target.kind(),
                target_id = key.target.id,
                month = key.month.toIsoText(),
                actual_amount = entry.actualAmount,
                status = entry.status.name,
                reconcile_date = entry.reconcileDate?.isoText(),
            )
        }
    }

    private fun ReconciliationTarget.kind(): String = when (this) {
        is ReconciliationTarget.OfAccount -> KIND_ACCOUNT
        is ReconciliationTarget.OfCard -> KIND_CARD
    }

    private fun ReconciliationRow.toDomain() = ReconciliationEntry(
        key = ReconciliationKey(
            target = if (kind == KIND_CARD) ReconciliationTarget.OfCard(target_id) else ReconciliationTarget.OfAccount(target_id),
            month = parseYearMonth(month),
        ),
        actualAmount = actual_amount,
        status = ReconciliationStatus.valueOf(status),
        reconcileDate = reconcile_date?.let(::parseIsoDate),
    )
}

private fun Boolean.toLong(): Long = if (this) 1L else 0L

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
