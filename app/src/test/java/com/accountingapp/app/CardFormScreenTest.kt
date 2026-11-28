package com.accountingapp.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import com.accountingapp.app.theme.AccountingAppTheme
import com.accountingapp.app.theme.TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER
import com.accountingapp.app.theme.tealFinanceScrimColor
import com.accountingapp.app.theme.tealFinanceSpinnerSpec
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.text.AnnotatedString
import com.accountingapp.data.AccountingServices
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.presentation.CardField
import com.accountingapp.presentation.CardFormModel
import com.accountingapp.presentation.CardFormTarget
import com.accountingapp.presentation.CardFormTexts
import com.accountingapp.presentation.CardFormView
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.SaveButtonLook
import com.accountingapp.presentation.snackbarPlacement
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A card store whose reads and writes can be told to fail, and then to work again. */
private class FlakyFormCards(private val inner: CardRepository = InMemoryCardRepository()) : CardRepository {
    var failReads = false
    var failSaves = false

    override fun get(id: String): Card? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun getAll(): List<Card> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    override fun save(card: Card) {
        if (failSaves) throw IllegalStateException("write failed")
        inner.save(card)
    }
}

/** An account store whose list can be told to fail (the read of the drop-down options). */
private class FlakyFormAccounts(private val inner: InMemoryAccountRepository = InMemoryAccountRepository()) :
    com.accountingapp.domain.account.AccountRepository by inner {
    var failReads = false

    override fun getAll(): List<Account> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    fun archive(account: Account) = inner.save(inner.get(account.id)!!.copy(archived = true))
}

/**
 * The accounts of the frames 200:215 and 200:263 over in-memory stores: the bound account options are 玉山銀行活存帳戶 and 郵局活存,
 * the cash reward group is 玉山銀行活存帳戶, 現金, 郵局活存 (by name, as the model orders them; the frame lists 現金 first), and the points group is 會員點數.
 */
private class FormWorld {
    val cardStore = FlakyFormCards()
    val accountStore = FlakyFormAccounts()
    val accounts = AccountService(accountStore, InMemoryPointsRecordRepository(), cardStore)
    val cards = CardService(cardStore, accountStore)
    val esun: Account = accounts.create("玉山銀行活存帳戶", AccountType.CURRENT, 0)
    val post: Account = accounts.create("郵局活存", AccountType.CURRENT, 0)
    val cash: Account = accounts.create("現金", AccountType.CASH, 0)
    val points: Account = accounts.create("會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun model(editId: String? = null) = CardFormModel(cards, accounts, editId)

    /** 卡A of frame 200:164: bound to 玉山銀行活存帳戶, closing day 5, due day 20, 1.5 % to 現金, initial unpaid 2,000. */
    fun cardOfTheFrame(): Card = cards.create(
        CardDraft("卡A", esun.id, closingDay = 5, dueDay = 20, rewardRate = RewardRate.parse("1.5"), rewardAccountId = cash.id, initialUnpaid = 2_000),
    )
}

/**
 * What the card add and edit form draws and does (信用卡-新增編輯.md: 新增、編輯, 欄位說明, 情境, 捨棄變更 Dialog, 窄版呈現;
 * 帳戶管理-帳戶列表.md: 頁面操作; frames 200:28 to 202:520 and 271:2; decisions D-76, D-88, D-114). The rules themselves are asserted in
 * `CardFormModelTest` of `:shared`; here the screen takes them as they are and decides what to draw. A handler of [CardFormScreenActions]
 * is the code that a tap on the screen runs.
 */
class CardFormScreenTest {
    private val world = FormWorld()

    private open class InlineRunner : BlockingRunner {
        override suspend fun <T> run(block: () -> T): T = block()
    }

    /** Holds each call before its block runs while [gate] is not complete: the test reads the wait state meanwhile. */
    private class GatedRunner : InlineRunner() {
        var gate: CompletableDeferred<Unit>? = null
        var calls = 0

        override suspend fun <T> run(block: () -> T): T {
            calls++
            gate?.await()
            return block()
        }
    }

    private class Harness(
        val actions: CardFormScreenActions,
        val screen: CardFormScreenState,
        val messages: MutableList<Pair<String, Boolean>>,
        val leaves: MutableList<CardFormLeave>,
        val links: MutableList<FormLink>,
    ) {
        val view: CardFormView get() = assertNotNull(screen.view)
    }

    private fun harness(editId: String? = null, runner: BlockingRunner = InlineRunner(), enter: Boolean = true, formWorld: FormWorld = world): Harness {
        val messages = mutableListOf<Pair<String, Boolean>>()
        val leaves = mutableListOf<CardFormLeave>()
        val links = mutableListOf<FormLink>()
        val screen = CardFormScreenState()
        val actions = CardFormScreenActions(
            screen, CoroutineScope(Job() + Dispatchers.Unconfined), runner,
            onMessage = { text, isError -> messages += text to isError },
            onLeave = { leaves += it },
            onLink = { links += it },
        )
        val harness = Harness(actions, screen, messages, leaves, links)
        if (enter) runBlocking { actions.enter { formWorld.model(editId) } }
        return harness
    }

    /** The world of frame 202:320: both accounts that can be bound are archived. */
    private fun worldWithoutBindableAccount() = FormWorld().also { it.accountStore.archive(it.esun); it.accountStore.archive(it.post) }

    private fun Harness.fillTheCardOfFrame200_67() {
        actions.setName("卡A")
        actions.selectBound(world.esun.id)
        actions.setClosingDay("5")
        actions.setDueDay("20")
        actions.setRewardRate("1.5")
        actions.selectReward(world.cash.id)
        actions.setInitialUnpaid("2000")
    }

    private fun storedCard(): Card = world.cards.list(includeArchived = true).single()

    // --- the rows (frames 200:28, 200:67, 200:118, 202:277) ---

    @Test
    fun theBlankFormDrawsTheNameTheBoundAccountTheClosingDayTheRewardRateAndTheInitialUnpaidAmountInThatOrder() {
        val harness = harness()

        assertEquals(
            listOf(CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.RewardRate, CardFormRow.InitialUnpaid),
            cardFormRows(harness.view),
        )
    }

    @Test
    fun theDueDayRowShowsOnlyWhileTheClosingDayHasAValueAndTheRewardAccountRowOnlyWhileTheRewardRateHasOne() {
        val harness = harness()

        harness.actions.setClosingDay("5")
        assertEquals(
            listOf(CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.DueDay, CardFormRow.RewardRate, CardFormRow.InitialUnpaid),
            cardFormRows(harness.view),
        )
        harness.actions.setRewardRate("1.5")
        assertEquals(
            listOf(
                CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.DueDay, CardFormRow.RewardRate,
                CardFormRow.RewardAccount, CardFormRow.InitialUnpaid,
            ),
            cardFormRows(harness.view),
        )
        harness.actions.setClosingDay("")
        harness.actions.setRewardRate("")
        assertEquals(
            listOf(CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.RewardRate, CardFormRow.InitialUnpaid),
            cardFormRows(harness.view),
        )
    }

    @Test
    fun aCardWithARewardRateButNoClosingDayDrawsTheRewardAccountAndNoDueDay() {
        val harness = harness()

        harness.actions.setRewardRate("1")

        assertEquals(
            listOf(CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.RewardRate, CardFormRow.RewardAccount, CardFormRow.InitialUnpaid),
            cardFormRows(harness.view),
        )
    }

    @Test
    fun theErrorBoxOfAFailedOptionsReadIsTheFirstRowAndShowsTheTextAndTheRetryLabel() {
        world.accountStore.failReads = true
        val harness = harness()

        assertEquals(CardFormRow.OptionsError, cardFormRows(harness.view).first())
        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)
        assertEquals("重試", harness.view.retryLabel)
        assertEquals(listOf(CardFormRow.OptionsError, CardFormRow.Name), cardFormRows(harness.view).take(2))
    }

    @Test
    fun theRowsHaveNoOptionsErrorWhenTheOptionsAreRead() {
        assertFalse(CardFormRow.OptionsError in cardFormRows(harness().view))
    }

    // --- the parts under the bar (frames 200:28, 200:623, 202:148, 202:363) ---

    @Test
    fun anAddFormDrawsTheFormWithTheButtonRowAndNoMaskAndNoDialog() {
        val parts = cardFormParts(harness().view, null)

        assertEquals("新增信用卡", parts.title)
        assertEquals(CardFormArea.Form, parts.area)
        assertTrue(parts.showsButtons)
        assertFalse(parts.showsSavingMask)
        assertFalse(parts.showsDiscardDialog)
    }

