package com.accountingapp.app

import androidx.compose.runtime.mutableStateOf
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsRecord
import com.accountingapp.domain.points.PointsRecordOrigin
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.presentation.AccountFormItem
import com.accountingapp.presentation.AccountFormLabels
import com.accountingapp.presentation.AccountListEntry
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.AccountListTable
import com.accountingapp.presentation.AccountRow
import com.accountingapp.presentation.AddAccountForm
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.accountListTable
import com.accountingapp.presentation.accountTypeOptions
import com.accountingapp.presentation.accountSaveButtonLook
import com.accountingapp.presentation.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * What the account list and the account form draw for a points account (帳戶管理-帳戶列表.md, headings 資料表格 and 窄版呈現;
 * 帳戶管理-新增編輯.md, headings 欄位說明 and 情境; frames 212:2, 212:144, 213:2, 213:98, 213:196, 213:296, 213:394, 213:491,
 * 269:42). The rules (order, title, balance text, validation) are asserted in `:shared`; here the screen takes them as they are.
 */
class AccountPointsScreenTest {
    private val accountRepository = InMemoryAccountRepository()
    private val recordRepository = InMemoryPointsRecordRepository()
    private val accounts = AccountService(accountRepository, pointsRecords = recordRepository, cards = InMemoryCardRepository())
    private val balances = BalanceService(accountRepository, InMemoryTransactionRepository(), recordRepository)
    private val model = AccountListModel(accounts, balances)

    private fun pointsAccount(name: String, unit: String, initial: Long) =
        accounts.create(name, AccountType.POINTS, 0, pointsUnit = unit, initialPoints = initial)

    private fun table(showArchived: Boolean = false) =
        assertIs<AccountListTable.Rows>(accountListTable(model.load(showArchived), loading = false, loadFailed = false))

    private fun cards(showArchived: Boolean = false): List<AccountCardContent> =
        table(showArchived).rows.map { accountCardContent(it) }

    private fun names(entries: List<AccountListEntry>) =
        entries.map { if (it is AccountListEntry.PointsTitle) it.text else (it as AccountListEntry.Card).row.name }

    private fun pointsForm(unit: String = "", points: String = "0", name: String = "航空哩程") =
        AddAccountForm(name = name, type = AccountType.POINTS, pointsUnit = unit, initialPointsText = points)

    private fun text(item: AccountFormItem, form: AddAccountForm, nameError: String? = null) =
        accountFieldText(item, form, form.validate(), nameError)

    // --- the points card (frame 212:2) ---

    @Test
    fun aPointsCardShowsTheNameTheBalanceWithTheUnitAndTheTypeAndBothActions() {
        pointsAccount("信用卡點數", "點", 1234)

        val card = cards().single()

        assertEquals(
            AccountCardContent(
                name = "信用卡點數",
                archivedTag = null,
                balance = "1,234 點",
                detailLines = listOf("點數"),
                warningHint = null,
                actions = listOf(AccountCardAction.EDIT, AccountCardAction.ARCHIVE),
                muted = false,
            ),
            card,
        )
    }

    @Test
    fun aPointsCardOfAnotherUnitShowsThatUnit() {
        pointsAccount("航空哩程", "哩", 12500)

        assertEquals("12,500 哩", cards().single().balance)
    }

    @Test
    fun aNegativePointsBalanceShowsTheSignBeforeTheNumber() {
        val account = pointsAccount("航空哩程", "哩", 0)
        recordRepository.save(
            PointsRecord(
                id = "seed", accountId = account.id, type = PointsRecordType.DECREASE, points = 5, date = CalendarDate(2026, 11, 20),
                note = "", origin = PointsRecordOrigin.MANUAL, savedAt = 0, createdOrder = 1,
            ),
        )

        assertEquals("-5 哩", cards().single().balance)
    }

    @Test
    fun anArchivedPointsCardShowsTheTagAndOnlyTheRestoreAction() {
        val old = pointsAccount("舊哩程帳戶", "哩", 3000)
        accounts.archive(old.id)

        val card = cards(showArchived = true).single()

        assertEquals("已封存", card.archivedTag)
        assertEquals(listOf(AccountCardAction.UNARCHIVE), card.actions)
        assertEquals(true, card.muted)
        assertEquals("3,000 哩", card.balance)
        assertEquals(listOf("點數"), card.detailLines)
    }

