package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.recurring.RecurringState
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The fixed categories are stored, and an installed stage-3 database opens with them and keeps every row. */
class FixedCategoryUpgradeTest {
    private val databaseFile = TempDatabaseFile("fixed-category")
    private val today = CalendarDate(2026, 11, 28)

    @AfterTest
    fun removeFile() {
        databaseFile.delete()
    }

    private fun openUpgraded(): Pair<AccountingDatabase, AccountingServices> {
        databaseFile.createStage3Database()
        val database = databaseFile.upgradeFrom(STAGE3_SCHEMA_VERSION.toLong())
        return database to AccountingServices(database, today = { today })
    }

    @Test
    fun theCurrentSchemaIsNewerThanStage3SoTheAndroidDriverUpgradesTheFile() {
        assertTrue(AccountingDatabase.Schema.version > STAGE3_SCHEMA_VERSION)
    }

    @Test
    fun theCurrentSchemaIsExactlyElevenVersionsAboveStage3() {
        assertEquals(STAGE3_SCHEMA_VERSION + 11L, AccountingDatabase.Schema.version)
    }

    @Test
    fun theFixedMarkSurvivesClosingAndReopeningTheDatabaseFile() {
        val firstDriver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(firstDriver)
        val first = AccountingServices(AccountingDatabase(firstDriver))
        first.prepareOnFirstOpen()
        val before = first.categories.list(CategoryType.EXPENSE)
        firstDriver.close()

        val second = AccountingServices(AccountingDatabase(databaseFile.openDriver()))
        second.prepareOnFirstOpen()

        assertEquals(before, second.categories.list(CategoryType.EXPENSE))
        assertEquals(listOf(true, true), second.categories.list(CategoryType.EXPENSE).take(2).map { it.fixed })
        assertEquals(2 + 7, second.categories.list(CategoryType.EXPENSE).size)
    }

    @Test
    fun aNewInstallListsTheFixedCategoriesFirstOnBothTabs() {
        val driver = databaseFile.openDriver()
        AccountingDatabase.Schema.create(driver)
        val services = AccountingServices(AccountingDatabase(driver))

        services.prepareOnFirstOpen()

        assertEquals(
            listOf("手續費", "對帳調整", "餐飲", "交通", "購物", "居家", "娛樂", "醫療", "其他"),
            services.categories.list(CategoryType.EXPENSE).map { it.name },
        )
        assertEquals(
            listOf("信用卡回饋", "對帳調整", "薪資", "獎金", "利息", "其他"),
            services.categories.list(CategoryType.INCOME).map { it.name },
        )
        driver.close()
    }

    @Test
    fun aStage3FileHasNoFixedMarkUntilTheFixedCategoriesAreEnsured() {
        val (_, services) = openUpgraded()

        assertTrue(services.categories.list(CategoryType.EXPENSE).none { it.fixed })
        assertTrue(services.categories.list(CategoryType.INCOME).none { it.fixed })
    }