    @Test
    fun anEditFormDrawsTheLoadingAreaWithNoButtonRowWhileTheCardIsRead() {
        val gated = GatedRunner().apply { gate = CompletableDeferred() }
        val card = world.cardOfTheFrame()
        val harness = harness(card.id, gated, enter = false)
        val entering = CoroutineScope(Job() + Dispatchers.Unconfined)
        entering.launchEnter { harness.actions.enter { world.model(card.id) } }

        val parts = cardFormParts(harness.view, card.id)

        assertEquals("編輯信用卡", parts.title)
        assertEquals(CardFormArea.Loading, parts.area)
        assertFalse(parts.showsButtons)
        gated.gate!!.complete(Unit)
        assertEquals(CardFormArea.Form, cardFormParts(harness.view, card.id).area)
        assertTrue(cardFormParts(harness.view, card.id).showsButtons)
    }

    @Test
    fun beforeTheModelExistsAnEditFormLoadsAndAnAddFormDrawsNothingUnderTheBar() {
        assertEquals(CardFormArea.Loading, cardFormParts(null, "card-1").area)
        assertEquals("編輯信用卡", cardFormParts(null, "card-1").title)
        assertEquals(CardFormArea.Blank, cardFormParts(null, null).area)
        assertEquals("新增信用卡", cardFormParts(null, null).title)
        assertFalse(cardFormParts(null, null).showsButtons)
    }

    @Test
    fun theSavingMaskCoversTheWholeFormWhileTheSaveRunsAndTheDiscardDialogShowsWhileItIsOpen() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        harness.actions.setName("卡A")
        harness.actions.selectBound(world.esun.id)
        gated.gate = CompletableDeferred()

        harness.actions.save()

        assertTrue(cardFormParts(harness.view, null).showsSavingMask)
        assertEquals(SaveButtonLook.SAVING, harness.view.saveLook)
        gated.gate!!.complete(Unit)