    @Test
    fun aForeignCardKeepsItsSecondLineAndItsSummary() {
        accounts.create("美元帳戶", AccountType.CURRENT, 123456, currency = Currency.USD, initialRate = ExchangeRate.parse("31.50"))

        val card = cards().single()

        assertEquals(2, card.detailLines.size)
        assertEquals("活存", card.detailLines.last())
    }

    @Test
    fun theContentOfACardIsDecidedByTheRowAlone() {
        pointsAccount("信用卡點數", "點", 1234)
        val row = table().rows.single()

        assertEquals(accountCardContent(row), accountCardContent(row.copy(id = "another-id")))
    }

    @Test
    fun aCardBelowItsMinimumBalanceCarriesTheWarningHint() {
        accounts.create("活存低", AccountType.CURRENT, 500, minimumBalance = 1000)

        assertEquals(AccountRow.BELOW_MINIMUM_HINT, cards().single().warningHint)
    }

    // --- the table: first open, title, order (frames 212:2 and 212:144) ---

    @Test
    fun theFirstOpenWithAPointsAccountDrawsTheTitleBeforeItsCardAndAfterTheOtherCards() {
        accounts.create("玉山銀行活存", AccountType.CURRENT, 25000)
        pointsAccount("信用卡點數", "點", 1234)
        pointsAccount("航空哩程", "哩", 12500)

        assertEquals(listOf("玉山銀行活存", "點數", "信用卡點數", "航空哩程"), names(table().entries))
    }

    @Test
    fun theFirstOpenWithoutAPointsAccountDrawsNoTitle() {
        accounts.create("玉山銀行活存", AccountType.CURRENT, 25000)

        val entries = table().entries

        assertEquals(1, entries.size)
        assertIs<AccountListEntry.Card>(entries.single())
    }

    @Test
    fun theArchivedSwitchAddsTheArchivedPointsCardAfterTheActiveOneUnderTheTitle() {
        pointsAccount("信用卡點數", "點", 1234)
        // The archived name sorts before the active one, so only the status key puts it last.
        accounts.archive(pointsAccount("A舊哩程帳戶", "哩", 3000).id)

        val off = table(showArchived = false).entries
        val on = table(showArchived = true).entries

        assertEquals(2, off.size)
        assertEquals(listOf("點數", "信用卡點數", "A舊哩程帳戶"), names(on))
    }

    // --- the form: which fields show (frames 213:2, 213:394) ---

    @Test
    fun selectingThePointsTypeShowsOnlyNameTypeUnitAndInitialPoints() {
        val picked = AddAccountForm().copy(type = AccountType.POINTS)

        val labels = picked.visibleItems.map { accountFormItemLabel(it) }

        assertEquals(listOf("名稱 *", "類型 *", "點數單位 *", "初始點數 *"), labels)
    }

    @Test
    fun theTypeRowOffersTheFourTypesWithPointsLast() {
        assertEquals(listOf("活存", "定存", "隨身現金", "點數"), accountTypeOptions.map { it.second })
    }