    @Test
    fun aDisabledCategoryWithSpacesAroundTheNameOpensAsOneEnabledFixedCategoryAndKeepsItsRecordBudgetAndRule() {
        val (database, services) = openUpgraded()

        services.prepareOnFirstOpen()

        val fee = services.categories.list(CategoryType.EXPENSE).filter { it.name == "手續費" }
        assertEquals(1, fee.size)
        assertEquals(Category("category-3", CategoryType.EXPENSE, "手續費", enabled = true, createdOrder = 3, fixed = true), fee.single())
        assertEquals(listOf("手續費", "對帳調整", "餐飲", "交通"), services.categories.list(CategoryType.EXPENSE).map { it.name })
        val record = services.transactions.get("record-2")!!
        assertEquals("category-3", record.categoryId)
        assertEquals(30L, record.amount)
        assertEquals("轉帳手續費", record.note)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(500)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.category("category-3")),
        )
        val rule = services.recurring.get("rule-1")!!
        assertEquals("category-3", rule.categoryId)
        assertEquals(30L, rule.amount)
        assertEquals(RecurringState.ACTIVE, rule.state)
        assertEquals("月費", rule.note)
    }

    @Test
    fun theEnableOfTheDisabledCategorySkipsTheEarlierDueDatesAndGeneratesNoRecord() {
        val (database, services) = openUpgraded()

        services.categories.ensureFixedCategories()

        assertEquals(CalendarDate(2026, 11, 2), services.recurring.get("rule-1")!!.lastProcessedDue)
        assertEquals(5, SqlDelightTransactionRepository(database).getAll().size)
    }

    @Test
    fun theOtherFixedCategoriesAreAddedAndAnIncomeCategoryOfTheSameNameStaysOrdinary() {
        val (database, services) = openUpgraded()

        services.categories.ensureFixedCategories()

        val income = services.categories.list(CategoryType.INCOME)
        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "手續費"), income.map { it.name })
        assertEquals(listOf(true, true, false, false), income.map { it.fixed })
        assertEquals("category-4", income.last().id)
        val ids = SqlDelightCategoryRepository(database).getAll().map { it.id }
        assertEquals(8, ids.toSet().size)
        assertTrue(ids.containsAll(listOf("category-1", "category-2", "category-3", "category-4", "category-5")))
        assertEquals(4, services.categories.list(CategoryType.EXPENSE).plus(income).count { it.fixed })
    }

    @Test
    fun aSecondEnsureOfTheUpgradedFileChangesNothing() {
        val (database, services) = openUpgraded()
        services.categories.ensureFixedCategories()
        val first = SqlDelightCategoryRepository(database).getAll()

        services.categories.ensureFixedCategories()

        assertEquals(first, SqlDelightCategoryRepository(database).getAll())
    }

    @Test
    fun aStage3FileKeepsEveryAccountCategoryRecordLineItemStoreBudgetAndRuleAfterTheUpgrade() {
        val (database, services) = openUpgraded()

        services.categories.ensureFixedCategories()

        val accounts = services.accounts.list(includeArchived = true).sortedBy { it.id }
        assertEquals(listOf("錢包", "美元", "定存"), accounts.map { it.name })
        assertEquals(listOf(500L, 5_000L, 10_000L), accounts.map { it.initialBalance })
        assertTrue(services.accounts.get("account-3")!!.archived)
        assertEquals(31_000_000L, services.accounts.get("account-2")!!.initialRate!!.micros)
        val originalCategories = listOf("餐飲", "薪資", "手續費", "手續費", "交通")
        val all = SqlDelightCategoryRepository(database).getAll()
        assertEquals(originalCategories, listOf("category-1", "category-2", "category-3", "category-4", "category-5").map { id -> all.first { it.id == id }.name })
        assertFalse(all.first { it.id == "category-5" }.enabled)
        val records = SqlDelightTransactionRepository(database).getAll()
        assertEquals(listOf("record-1", "record-2", "record-3", "record-4", "record-5"), records.map { it.id })
        assertEquals(listOf(300L, 30L, 3_000L, 400L, 1_000L), records.map { it.amount })
        assertEquals(listOf("午餐", "轉帳手續費", "薪水", "換美元", "美元消費"), records.map { it.note })
        assertEquals(listOf(1_764_000_000_000L, 1_764_000_100_000L, 1_764_000_200_000L, 1_764_000_300_000L, 1_764_000_400_000L), records.map { it.savedAt })
        assertEquals(1_290L, records[3].amountIn)
        assertEquals(31_000_000L, records[4].rate!!.micros)
        assertEquals(true, records[4].recurring)
        assertEquals("store-1", records[0].storeId)
        assertEquals(20L, records[0].receiptDiscount)
        val lineItems = services.transactions.get("record-1")!!.lineItems
        assertEquals(listOf("便當", "飲料"), lineItems.map { it.name })
        assertEquals(listOf(135L, 50L), lineItems.map { it.unitPrice })
        assertEquals(listOf(2, 1), lineItems.map { it.quantity })
        val store = services.stores.get("store-1")!!
        assertEquals("全聯", store.name)
        assertEquals("備註", store.note)
        assertTrue(store.enabled)
        assertEquals(
            mapOf(YearMonth(2026, 11) to BudgetSetting.Amount(3_000)),
            SqlDelightBudgetRepository(database).settingsOf(BudgetTarget.account("account-1")),
        )
        assertEquals(listOf("rule-2", "rule-1"), services.recurring.list().map { it.id })
        val transferRule = services.recurring.get("rule-2")!!
        assertEquals(RecurringState.PAUSED, transferRule.state)
        assertEquals(31_000_000L, transferRule.rate!!.micros)
        assertEquals(1_290L, transferRule.amountIn)
        assertNull(transferRule.lastProcessedDue)
    }
}