        val other = harness()
        other.actions.setName("卡B")
        other.actions.cancel()
        assertTrue(cardFormParts(other.view, null).showsDiscardDialog)
        other.actions.cancelDiscard()
        assertFalse(cardFormParts(other.view, null).showsDiscardDialog)
    }

    // --- the pick fields and their sheets (frames 200:215, 200:263, 202:222, 202:320) ---

    @Test
    fun aPickFieldDrawsTheLoadingSpinnerWhileTheOptionsLoadAndTheArrowAfterwards() {
        val gated = GatedRunner().apply { gate = CompletableDeferred() }
        val harness = harness(runner = gated, enter = false)
        CoroutineScope(Job() + Dispatchers.Unconfined).launchEnter { harness.actions.enter { world.model() } }

        assertEquals(PickTrailing.Spinner, cardPickTrailing(harness.view))
        gated.gate!!.complete(Unit)
        assertEquals(PickTrailing.Arrow, cardPickTrailing(harness.view))
    }

    @Test
    fun theLoadingRingOfAPickFieldIsTheRingOfFrame202_222InTheContainerOf24WithATrackInTheBorderColour() {
        val kind = com.accountingapp.app.theme.TEAL_FINANCE_CARD_FORM_PICK_SPINNER
        val spec = com.accountingapp.app.theme.tealFinanceSpinnerSpec(com.accountingapp.app.theme.tealFinanceColorScheme(dark = false), kind)

        assertEquals(androidx.compose.ui.unit.Dp(13.7143f), kind.box)
        assertEquals(androidx.compose.ui.unit.Dp(1.3714f), kind.ringWidth)
        assertEquals(androidx.compose.ui.unit.Dp(24f), kind.container)
        assertEquals(Color(0xFFD5E3DF), spec.track)
        assertEquals(Color(0xFF00796B), spec.arc)
    }

    @Test
    fun theBoundAccountSheetListsTheAccountsThatCanBeBoundByNameAndMarksTheChosenOne() {
        val harness = harness()

        assertEquals(
            listOf(CardSheetRow.Option(world.esun.id, "玉山銀行活存帳戶", false), CardSheetRow.Option(world.post.id, "郵局活存", false)),
            boundSheetRows(harness.view),
        )
        harness.actions.selectBound(world.post.id)
        assertEquals(
            listOf(CardSheetRow.Option(world.esun.id, "玉山銀行活存帳戶", false), CardSheetRow.Option(world.post.id, "郵局活存", true)),
            boundSheetRows(harness.view),
        )
        assertEquals("郵局活存", cardBoundValue(harness.view))
    }

    @Test
    fun theRewardAccountSheetShowsTheTwoGroupsWithTheirTitlesAndEachByName() {
        val harness = harness()
        harness.actions.setRewardRate("1.5")

        assertEquals(
            listOf(
                CardSheetRow.GroupTitle("新台幣帳戶"),
                CardSheetRow.Option(world.esun.id, "玉山銀行活存帳戶", false),
                CardSheetRow.Option(world.cash.id, "現金", false),
                CardSheetRow.Option(world.post.id, "郵局活存", false),
                CardSheetRow.GroupTitle("點數帳戶"),
                CardSheetRow.Option(world.points.id, "會員點數", false),
            ),
            rewardSheetRows(harness.view),
        )
    }

    @Test
    fun theRewardSheetLeavesOutAGroupWithoutAccountsAndMarksTheChosenAccountOfTheOtherGroup() {
        world.accountStore.archive(world.points)
        val harness = harness()
        harness.actions.setRewardRate("1.5")
        harness.actions.selectReward(world.cash.id)

        val rows = rewardSheetRows(harness.view)

        assertEquals(CardSheetRow.GroupTitle("新台幣帳戶"), rows.first())
        assertTrue(rows.none { it is CardSheetRow.GroupTitle && it.text == "點數帳戶" })
        assertEquals(CardSheetRow.Option(world.cash.id, "現金", true), rows.first { it is CardSheetRow.Option && it.id == world.cash.id })
        assertEquals(1, rows.count { it is CardSheetRow.Option && it.selected })
        assertEquals("現金", cardRewardValue(harness.view))
    }

    @Test
    fun anAccountThatTheChoiceHoldsButTheOptionsDoNotShowDrawsNoValue() {
        val harness = harness()

        assertEquals("", cardBoundValue(harness.view))
        assertEquals("", cardRewardValue(harness.view))
    }

    @Test
    fun withoutABindableAccountTheHintAndTheLinkDrawUnderTheDisabledBoundAccountField() {
        val harness = harness(formWorld = worldWithoutBindableAccount())

        assertEquals("尚無可綁定的帳戶，請先新增新台幣活存帳戶。", harness.view.noBindableHint)
        assertEquals("前往新增帳戶", harness.view.addAccountLinkLabel)
        assertFalse(harness.view.boundFieldEnabled)
        assertFalse(harness.view.canSave)
    }

    @Test
    fun theLinkLeavesTheFormForTheAddAccountFormOnlyWhenNoAccountCanBeBound() {
        val bindable = harness()
        bindable.actions.addAccountLink()
        assertTrue(bindable.links.isEmpty())

        val none = harness(formWorld = worldWithoutBindableAccount())
        none.actions.addAccountLink()
        assertEquals(listOf<FormLink>(FormLink.ToAddAccount), none.links)
    }

    // --- the amount (frames 200:67, 200:470, 200:520) ---

    @Test
    fun theInitialUnpaidAmountIsDrawnWithThousandsSeparatorsAsTheFramesShowIt() {
        fun drawn(text: String) = ThousandsSeparatorTransformation.filter(AnnotatedString(text)).text.text

        assertEquals("0", drawn("0"))
        assertEquals("2,000", drawn("2000"))
        assertEquals("1,000,000,000", drawn("1000000000"))
        assertEquals("1,000.5", drawn("1000.5"))
    }

    @Test
    fun aNewFormStartsWithZeroAsTheInitialUnpaidAmountAndSaveIsOff() {
        val harness = harness()

        assertEquals("0", harness.view.form.initialUnpaidText)
        assertEquals(SaveButtonLook.DISABLED, harness.view.saveLook)
    }

    // --- the frames of the form with values (200:67, 200:118, 200:164) ---

    @Test
    fun theFilledFormOfFrame200_67DrawsEveryValueAndSaveIsOn() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()

        val form = harness.view.form
        assertEquals("卡A", form.name)
        assertEquals("玉山銀行活存帳戶", cardBoundValue(harness.view))
        assertEquals("5", form.closingDayText)
        assertEquals("20", form.dueDayText)
        assertEquals("1.5", form.rewardRateText)
        assertEquals("現金", cardRewardValue(harness.view))
        assertEquals("2000", form.initialUnpaidText)
        assertEquals(SaveButtonLook.ENABLED, harness.view.saveLook)
    }

    @Test
    fun thePointsRewardWithoutAClosingDayOfFrame200_118DrawsNoDueDay() {
        val harness = harness()
        harness.actions.setName("卡B")
        harness.actions.selectBound(world.post.id)
        harness.actions.setRewardRate("1")
        harness.actions.selectReward(world.points.id)

        assertEquals("郵局活存", cardBoundValue(harness.view))
        assertEquals("會員點數", cardRewardValue(harness.view))
        assertFalse(CardFormRow.DueDay in cardFormRows(harness.view))
        assertEquals("", harness.view.form.closingDayText)
        assertEquals(SaveButtonLook.ENABLED, harness.view.saveLook)
    }

    @Test
    fun theEditFormOfFrame200_164IsFilledWithTheValuesOfTheCard() {
        val card = world.cardOfTheFrame()
        val harness = harness(card.id)

        val form = harness.view.form
        assertEquals("編輯信用卡", harness.view.title)
        assertEquals("卡A", form.name)
        assertEquals("玉山銀行活存帳戶", cardBoundValue(harness.view))
        assertEquals("5", form.closingDayText)
        assertEquals("20", form.dueDayText)
        assertEquals("1.5", form.rewardRateText)
        assertEquals("現金", cardRewardValue(harness.view))
        assertEquals("2000", form.initialUnpaidText)
        assertEquals(listOf(CardFormRow.Name, CardFormRow.BoundAccount, CardFormRow.ClosingDay, CardFormRow.DueDay, CardFormRow.RewardRate, CardFormRow.RewardAccount, CardFormRow.InitialUnpaid), cardFormRows(harness.view))
        assertTrue(harness.leaves.isEmpty())
    }

    // --- the validation frames (200:329, 200:372, 200:420, 200:470, 200:520) ---

    @Test
    fun theMessagesOfTheFramesShowUnderTheirFieldsAndSaveIsOff() {
        val harness = harness()
        harness.actions.setName("My Travel Rewards Platinum Card")
        harness.actions.touch(CardField.BoundAccount)
        assertEquals("名稱最多 20 字。", harness.view.errors[CardField.Name])
        assertEquals("請選擇綁定帳戶。", harness.view.errors[CardField.BoundAccount])
        assertEquals(SaveButtonLook.DISABLED, harness.view.saveLook)

        harness.actions.setName("卡A")
        harness.actions.selectBound(world.esun.id)
        harness.actions.setClosingDay("32")
        harness.actions.setDueDay("1.5")
        assertEquals("結帳日需為 1 到 31 的整數。", harness.view.errors[CardField.ClosingDay])
        assertEquals("繳款截止日需為 1 到 31 的整數。", harness.view.errors[CardField.DueDay])

        harness.actions.setClosingDay("")
        harness.actions.setRewardRate("120")
        harness.actions.touch(CardField.RewardAccount)
        assertEquals("回饋率需大於 0 且不超過 100。", harness.view.errors[CardField.RewardRate])
        assertEquals("請選擇回饋帳戶。", harness.view.errors[CardField.RewardAccount])

        harness.actions.setRewardRate("1.234")
        harness.actions.selectReward(world.cash.id)
        harness.actions.setInitialUnpaid("1000000000")
        assertEquals("回饋率至多兩位小數。", harness.view.errors[CardField.RewardRate])
        assertEquals("初始未繳金額需介於 0 與 999,999,999 之間。", harness.view.errors[CardField.InitialUnpaid])

        harness.actions.setRewardRate("0")
        harness.actions.setInitialUnpaid("1000.5")
        assertEquals("回饋率需大於 0 且不超過 100。", harness.view.errors[CardField.RewardRate])
        assertEquals("初始未繳金額需為整數。", harness.view.errors[CardField.InitialUnpaid])
        assertEquals(SaveButtonLook.DISABLED, harness.view.saveLook)
    }

    @Test
    fun aSelectThatWasOnlyOpenedAndLeftWithoutAChoiceShowsItsRequiredMessageAndAnUntouchedOneShowsNone() {
        val harness = harness()

        assertNull(harness.view.errors[CardField.BoundAccount])
        harness.actions.touch(CardField.BoundAccount)
        assertEquals("請選擇綁定帳戶。", harness.view.errors[CardField.BoundAccount])
        harness.actions.selectBound(world.esun.id)
        assertNull(harness.view.errors[CardField.BoundAccount])
    }

    // --- the way in (情境 進入頁面; frames 202:148, 202:158, 271:2) ---

    @Test
    fun anAddFormOpensBlankWithTheOptionsReadAndNoLeave() {
        val harness = harness()

        assertEquals("", harness.view.form.name)
        assertFalse(harness.view.cardLoading)
        assertFalse(harness.view.optionsLoading)
        assertNull(harness.view.optionsError)
        assertTrue(harness.leaves.isEmpty())
    }

    @Test
    fun anEditOfACardThatCannotBeReadReturnsToTheCardPageWithTheQueryFailure() {
        val card = world.cardOfTheFrame()
        world.cardStore.failReads = true
        val harness = harness(card.id)

        assertEquals(listOf(CardFormLeave("查詢失敗，請重新操作。", true, CardFormTarget.CardPage)), harness.leaves)
        assertEquals(CardFormDestination.CardPage(card.id), cardFormDestination(card.id, harness.leaves.single().target))
    }

    @Test
    fun anEditOfACardThatIsGoneReturnsToTheAccountListWithTheMessageOfFrame271_2() {
        val card = world.cardOfTheFrame()
        val harness = harness("no-such-card")

        assertEquals(listOf(CardFormLeave("編輯失敗，此信用卡已不存在。", true, CardFormTarget.Accounts)), harness.leaves)
        assertEquals(CardFormDestination.AccountList, cardFormDestination("no-such-card", harness.leaves.single().target))
        assertNull(world.cards.get("no-such-card"))
        assertNotNull(world.cards.get(card.id), "another card exists: the id decides, not an empty store")
    }

    @Test
    fun anEditOfAnArchivedCardReturnsToTheCardPageWithTheArchivedMessage() {
        val card = world.cardOfTheFrame()
        world.cards.archive(card.id)
        val harness = harness(card.id)

        assertEquals(listOf(CardFormLeave("編輯失敗，此信用卡(卡A)已封存，無法編輯。", true, CardFormTarget.CardPage)), harness.leaves)
    }

    @Test
    fun aFormThatCannotOpenItsModelReturnsOnceWithTheQueryFailure() {
        val screen = CardFormScreenState()
        val leaves = mutableListOf<CardFormLeave>()
        val actions = CardFormScreenActions(screen, CoroutineScope(Job() + Dispatchers.Unconfined), InlineRunner(), { _, _ -> }, { leaves += it }, { })

        runBlocking { actions.enter { throw IllegalStateException("database cannot open") } }

        assertEquals(listOf(CardFormLeave("查詢失敗，請重新操作。", true, null)), leaves)
        assertEquals(CardFormDestination.AccountList, cardFormDestination(null, null))
        assertEquals(CardFormDestination.CardPage("c1"), cardFormDestination("c1", null))
    }

    @Test
    fun theDestinationAfterTheFormIsThePageBeforeItUnlessTheModelNamesAnother() {
        assertEquals(CardFormDestination.AccountList, cardFormDestination(null, null))
        assertEquals(CardFormDestination.CardPage("c1"), cardFormDestination("c1", null))
        assertEquals(CardFormDestination.CardPage("c1"), cardFormDestination("c1", CardFormTarget.CardPage))
        assertEquals(CardFormDestination.AccountList, cardFormDestination("c1", CardFormTarget.Accounts))
        assertEquals(CardFormDestination.AccountList, cardFormDestination(null, CardFormTarget.Accounts))
    }

    // --- the options (情境 帳戶選項讀取失敗, 重試) ---

    @Test
    fun aFailedOptionsReadKeepsTheFormAndTheRetryReadsAgainWhenItWorks() {
        world.accountStore.failReads = true
        val harness = harness()
        harness.actions.setName("卡A")

        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)
        assertEquals("卡A", harness.view.form.name)
        assertFalse(harness.view.canSave)

        world.accountStore.failReads = false
        harness.actions.retry()

        assertNull(harness.view.optionsError)
        assertEquals(2, boundSheetRows(harness.view).size)
        assertEquals("卡A", harness.view.form.name)
    }

    @Test
    fun aRetryThatFailsAgainShowsTheMessageAgainAndTheRetryDoesNothingWhenNothingFailed() {
        world.accountStore.failReads = true
        val harness = harness()

        harness.actions.retry()
        assertEquals("查詢失敗，請重新操作。", harness.view.optionsError)

        val fine = harness()
        val before = fine.view
        fine.actions.retry()
        assertEquals(before, fine.view)
    }

    // --- cancel, the back arrow and the system back key (情境 點擊取消; frame 202:363) ---

    @Test
    fun aFormThatWasNotChangedLeavesAtOnceWithNoMessageAndLeavesOnlyOnce() {
        val harness = harness()

        harness.actions.cancel()
        harness.actions.cancel()

        assertEquals(listOf(CardFormLeave(null, false, null)), harness.leaves)
    }

    @Test
    fun aChangedFormShowsTheDiscardDialogWhoseCancelKeepsTheInputAndWhoseConfirmLeaves() {
        val harness = harness()
        harness.actions.setName("卡A")

        harness.actions.cancel()
        assertTrue(harness.view.discardDialogOpen)
        assertTrue(harness.leaves.isEmpty())

        harness.actions.cancelDiscard()
        assertFalse(harness.view.discardDialogOpen)
        assertEquals("卡A", harness.view.form.name)
        assertTrue(harness.leaves.isEmpty())

        harness.actions.cancel()
        harness.actions.confirmDiscard()
        assertEquals(listOf(CardFormLeave(null, false, null)), harness.leaves)
        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    @Test
    fun anEditThatChangedNothingLeavesAtOnceAndAnEditThatChangedAFieldAsksFirst() {
        val card = world.cardOfTheFrame()
        val unchanged = harness(card.id)
        unchanged.actions.cancel()
        assertEquals(listOf(CardFormLeave(null, false, null)), unchanged.leaves)

        val changed = harness(card.id)
        changed.actions.setName("卡B")
        changed.actions.cancel()
        assertTrue(changed.view.discardDialogOpen)
        assertTrue(changed.leaves.isEmpty())
    }

    @Test
    fun theDiscardDialogHasTheTextsOfTheDocument() {
        assertEquals("捨棄變更", CardFormTexts.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", CardFormTexts.DISCARD_BODY)
        assertEquals("取消", CardFormTexts.DISCARD_CANCEL)
        assertEquals("確認", CardFormTexts.DISCARD_CONFIRM)
    }

    // --- the save (情境 點擊儲存) ---

    @Test
    fun aSavedNewCardLeavesWithTheSuccessMessageAndTheCardIsStoredWithTheValuesOfTheForm() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()

        harness.actions.save()

        assertEquals(listOf(CardFormLeave("新增成功，信用卡(卡A)已建立。", false, null)), harness.leaves)
        val card = storedCard()
        assertEquals("卡A", card.name)
        assertEquals(world.esun.id, card.boundAccountId)
        assertEquals(5, card.closingDay)
        assertEquals(20, card.dueDay)
        assertEquals(RewardRate.parse("1.5"), card.rewardRate)
        assertEquals(world.cash.id, card.rewardAccountId)
        assertEquals(2_000, card.initialUnpaid)
        assertTrue(harness.messages.isEmpty())
    }

    @Test
    fun aSavedEditLeavesWithTheUpdatedMessageAndTheCardKeepsItsIdAndShowsTheNewName() {
        val card = world.cardOfTheFrame()
        val harness = harness(card.id)
        harness.actions.setName("卡A2")

        harness.actions.save()

        assertEquals(listOf(CardFormLeave("儲存成功，信用卡(卡A2)已更新。", false, null)), harness.leaves)
        assertEquals("卡A2", world.cards.get(card.id)!!.name)
        assertEquals(1, world.cards.list(includeArchived = true).size)
    }

    @Test
    fun aClearedClosingDayStoresNoDueDayAndAClearedRewardRateStoresNoRewardAccount() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()
        harness.actions.setClosingDay("")
        harness.actions.setRewardRate("")

        harness.actions.save()

        val card = storedCard()
        assertNull(card.closingDay)
        assertNull(card.dueDay)
        assertNull(card.rewardRate)
        assertNull(card.rewardAccountId)
    }

    @Test
    fun aDuplicateNameStaysOnTheFormKeepsTheInputAndShowsTheMessageUnderTheName() {
        world.cardOfTheFrame()
        val harness = harness()
        harness.fillTheCardOfFrame200_67()

        harness.actions.save()

        assertTrue(harness.leaves.isEmpty())
        assertEquals("此信用卡名稱已存在。", harness.view.errors[CardField.Name])
        assertEquals("卡A", harness.view.form.name)
        assertEquals("2000", harness.view.form.initialUnpaidText)
        assertFalse(harness.view.saving)
        assertTrue(harness.messages.isEmpty())
        assertEquals(1, world.cards.list(includeArchived = true).size)
    }

    @Test
    fun aFailedWriteStaysOnTheFormShowsTheErrorMessageAndASecondTapSavesIt() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()
        world.cardStore.failSaves = true

        harness.actions.save()

        assertTrue(harness.leaves.isEmpty())
        assertEquals(listOf("儲存失敗，請重新操作。" to true), harness.messages)
        assertFalse(harness.view.saving)
        assertEquals("卡A", harness.view.form.name)
        assertEquals(SaveButtonLook.ENABLED, harness.view.saveLook)

        world.cardStore.failSaves = false
        harness.actions.save()

        assertEquals(listOf(CardFormLeave("新增成功，信用卡(卡A)已建立。", false, null)), harness.leaves)
    }

    @Test
    fun theSameFailureTextShowsAgainOnASecondFailedTap() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()
        world.cardStore.failSaves = true

        harness.actions.save()
        harness.actions.save()

        assertEquals(listOf("儲存失敗，請重新操作。" to true, "儲存失敗，請重新操作。" to true), harness.messages)
    }

    @Test
    fun anAccountArchivedSinceTheChoiceStaysOnTheFormClearsThatFieldAndShowsTheMessageOfFrame200_679() {
        val harness = harness()
        harness.fillTheCardOfFrame200_67()
        world.accountStore.archive(world.esun)

        harness.actions.save()

        assertTrue(harness.leaves.isEmpty())
        assertEquals(listOf("儲存失敗，帳戶(玉山銀行活存帳戶)已封存，請重新選擇。" to true), harness.messages)
        assertNull(harness.view.form.boundAccountId)
        assertEquals("", cardBoundValue(harness.view))
        assertEquals("卡A", harness.view.form.name)
        assertEquals("20", harness.view.form.dueDayText)
        assertEquals(SaveButtonLook.DISABLED, harness.view.saveLook)
    }

    @Test
    fun anEditOfACardThatWasArchivedMeanwhileReturnsToTheCardPageWithTheMessageOfFrame202_87() {
        val card = world.cardOfTheFrame()
        val harness = harness(card.id)
        harness.actions.setName("卡A2")
        world.cards.archive(card.id)

        harness.actions.save()

        assertEquals(listOf(CardFormLeave("儲存失敗，此信用卡(卡A)已封存，無法編輯。", true, CardFormTarget.CardPage)), harness.leaves)
        assertEquals("卡A", world.cards.get(card.id)!!.name)
    }

    @Test
    fun theMaskShowsAtOnceWhileTheWriteWaitsAndASecondTapStartsNothing() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        harness.fillTheCardOfFrame200_67()
        val callsBefore = gated.calls
        gated.gate = CompletableDeferred()

        harness.actions.save()
        assertTrue(harness.view.saving)
        harness.actions.save()
        harness.actions.cancel()
        harness.actions.setName("卡Z")

        assertEquals(callsBefore + 1, gated.calls)
        assertEquals("卡A", harness.view.form.name)
        assertTrue(harness.leaves.isEmpty())
        gated.gate!!.complete(Unit)

        assertEquals(listOf(CardFormLeave("新增成功，信用卡(卡A)已建立。", false, null)), harness.leaves)
        assertEquals(1, world.cards.list(includeArchived = true).size)
    }

    @Test
    fun aTapOnSaveOfAFormThatCannotBeSavedStartsNothing() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        val callsBefore = gated.calls

        harness.actions.save()

        assertEquals(callsBefore, gated.calls)
        assertFalse(harness.view.saving)
        assertTrue(world.cards.list(includeArchived = true).isEmpty())
    }

    // --- the page of the form (snackbar, keyboard) ---

    @Test
    fun theCardFormIsAFormPageThatTakesTheKeyboardAndDrawsTheSnackbarAboveTheButtonRow() {
        assertEquals(72, snackbarPlacement(PageKind.CardForm).bottomOffsetDp)
    }

    // --- the redraw after an edit ---

    private fun CardFormView.line() =
        "${form.name}|${errors[CardField.Name]}|${cardBoundValue(this)}|${cardFormRows(this).size}|${form.initialUnpaidText}|$canSave"

    @Test
    fun theFormDrawsAgainAfterEachEditAndAStepThatLeavesTheViewEqualDrawsNothingNew() {
        val harness = harness()
        val drawn = mutableListOf<String>()

        withComposition(draw = { harness.screen.view?.let { drawn += it.line() } }) { nextFrame ->
            harness.actions.setName("卡A")
            nextFrame()
            harness.actions.selectBound(world.esun.id)
            nextFrame()
            harness.actions.setClosingDay("5")
            nextFrame()
            harness.actions.setName("卡A")
            nextFrame()
            harness.actions.setInitialUnpaid("2000")
            nextFrame()
            harness.actions.setName("My Travel Rewards Platinum Card")
            nextFrame()
        }

        assertEquals(
            listOf(
                "|null||5|0|false",
                "卡A|null||5|0|false",
                "卡A|null|玉山銀行活存帳戶|5|0|true",
                "卡A|null|玉山銀行活存帳戶|6|0|true",
                "卡A|null|玉山銀行活存帳戶|6|2000|true",
                "My Travel Rewards Platinum Card|名稱最多 20 字。|玉山銀行活存帳戶|6|2000|false",
            ),
            drawn,
        )
    }

    @Test
    fun theViewAfterTheSaveMaskAndAfterAFailedSaveDrawsAgainWithTheMaskAndThenWithoutIt() {
        val gated = GatedRunner()
        val harness = harness(runner = gated)
        harness.fillTheCardOfFrame200_67()
        world.cardStore.failSaves = true
        val drawn = mutableListOf<Boolean>()

        withComposition(draw = { harness.screen.view?.let { drawn += it.saving } }) { nextFrame ->
            gated.gate = CompletableDeferred()
            harness.actions.save()
            nextFrame()
            gated.gate!!.complete(Unit)
            nextFrame()
        }

        assertEquals(listOf(false, true, false), drawn)
    }

    private fun CoroutineScope.launchEnter(block: suspend () -> Unit) {
        launch { block() }
    }
}