    @Test
    fun thePointsFieldsAreEmptyUnitAndZeroPointsOnTheFirstOpen() {
        val form = AddAccountForm().copy(type = AccountType.POINTS)

        val unit = text(AccountFormItem.PointsUnit, form)
        val points = text(AccountFormItem.InitialPoints, form)

        assertEquals(AccountFieldText("點數單位 *", "請輸入點數單位", null), unit)
        assertEquals(AccountFieldText("初始點數 *", "請輸入初始點數", null), points)
        assertEquals("0", form.initialPointsText)
        // With a name, only the missing unit keeps 儲存 off.
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(form.copy(name = "航空哩程").validate(), null, saving = false))
    }

    @Test
    fun aFilledPointsFormEnablesSave() {
        val form = pointsForm(unit = "哩", points = "12500")

        assertEquals(SaveButtonLook.ENABLED, accountSaveButtonLook(form.validate(), null, saving = false))
        assertNull(text(AccountFormItem.PointsUnit, form).error)
        assertNull(text(AccountFormItem.InitialPoints, form).error)
    }

    // --- the form: messages of the two fields (frames 213:196, 213:296, 269:42) ---

    @Test
    fun aUnitOfSixCharactersAndAnInitialPointsAboveTheLimitShowBothMessagesTogetherAndSaveIsOff() {
        val form = pointsForm(unit = "航空公司哩程", points = "1000000000")

        assertEquals("點數單位最多 5 字。", text(AccountFormItem.PointsUnit, form).error)
        assertEquals("初始點數需介於 0 與 999,999,999 之間。", text(AccountFormItem.InitialPoints, form).error)
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(form.validate(), null, saving = false))
    }

    @Test
    fun aUnitOfSixCharactersAloneShowsItsMessageAndSaveIsOff() {
        val form = pointsForm(unit = "航空公司哩程", points = "0")

        assertEquals("點數單位最多 5 字。", text(AccountFormItem.PointsUnit, form).error)
        assertNull(text(AccountFormItem.InitialPoints, form).error)
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(form.validate(), null, saving = false))
    }

    @Test
    fun anInitialPointsWithADecimalShowsTheIntegerMessageAndSaveIsOff() {
        val form = pointsForm(unit = "哩", points = "12.5")

        assertEquals("初始點數需為整數。", text(AccountFormItem.InitialPoints, form).error)
        assertNull(text(AccountFormItem.PointsUnit, form).error)
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(form.validate(), null, saving = false))
    }

    @Test
    fun aUnitOfOnlySpacesShowsNoMessageAndSaveIsOff() {
        val form = pointsForm(unit = "   ", points = "0")

        assertNull(text(AccountFormItem.PointsUnit, form).error)
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(form.validate(), null, saving = false))
    }

    @Test
    fun aUnitOfFiveCharactersAndInitialPointsAtBothLimitsHaveNoMessage() {
        for (points in listOf("0", "999999999")) {
            val form = pointsForm(unit = "航空公司哩", points = points)

            assertNull(text(AccountFormItem.PointsUnit, form).error)
            assertNull(text(AccountFormItem.InitialPoints, form).error)
            assertEquals(SaveButtonLook.ENABLED, accountSaveButtonLook(form.validate(), null, saving = false))
        }
    }

    @Test
    fun aNameMessageFromTheSaveShowsUnderTheNameFieldAfterTheLiveMessage() {
        val tooLong = pointsForm(unit = "哩", name = "名".repeat(21))
        val clean = pointsForm(unit = "哩")

        assertEquals("名稱最多 20 字。", text(AccountFormItem.Name, tooLong, nameError = "此帳戶名稱已存在。").error)
        assertEquals("此帳戶名稱已存在。", text(AccountFormItem.Name, clean, nameError = "此帳戶名稱已存在。").error)
        assertEquals(SaveButtonLook.DISABLED, accountSaveButtonLook(clean.validate(), "此帳戶名稱已存在。", saving = false))
    }

    // --- the other fields keep their texts (stage 3) ---

    @Test
    fun theFieldsOfTheOtherTypesKeepTheirLabelsPlaceholdersAndHelpers() {
        val usd = AddAccountForm(type = AccountType.FIXED_DEPOSIT, currency = Currency.USD)

        assertEquals(AccountFieldText("名稱 *", "請輸入帳戶名稱", null), text(AccountFormItem.Name, usd))
        assertEquals(AccountFieldText("初始餘額 *", "請輸入初始餘額", null), text(AccountFormItem.Balance, usd))
        assertEquals("請輸入初始匯率", text(AccountFormItem.InitialRate, usd).placeholder)
        assertEquals("單位 TWD：1 USD = 輸入值 TWD，至多六位小數", text(AccountFormItem.InitialRate, usd).helper)
        assertEquals(AccountFieldText("利率", "請輸入年利率", null, "單位 %，至多兩位小數"), text(AccountFormItem.InterestRate, usd))
        assertEquals(AccountFieldText("存款下限", "請輸入存款下限", null, "選填，空白表示不設下限"), text(AccountFormItem.MinimumBalance, usd))
    }

    @Test
    fun everyTextFieldShowsItsOwnValidationMessage() {
        // JPY has no decimals, so "12.5" is refused as a balance and as a minimum balance.
        val form = AddAccountForm(
            name = "錢包", type = AccountType.FIXED_DEPOSIT, currency = Currency.JPY,
            balanceText = "12.5", initialRateText = "abc", interestRateText = "abc", minimumBalanceText = "1.5",
        )
        val validation = form.validate()

        assertNotNull(validation.balanceError)
        assertNotNull(validation.initialRateError)
        assertNotNull(validation.interestRateError)
        assertNotNull(validation.minimumBalanceError)
        assertEquals(validation.balanceError?.message, text(AccountFormItem.Balance, form).error)
        assertEquals(validation.initialRateError?.message, text(AccountFormItem.InitialRate, form).error)
        assertEquals(validation.interestRateError?.message, text(AccountFormItem.InterestRate, form).error)
        assertEquals(validation.minimumBalanceError?.message, text(AccountFormItem.MinimumBalance, form).error)
    }

    @Test
    fun everyFieldOfTheFormHasItsOwnLabel() {
        assertEquals(
            mapOf(
                AccountFormItem.Name to AccountFormLabels.Name,
                AccountFormItem.Type to AccountFormLabels.Type,
                AccountFormItem.Currency to AccountFormLabels.Currency,
                AccountFormItem.Balance to AccountFormLabels.Balance,
                AccountFormItem.InitialRate to AccountFormLabels.InitialRate,
                AccountFormItem.MaturityDate to AccountFormLabels.MaturityDate,
                AccountFormItem.InterestRate to AccountFormLabels.InterestRate,
                AccountFormItem.MinimumBalance to AccountFormLabels.MinimumBalance,
                AccountFormItem.PointsUnit to AccountFormLabels.PointsUnit,
                AccountFormItem.InitialPoints to AccountFormLabels.InitialPoints,
            ),
            AccountFormItem.entries.associateWith { accountFormItemLabel(it) },
        )
        assertEquals(AccountFormItem.entries.size, AccountFormItem.entries.map { accountFormItemLabel(it) }.toSet().size)
    }

    // --- the redraw after an edit (the list reloads after a save) ---

    @Test
    fun theCardsDrawAgainAfterAnEditOfTheUnitAndTheInitialPoints() {
        val account = pointsAccount("信用卡點數", "點", 1234)
        val table = mutableStateOf(accountListTable(model.load(false), false, false))
        val drawn = mutableListOf<List<AccountCardContent>>()

        withComposition(draw = { drawn += assertIs<AccountListTable.Rows>(table.value).rows.map { accountCardContent(it) } }) { nextFrame ->
            assertEquals(1, drawn.size)

            accounts.update(account.id, "信用卡點數", 0, pointsUnit = "分", initialPoints = 2000)
            table.value = accountListTable(model.load(false), false, false)
            nextFrame()

            assertEquals(2, drawn.size)
            assertEquals("1,234 點", drawn.first().single().balance)
            assertEquals("2,000 分", drawn.last().single().balance)
        }
    }

    @Test
    fun theTitleDrawsAgainWhenTheFirstPointsAccountIsAddedAndGoesWhenItIsArchived() {
        accounts.create("玉山銀行活存", AccountType.CURRENT, 25000)
        val table = mutableStateOf(accountListTable(model.load(false), false, false))
        val drawn = mutableListOf<List<AccountListEntry>>()

        withComposition(draw = { drawn += assertIs<AccountListTable.Rows>(table.value).entries }) { nextFrame ->
            assertEquals(false, drawn.last().any { it is AccountListEntry.PointsTitle })

            val added = pointsAccount("航空哩程", "哩", 12500)
            table.value = accountListTable(model.load(false), false, false)
            nextFrame()
            assertEquals(true, drawn.last().any { it is AccountListEntry.PointsTitle })

            accounts.archive(added.id)
            table.value = accountListTable(model.load(false), false, false)
            nextFrame()

            assertEquals(3, drawn.size)
            assertEquals(false, drawn.last().any { it is AccountListEntry.PointsTitle })
        }
    }

    @Test
    fun aReloadThatLeavesEveryRowEqualDrawsNothingNew() {
        pointsAccount("信用卡點數", "點", 1234)
        val table = mutableStateOf(accountListTable(model.load(false), false, false))
        var draws = 0

        withComposition(draw = { (table.value as AccountListTable.Rows).entries; draws++ }) { nextFrame ->
            table.value = accountListTable(model.load(false), false, false)
            nextFrame()

            assertEquals(1, draws)
        }
    }
}