/**
 * The page 新增信用卡 and 編輯信用卡 as a phone draws them (frames 200:28 to 202:363, 202:423, 202:520 of `CardFormScreen.kt`), reached with
 * the taps of a user: the button 新增信用卡 of the account list, the icon 編輯 of the card page, the sheets of the two pick fields, and the
 * return to the page before the form.
 */
class CardFormLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "新增信用卡", "編輯信用卡", "返回", "名稱 *", "綁定帳戶 *", "結帳日", "繳款截止日", "回饋率", "回饋帳戶 *", "初始未繳金額", "取消", "儲存", "重試",
        "選擇綁定帳戶", "選擇回饋帳戶", "新台幣帳戶", "點數帳戶", "前往新增帳戶", "新增帳戶", "新增信用卡", "捨棄變更", "確認",
    )

    /** A message under a field (an error or a hint) may take more than one line. */
    private val messages = setOf("*。", "尚無可綁定的帳戶*")

    private fun seedAccounts(s: AccountingServices, bound: String = "玉山銀行活存帳戶") {
        s.accounts.create(bound, AccountType.CURRENT, 0)
        s.accounts.create("郵局活存", AccountType.CURRENT, 0)
        s.accounts.create("會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)
    }

    private fun openAddForm() {
        open()
        tab("帳戶")
        waitFor("新增信用卡")
        settle()
        tap("新增信用卡")
        waitFor("名稱 *")
        settle()
    }

    @Test
    fun theButtonAddCardOfTheAccountListOpensTheBlankFormWithTheButtonsOnOneRow() {
        seed { seedAccounts(it) }
        openAddForm()

        val page = check("blank", Allowed(wraps = messages), tight)

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        assertTrue(page.textsOf("新增信用卡").isNotEmpty())
        assertTrue(page.textsOf("請輸入信用卡名稱").isNotEmpty())
        assertTrue(page.textsOf("選填，1 至 31").isNotEmpty())
        assertTrue(page.textsOf("結帳日").isNotEmpty() && page.textsOf("繳款截止日").isEmpty())
        assertTrue(page.textsOf("回饋率").isNotEmpty() && page.textsOf("回饋帳戶 *").isEmpty())
        if (designFont) {
            // Frame 200:28: the buttons are 40 high, as wide as each other, and end 16 above the page bottom; each field box is 60 high.
            assertEquals(page.control("取消").rect.width, page.control("儲存").rect.width)
            assertEquals(40f, page.control("儲存").rect.height)
            assertEquals(phone.heightDp - 16f, page.control("儲存").rect.bottom)
        }
    }

    @Test
    fun theAccountListDrawsTheOutlinedButtonAddCardWithTheSizeOfFrame218_140AndKeepsTheRowOfTheToggleAndTheButtonAddAccount() {
        seed { seedAccounts(it) }
        open()
        tab("帳戶")
        waitFor("新增信用卡")
        settle()

        val page = check("account list", tight = setOf("帳戶", "顯示已封存", "新增帳戶", "新增信用卡", "編輯", "封存") + BOTTOM_BAR)

        val account = page.control("新增帳戶").rect
        val card = page.control("新增信用卡").rect
        assertTrue(card.left >= 16f && card.right <= phone.widthDp - 16f, "the button is inside the page margins")
        assertTrue(card.top >= account.top, "the button 新增信用卡 is not above 新增帳戶")
        if (!largestFont) assertOneRow("toggle and add account", page.text("顯示已封存").laidOut, account)
        if (designFont) {
            // Frame 218:140: 40 high, 24 + icon 18 + 8 + the five characters of the label (70) + 24 = 144, drawn 146 wide with its border.
            assertEquals(40f, card.height)
            assertTrue(card.width in 144f..146f, "the width of the button is ${card.width}")
            assertEquals(130f, account.width)
        }
    }

    @Test
    fun theDueDayAndTheRewardAccountShowAfterTheClosingDayAndTheRewardRateHaveAValue() {
        seed { seedAccounts(it) }
        openAddForm()

        type("結帳日", "5")
        waitFor("繳款截止日")
        type("回饋率", "1.5")
        waitFor("回饋帳戶 *")
        settle()
        val filled = audit()

        assertTrue(filled.textsOf("繳款截止日").isNotEmpty())
        assertTrue(filled.textsOf("回饋帳戶 *").isNotEmpty())
        check("filled", Allowed(wraps = messages), tight)
        type("結帳日", "")
        waitUntilGone("繳款截止日")
        type("回饋率", "")
        waitUntilGone("回饋帳戶 *")
        assertTrue(audit().textsOf("繳款截止日").isEmpty())
        assertTrue(audit().textsOf("回饋帳戶 *").isEmpty())
    }

    @Test
    fun theBoundAccountSheetShowsItsTitleAndTheAccountsAndTheChoiceFillsTheField() {
        seed { seedAccounts(it) }
        openAddForm()

        tap("綁定帳戶 *")
        waitFor("選擇綁定帳戶")
        settle()
        val sheet = check("bound sheet", Allowed(wraps = messages), setOf("選擇綁定帳戶", "玉山銀行活存帳戶", "郵局活存"), top = true)
        assertTrue(sheet.textsOf("玉山銀行活存帳戶").isNotEmpty() && sheet.textsOf("郵局活存").isNotEmpty())
        assertTrue(sheet.textsOf("會員點數").isEmpty())

        tapTop("郵局活存")
        settle()
        assertTrue(audit().textsOf("郵局活存").isNotEmpty())
        assertTrue(audit().textsOf("選擇綁定帳戶").isEmpty())
    }

    @Test
    fun theRewardAccountSheetShowsTheTwoGroups() {
        seed { seedAccounts(it) }
        openAddForm()
        type("回饋率", "1.5")
        waitFor("回饋帳戶 *")

        tap("回饋帳戶 *")
        waitFor("選擇回饋帳戶")
        settle()

        val sheet = check("reward sheet", Allowed(wraps = messages), setOf("選擇回饋帳戶", "新台幣帳戶", "點數帳戶", "會員點數"), top = true)
        assertTrue(sheet.textsOf("新台幣帳戶").isNotEmpty() && sheet.textsOf("點數帳戶").isNotEmpty())
        assertTrue(sheet.textsOf("會員點數").isNotEmpty())
        val cash = sheet.textsOf("郵局活存").first().box
        val title = sheet.textsOf("點數帳戶").first().box
        assertTrue(cash.bottom <= title.top, "the cash group is above the title of the points group")
    }

    @Test
    fun aSheetThatIsClosedWithoutAChoiceShowsTheRequiredMessageUnderItsField() {
        seed { seedAccounts(it) }
        openAddForm()
        type("回饋率", "1.5")
        waitFor("回饋帳戶 *")

        tap("綁定帳戶 *")
        waitFor("選擇綁定帳戶")
        settle()
        assertTrue(audit().textsOf("請選擇綁定帳戶。").isEmpty(), "no message before the field was left")
        tap("Close sheet")
        waitFor("請選擇綁定帳戶。")
        assertTrue(audit().textsOf("選擇綁定帳戶").isEmpty(), "the sheet is closed")

        tap("回饋帳戶 *")
        waitFor("選擇回饋帳戶")
        settle()
        assertTrue(audit().textsOf("請選擇回饋帳戶。").isEmpty(), "no message before the field was left")
        tap("Close sheet")
        waitFor("請選擇回饋帳戶。")
        check("required messages", Allowed(wraps = messages), tight)
    }

    @Test
    fun withoutABindableAccountTheHintAndTheLinkShow() {
        openAddForm()

        val page = check("no bindable", Allowed(wraps = messages), tight + "尚無可綁定的帳戶，請先新增新台幣活存帳戶。")

        assertTrue(page.textsOf("尚無可綁定的帳戶，請先新增新台幣活存帳戶。").isNotEmpty())
        assertTrue(page.controlsOf("前往新增帳戶").isNotEmpty())
    }

    @Test
    fun theHintAndTheLinkStandWhereFrame202_320DrawsThem() {
        openAddForm()

        val page = audit()

        if (designFont) {
            // Frame 202:320: the field box 148 to 208, the hint line 212 to 230 (4 under the box), the link line 234 to 255 (4 under the hint),
            // and the next field 16 under the link: 271.
            val hint = page.textsOf("尚無可綁定的帳戶，請先新增新台幣活存帳戶。").first().laidOut
            val link = page.control("前往新增帳戶").rect
            assertEquals(212f, hint.top)
            // The text of the link is 20 high inside its 21 high line, so its top is 234 or 235 by the rounding of the half pixel.
            assertTrue(link.top in 234f..235f, "the link top ${link.top}")
            assertEquals(255f, link.bottom)
            assertEquals(271f, page.control("結帳日 選填，1 至 31").rect.top)
        }
        assertTrue(page.controlsOf("前往新增帳戶").isNotEmpty())
    }

    @Test
    fun aFormWithValidationMessagesShowsEachMessageWholeUnderItsField() {
        seed { seedAccounts(it) }
        openAddForm()
        type("名稱 *", "My Travel Rewards Platinum Card")
        type("結帳日", "32")
        waitFor("繳款截止日")
        type("繳款截止日", "1.5")
        type("回饋率", "1.234")
        waitFor("回饋帳戶 *")
        type("初始未繳金額", "1000000000")
        waitFor("初始未繳金額需介於 0 與 999,999,999 之間。")
        settle()

        val page = check("messages", Allowed(wraps = messages), tight)

        listOf(
            "名稱最多 20 字。", "結帳日需為 1 到 31 的整數。", "繳款截止日需為 1 到 31 的整數。", "回饋率至多兩位小數。",
            "初始未繳金額需介於 0 與 999,999,999 之間。",
        ).forEach { message -> assertTrue(page.textsOf(message).isNotEmpty(), "the message [$message] shows") }
        assertTrue(page.controlsOf("儲存").isNotEmpty())
    }

    @Test
    fun theLinkOpensTheAddAccountFormAndTheAccountFormReturnsToTheAccountList() {
        openAddForm()

        tap("前往新增帳戶")
        waitFor("類型 *")
        settle()
        tap("取消")
        waitFor("顯示已封存")
        settle()

        assertTrue(audit().textsOf("顯示已封存").isNotEmpty())
        assertTrue(audit().textsOf("名稱 *").isEmpty())
    }

    @Test
    fun withTheLongestNamesNoPartIsCutOrOverlapped() {
        seed { s ->
            s.accounts.create(Longest.ACCOUNT_A, AccountType.CURRENT, 0)
            s.accounts.create(Longest.ACCOUNT_B, AccountType.CURRENT, 0)
        }
        openAddForm()
        type("名稱 *", "國泰世華銀行信用卡自動扣款專用卡甲乙")
        pick("綁定帳戶 *", Longest.ACCOUNT_A)
        type("回饋率", "100")
        waitFor("回饋帳戶 *")
        pick("回饋帳戶 *", Longest.ACCOUNT_B)

        // The value of a pick field may take a second line.
        check("longest", Allowed(wraps = messages + setOf(Longest.ACCOUNT_A, Longest.ACCOUNT_B)), tight)
    }

    @Test
    fun theDiscardDialogShowsItsTextAndButtonsWhole() {
        seed { seedAccounts(it) }
        openAddForm()
        type("名稱 *", "卡A")
        tap("取消")
        waitFor("捨棄變更")

        val dialog = check("discard dialog", Allowed(wraps = messages + "尚有未儲存的變更*"), setOf("捨棄變更", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
    }

    @Test
    fun aSavedNewCardReturnsToTheAccountListWithTheMessageAndTheCardRow() {
        seed { seedAccounts(it) }
        openAddForm()
        type("名稱 *", "卡A")
        pick("綁定帳戶 *", "玉山銀行活存帳戶")
        tap("儲存")
        waitFor("新增成功，信用卡(卡A)已建立。")
        waitFor("顯示已封存")
        settle()

        val list = audit()
        assertTrue(list.textsOf("新增成功，信用卡(卡A)已建立。").isNotEmpty())
        assertTrue(list.textsOf("卡A").isNotEmpty(), "the list shows the new card row")
    }

    @Test
    fun anEditOpensFilledFromTheCardPageAndASaveReturnsToTheCardPageThatDrawsTheNewName() {
        seed { s ->
            seedAccounts(s)
            val esun = s.accounts.list(includeArchived = false).first { it.name == "玉山銀行活存帳戶" }
            s.cards.create(CardDraft("卡A", esun.id, closingDay = 5, dueDay = 20, initialUnpaid = 2_000))
        }
        open()
        tab("帳戶")
        waitFor("卡A")
        settle()
        tap("卡A")
        waitFor("紀錄清單")
        settle()
        tap("編輯")
        waitFor("編輯信用卡")
        waitFor("名稱 *")
        settle()

        val form = check("edit", Allowed(wraps = messages), tight)
        assertTrue(form.textsOf("玉山銀行活存帳戶").isNotEmpty())
        assertTrue(form.textsOf("2,000").isNotEmpty())
        assertTrue(form.textsOf("5").isNotEmpty() && form.textsOf("20").isNotEmpty())

        type("名稱 *", "卡A2")
        tap("儲存")
        waitFor("儲存成功，信用卡(卡A2)已更新。")
        waitFor("紀錄清單")
        settle()

        val page = audit()
        assertTrue(page.textsOf("卡A2").isNotEmpty(), "the card page draws the new name")
        assertTrue(page.textsOf("卡A").isEmpty(), "the old name is gone from the card page")
    }

    /** The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws), saved as a picture. */
    private fun drawWindow(name: String): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/reports/layout-audit/CardFormLayoutTest/pictures/${"$name $phone".replace(Regex("[^A-Za-z0-9._-]+"), "_")}.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun assertColoursOfTheForm(dark: Boolean, background: Color, surface: Color, accent: Color) {
        seed { seedAccounts(it) }
        open(dark)
        tab("帳戶")
        waitFor("新增信用卡")
        settle()
        tap("新增信用卡")
        waitFor("名稱 *")
        type("名稱 *", "卡A")
        pick("綁定帳戶 *", "玉山銀行活存帳戶")
        type("回饋率", "1.5")
        waitFor("回饋帳戶 *")
        pick("回饋帳戶 *", "會員點數")
        settle()

        val page = audit()
        val density = compose.density.density
        val bitmap = drawWindow(if (dark) "form dark" else "form light")
        val bar = page.text("新增信用卡").box
        val saveRect = page.control("儲存").rect
        // The pixel left of the fields is the page, the pixel in the top bar left of its back arrow is the surface, the filled 儲存 is the accent colour.
        assertEquals(background.toArgb(), bitmap.getPixel((4 * density).toInt(), (100 * density).toInt()), "the page background")
        assertEquals(surface.toArgb(), bitmap.getPixel((4 * density).toInt(), ((bar.top + bar.bottom) / 2 * density).toInt()), "the fill of the top bar")
        assertEquals(accent.toArgb(), bitmap.getPixel(((saveRect.left + 8) * density).toInt(), ((saveRect.top + saveRect.bottom) / 2 * density).toInt()), "the fill of 儲存")
    }

    @Test
    fun theFormUnderTheLightSchemeDrawsTheBackgroundTheBarAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheForm(dark = false, background = Color(0xFFF4FAF8), surface = Color(0xFFFFFFFF), accent = Color(0xFF00796B))
    }

    @Test
    fun theFormUnderTheDarkSchemeDrawsTheBackgroundTheBarAndTheSaveButtonOfStyleJson() {
        assertColoursOfTheForm(dark = true, background = Color(0xFF0F1514), surface = Color(0xFF18211F), accent = Color(0xFF4FD8C4))
    }

    @Test
    fun theCardFormInTheDarkThemeShowsTheSameFieldsWhole() {
        seed { seedAccounts(it) }
        open(dark = true)
        tab("帳戶")
        waitFor("新增信用卡")
        settle()
        tap("新增信用卡")
        waitFor("名稱 *")
        settle()

        check("blank dark", Allowed(wraps = messages), tight)
    }
}

/**
 * The form content as the Compose runtime draws it, with a model held in a state that a test chooses (the saving mask, the discard dialog,
 * the system back key). The layout tests cannot hold a save or reach the dialog button of a model state by themselves; these tests draw
 * the content that [CardFormScreen] draws, over the same actions.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class CardFormContentTest {
    private val phone = Phones.narrow(1f)

    @get:Rule(order = 0)
    val device = PhoneRule(phone)

    @get:Rule(order = 1)
    val compose = createComposeRule()

    private val world = FormWorld()
    private val leaves = mutableListOf<CardFormLeave>()
    private val screen = CardFormScreenState()
    private val gated = object : BlockingRunner {
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun <T> run(block: () -> T): T {
            gate?.await()
            return block()
        }
    }
    private val actions = CardFormScreenActions(
        screen, CoroutineScope(Job() + Dispatchers.Unconfined), gated, { _, _ -> }, { leaves += it }, { },
    )

    /** The colour scheme that the form is drawn with, read inside the theme. */
    private lateinit var scheme: ColorScheme

    /** True: the content draws the form without the saving mask and the dialog (the reference frame of the mask test). */
    private var withoutMask by mutableStateOf(false)

    private fun show(editId: String? = null) {
        runBlocking { actions.enter { world.model(editId) } }
        compose.setContent {
            AccountingAppTheme {
                scheme = MaterialTheme.colorScheme
                if (withoutMask) Box(Modifier.fillMaxSize()) { CardFormBody(editId, screen, actions) } else CardFormContent(editId, screen, actions)
            }
        }
        compose.waitForIdle()
    }

    private fun fullWindowControls(unmerged: Boolean = false) = compose.onAllNodes(hasClickAction(), useUnmergedTree = unmerged).fetchSemanticsNodes().filter {
        it.boundsInRoot.width >= phone.widthDp * compose.density.density && it.boundsInRoot.height >= phone.heightDp * compose.density.density
    }

    @Test
    fun theSavingMaskCoversTheWholeWindowWhileTheSaveRunsAndIsGoneBeforeAndAfter() {
        show()
        actions.setName("卡A")
        actions.selectBound(world.esun.id)
        compose.waitForIdle()
        assertEquals(0, fullWindowControls().size, "no mask before the save")

        gated.gate = CompletableDeferred()
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()
        assertEquals(1, fullWindowControls().size, "the mask covers the window while the write waits")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(listOf(CardFormLeave("新增成功，信用卡(卡A)已建立。", false, null)), leaves)
    }

    /** The window drawn into a bitmap (the capture of the compose test waits for a frame that this test environment never draws). */
    private fun drawnWindow(): Bitmap {
        val view = (compose as AndroidComposeTestRule<*, *>).activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    private fun assertPixelNear(expected: Color, actual: Int, message: String) {
        val a = Color(actual)
        val ok = abs(expected.red - a.red) <= 2 / 255f && abs(expected.green - a.green) <= 2 / 255f && abs(expected.blue - a.blue) <= 2 / 255f
        assertTrue(ok, "$message: expected $expected, drawn ${Integer.toHexString(actual)}")
    }

    /**
     * The drawn pixel is one of [colours] or a blend of them (a point of the polygon between them, found on a segment between two of them or
     * inside the triangle that three of them span), within the tolerance of [assertPixelNear]. A colour of another source, such as red, fails.
     */
    private fun assertPixelOnSpinnerColours(colours: List<Color>, actual: Int, message: String) {
        val a = Color(actual)
        val p = floatArrayOf(a.red, a.green, a.blue)
        val corners = colours.map { floatArrayOf(it.red, it.green, it.blue) }
        val tolerance = 2 / 255f
        fun near(q: FloatArray) = (0..2).all { abs(p[it] - q[it]) <= tolerance }
        // A blend of two colours (the edge of the arc or of the track), at steps of 1/64 of the way between them.
        val onASegment = corners.indices.any { i ->
            corners.indices.any { j ->
                j > i && (0..64).any { step -> near(FloatArray(3) { corners[i][it] + (corners[j][it] - corners[i][it]) * step / 64f }) }
            }
        }
        // A blend of the three (the pixel where the end of the arc meets the track at the edge of the ring), on a grid of the triangle.
        val inTheTriangle = corners.size == 3 && (0..32).any { u -> (0..32 - u).any { v ->
            near(FloatArray(3) { corners[0][it] + (corners[1][it] - corners[0][it]) * u / 32f + (corners[2][it] - corners[0][it]) * v / 32f })
        } }
        assertTrue(onASegment || inTheTriangle, "$message: expected the surface or a blend with the ring colours $colours, drawn ${Integer.toHexString(actual)}")
    }

    private fun descendantsOf(node: SemanticsNode): List<SemanticsNode> = node.children.flatMap { listOf(it) + descendantsOf(it) }

    @Test
    fun theSavingMaskHoldsOnlyOneSpinnerInTheMiddleAndNothingElse() {
        show()
        actions.setName("卡A")
        actions.selectBound(world.esun.id)
        compose.waitForIdle()
        gated.gate = CompletableDeferred()
        compose.runOnUiThread { actions.save() }
        compose.waitForIdle()

        val density = compose.density.density
        val window = fullWindowControls(unmerged = true)
        assertEquals(1, window.size, "one mask covers the window")
        val mask = window.single()
        val inside = descendantsOf(mask)
        val spinners = inside.filter { SemanticsProperties.ProgressBarRangeInfo in it.config }
        assertEquals(1, spinners.size, "the mask holds one spinner")
        assertEquals(1, rings().size, "no other spinner is drawn on the form while the write waits")
        assertTrue(inside.none { SemanticsProperties.Text in it.config || SemanticsProperties.EditableText in it.config }, "the mask holds no text")
        assertTrue(inside.none { SemanticsProperties.ContentDescription in it.config }, "the mask holds no label")
        assertTrue(inside.none { SemanticsActions.OnClick in it.config }, "the mask holds no button")
        val ring = spinners.single().boundsInRoot // the spinner box, read before the mask leaves the tree
        assertTrue(ring.width <= 56 * density && ring.height <= 56 * density, "the spinner fits in the 56 dp circle")
        assertEquals(mask.boundsInRoot.center.x, ring.center.x, 1f, "the spinner is in the middle across")
        assertEquals(mask.boundsInRoot.center.y, ring.center.y, 1f, "the spinner is in the middle down")

        // The drawn window: a part of the mask without semantics (an icon without a description, a box, a shape) shows only in the pixels.
        // The reference is the same form in the same state of the save, drawn without the mask. Outside the white circle every pixel of the mask
        // frame is the reference pixel under the scrim; inside it, outside the spinner box, every pixel is the surface; inside the spinner box
        // every pixel is the surface or a blend of the surface, the arc, and the track colours of the spinner (nothing else is drawn there).
        val during = drawnWindow()
        val centre = mask.boundsInRoot.center // read before the mask leaves the tree
        withoutMask = true
        compose.waitForIdle()
        val before = drawnWindow()
        withoutMask = false
        compose.waitForIdle()
        assertEquals(before.width to before.height, during.width to during.height, "the window keeps its size")
        val scrim = tealFinanceScrimColor(scheme)
        val radius = 28 * density
        val margin = 2f
        var checkedOutside = 0
        var checkedInside = 0
        var checkedSpinnerBox = 0
        val spinner = tealFinanceSpinnerSpec(scheme, TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER) // the kind that CardFormContent gives to BusyScrim
        for (y in 0 until during.height) for (x in 0 until during.width) {
            val distance = hypot(x + 0.5f - centre.x, y + 0.5f - centre.y)
            val where = "pixel ($x, $y)"
            if (distance >= radius + margin) {
                assertPixelNear(scrim.compositeOver(Color(before.getPixel(x, y))), during.getPixel(x, y), "$where outside the circle is the form under the scrim")
                checkedOutside++
            } else if (distance <= radius - margin) {
                val inSpinnerBox = x + 0.5f in (ring.left - margin)..(ring.right + margin) && y + 0.5f in (ring.top - margin)..(ring.bottom + margin)
                if (inSpinnerBox) {
                    assertPixelOnSpinnerColours(listOf(scheme.surface, spinner.arc, spinner.track), during.getPixel(x, y), "$where in the spinner box")
                    checkedSpinnerBox++
                } else {
                    assertPixelNear(scheme.surface, during.getPixel(x, y), "$where inside the circle and outside the spinner is the surface")
                    checkedInside++
                }
            }
        }
        assertTrue(checkedOutside > 0.8 * during.width * during.height, "the check covers the form: $checkedOutside pixels")
        assertTrue(checkedInside > 0, "the check covers the circle: $checkedInside pixels")
        assertTrue(checkedSpinnerBox > 0, "the check covers the spinner box: $checkedSpinnerBox pixels")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()
    }

    @Test
    fun theButtonConfirmOfTheDiscardDialogLeavesTheFormAndTheButtonCancelKeepsIt() {
        show()
        actions.setName("卡A")
        compose.runOnUiThread { actions.cancel() }
        compose.waitForIdle()

        compose.onAllNodes(hasClickAction() and hasText("取消")).onLast().performClick()
        compose.waitForIdle()
        assertTrue(leaves.isEmpty(), "取消 keeps the form")
        assertEquals(0, compose.onAllNodes(hasText("捨棄變更")).fetchSemanticsNodes().size, "the dialog is closed")

        compose.runOnUiThread { actions.cancel() }
        compose.waitForIdle()
        compose.onAllNodes(hasClickAction() and hasText("確認")).onLast().performClick()
        compose.waitForIdle()
        assertEquals(listOf(CardFormLeave(null, false, null)), leaves)
    }

    @Test
    fun theSystemBackKeyDoesWhatTheButtonCancelDoes() {
        show()

        compose.runOnUiThread { (compose as AndroidComposeTestRule<*, *>).activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertEquals(listOf(CardFormLeave(null, false, null)), leaves)
    }

    @Test
    fun theSystemBackKeyOfAChangedFormAsksFirst() {
        show()
        actions.setName("卡A")

        compose.runOnUiThread { (compose as AndroidComposeTestRule<*, *>).activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()

        assertTrue(leaves.isEmpty())
        assertEquals(1, compose.onAllNodes(hasText("捨棄變更")).fetchSemanticsNodes().size)
    }

    /** Draws the content while the first read of [enter] waits at [gated]: the card of an edit, or the options of an add. */
    private fun showWhileHeld(editId: String? = null) {
        gated.gate = CompletableDeferred()
        CoroutineScope(Job() + Dispatchers.Unconfined).launch { actions.enter { world.model(editId) } }
        compose.setContent { AccountingAppTheme { CardFormContent(editId, screen, actions) } }
        compose.waitForIdle()
    }

    private fun rings() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true).fetchSemanticsNodes()

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    @Test
    fun theErrorBoxOfAFailedOptionsReadDrawsTheMessageAndTheTapOnRetryReadsTheOptionsAgain() {
        world.accountStore.failReads = true
        show()

        assertEquals(1, count("查詢失敗，請重新操作。"), "the error box shows the message")
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("重試")).fetchSemanticsNodes().size, "and the button 重試")
        assertEquals(0, rings().size, "no ring: the read ended")

        world.accountStore.failReads = false
        compose.onNode(hasClickAction() and hasText("重試")).performClick()
        compose.waitForIdle()

        assertEquals(0, count("查詢失敗，請重新操作。"), "the error box is gone after the read works")
        assertEquals(0, compose.onAllNodes(hasText("重試")).fetchSemanticsNodes().size)
        assertTrue(screen.view!!.boundFieldEnabled, "the options are loaded again")
    }

    @Test
    fun aTapOnRetryWhileTheReadStillFailsKeepsTheErrorBox() {
        world.accountStore.failReads = true
        show()

        compose.onNode(hasClickAction() and hasText("重試")).performClick()
        compose.waitForIdle()

        assertEquals(1, count("查詢失敗，請重新操作。"))
        assertEquals(1, compose.onAllNodes(hasClickAction() and hasText("重試")).fetchSemanticsNodes().size)
    }

    @Test
    fun anEditDrawsOnlyTheLoadingCircleAndNoButtonRowWhileTheCardIsReadAndTheFormAfterwards() {
        val card = world.cardOfTheFrame()
        showWhileHeld(card.id)

        assertEquals(1, rings().size, "the ring of the loading area (frame 202:148)")
        assertEquals(0, count("儲存"), "no button row while the card is read")
        assertEquals(0, count("名稱 *"), "and no form")
        assertEquals(1, count("編輯信用卡"), "the bar shows")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()

        assertEquals(0, rings().size, "no ring after the reads")
        assertEquals(1, count("儲存"), "the button row shows after the read")
        assertEquals(1, count("名稱 *"))
    }

    @Test
    fun whileTheOptionsLoadTheTwoPickFieldsDrawTheRingInTheContainerOf24AndTakeNoTap() {
        showWhileHeld()
        actions.setRewardRate("1")
        compose.waitForIdle()

        val rings = rings()
        assertEquals(2, rings.size, "the bound account field and the reward account field each draw a ring")
        val fields = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes().filter { it.boundsInRoot.width > 200f }
        rings.forEach { ring ->
            val box = ring.boundsInRoot
            assertEquals(13.7143f, box.width, 0.5f, "the ring is 13.7 wide")
            val field = fields.single { it.boundsInRoot.top <= box.top && it.boundsInRoot.bottom >= box.bottom }.boundsInRoot
            // The field has 16 at its end and the container is 24 wide with the ring in the middle: the centre of the ring is 28 from the end.
            assertEquals(28f, field.right - (box.left + box.width / 2f), 1f, "the ring sits in the container of 24")
        }

        compose.onNode(hasClickAction() and hasText("綁定帳戶 *")).performClick()
        compose.onNode(hasClickAction() and hasText("回饋帳戶 *")).performClick()
        compose.waitForIdle()
        assertEquals(0, count("選擇綁定帳戶"), "the bound account field opens no sheet while it loads")
        assertEquals(0, count("選擇回饋帳戶"), "the reward account field opens no sheet while it loads")

        gated.gate!!.complete(Unit)
        compose.waitForIdle()
        assertEquals(0, rings().size, "the rings are gone after the read")
        compose.onNode(hasClickAction() and hasText("綁定帳戶 *")).performClick()
        compose.waitForIdle()
        assertEquals(1, count("選擇綁定帳戶"), "the field opens its sheet after the read")
    }

    @Test
    fun theBackIconDoesWhatTheButtonCancelDoes() {
        show()

        compose.onNode(hasContentDescription(PAGE_BACK_DESCRIPTION)).performClick()
        compose.waitForIdle()

        assertEquals(listOf(CardFormLeave(null, false, null)), leaves)
    }

    @Test
    fun theBackIconOfAChangedFormAsksFirst() {
        show()
        actions.setName("卡A")
        compose.waitForIdle()

        compose.onNode(hasContentDescription(PAGE_BACK_DESCRIPTION)).performClick()
        compose.waitForIdle()

        assertTrue(leaves.isEmpty())
        assertEquals(1, count("捨棄變更"))
    }

    @Test
    fun theCardFormIsKnownToTheAppRootAsTheCardFormPage() {
        assertEquals(com.accountingapp.presentation.PageKind.CardForm, Page.CardForm(null).kind())
        assertEquals(com.accountingapp.presentation.PageKind.CardForm, Page.CardForm("card-1").kind())
    }
}

/**
 * The card form takes its colours, font sizes, and font family from the TealFinance theme only: its files hold no literal colour, font size,
 * line height in `sp`, `TextUnit`, or font family (the stack rule "no screen holds a literal colour, font size, or font family").
 */
class CardFormThemeOnlyTest {
    private val main: File = listOf(File("src/main/java/com/accountingapp/app"), File("app/src/main/java/com/accountingapp/app")).first { it.isDirectory }

    private val files = listOf("CardFormScreen.kt", "theme/CardFormStyle.kt")

    private val literals = mapOf(
        "a colour from hex" to Regex("""Color\(\s*0x"""),
        "a colour from a number or a named channel" to Regex("""Color\(\s*(\d|\.\d|red\s*=|green\s*=|blue\s*=|alpha\s*=)"""),
        "a named colour that is not Transparent or Unspecified" to Regex("""\bColor\.(?!Transparent\b|Unspecified\b)\w+"""),
        "a font size" to Regex("""fontSize"""),
        "a number in sp or em" to Regex("""[\d)]\w*\s*\.(sp|em)\b"""),
        "a text unit" to Regex("""TextUnit"""),
        "a font family" to Regex("""[fF]ontFamily"""),
    )

    @Test
    fun theFilesOfTheCardFormHoldNoLiteralColourFontSizeLineHeightOrFontFamily() {
        val found = files.flatMap { path ->
            val file = File(main, path)
            check(file.isFile) { "missing file $path" }
            file.readLines().withIndex()
                .map { (index, line) -> index + 1 to line.trim() }
                .filterNot { (_, line) -> line.startsWith("//") || line.startsWith("*") || line.startsWith("/*") }
                .flatMap { (number, line) -> literals.filterValues { it.containsMatchIn(line) }.keys.map { "$path:$number ($it) $line" } }
        }

        assertEquals(emptyList(), found, "literal colour, font size, or font family in the card form:\n${found.joinToString("\n")}")
    }

    @Test
    fun theSearchTermsFindALiteralColourAndLetTheThemeReferencesOfTheFormPass() {
        assertTrue(literals.values.any { it.containsMatchIn("val a = Color(0xFF123456)") })
        assertTrue(literals.values.any { it.containsMatchIn("style.copy(fontSize = 12.sp)") })
        assertFalse(literals.values.any { it.containsMatchIn("BusyScrim(Color.Transparent, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER)") })
        assertFalse(literals.values.any { it.containsMatchIn("color = MaterialTheme.colorScheme.error") })
    }
}
