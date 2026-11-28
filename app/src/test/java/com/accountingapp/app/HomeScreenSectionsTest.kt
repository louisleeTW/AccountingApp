package com.accountingapp.app

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.presentation.AccountListModel
import com.accountingapp.presentation.HomeAccount
import com.accountingapp.presentation.HomeBody
import com.accountingapp.presentation.HomeModel
import com.accountingapp.presentation.HomePageModel
import com.accountingapp.presentation.HomeState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * What the home page draws (首頁總覽-首頁: 純資料, 情境; frames `stage-3 首頁 ...`). The decisions that the composable only forwards:
 * which parts of the page the account area allows, and the lines of a balance column.
 */
class HomeScreenSectionsTest {
    private val accountRepo = InMemoryAccountRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val home = HomeModel(AccountListModel(accounts, BalanceService(accountRepo, InMemoryTransactionRepository(), InMemoryPointsRecordRepository())))

    private fun page(body: HomePageModel.() -> Unit): HomePageModel = HomePageModel().apply(body)

    private fun failing(): HomeState = throw IllegalStateException("read failed")

    private val oneAccount = HomeState("NT$ 100", listOf(HomeAccount("現金", "隨身現金", "NT$ 100", id = "a")))

    // ---- the first load failure shows no total and no list (frame 119:257) ----

    @Test
    fun theFirstLoadThatFailsDrawsNeitherTheTotalCardNorTheAccountsLabelNorAList() {
        val model = page { beginLoad(); load(::failing) }

        val view = model.state.view(holdLoading = false)

        assertIs<HomeBody.Unavailable>(view.body)
        assertEquals(HomeSections(showsTotalCard = false, showsAccountsLabel = false, showsAccountArea = false), homeSections(view.body))
    }

    @Test
    fun aFailedLoadAfterAGoodOneKeepsTheTotalCardTheLabelAndTheRows() {
        val model = page { beginLoad(); load { oneAccount }; beginLoad(); load(::failing) }

        val view = model.state.view(holdLoading = false)

        assertIs<HomeBody.Accounts>(view.body)
        assertEquals("NT$ 100", view.totalText)
        assertEquals(HomeSections(showsTotalCard = true, showsAccountsLabel = true, showsAccountArea = true), homeSections(view.body))
    }

    @Test
    fun theLoadingCardAndTheEmptyCardKeepTheTotalCardAndTheLabel() {
        val loading = page { beginLoad() }.state.view(holdLoading = false)
        val held = HomePageModel().state.view(holdLoading = true)
        val empty = page { beginLoad(); load { HomeState("NT$ 0", emptyList()) } }.state.view(holdLoading = false)

        listOf(loading, held, empty).forEach {
            assertEquals(HomeSections(showsTotalCard = true, showsAccountsLabel = true, showsAccountArea = true), homeSections(it.body))
        }
        assertEquals("—", loading.totalText)
        assertEquals("NT$ 0", empty.totalText)
    }

    @Test
    fun aLoadThatWorksAfterAFirstFailureDrawsTheSectionsAgain() {
        val model = page { beginLoad(); load(::failing); beginLoad(); load { oneAccount } }

        assertEquals(HomeSections(true, true, true), homeSections(model.state.view(holdLoading = false).body))
    }

    // ---- the balance column (frames 97:2, 97:97) ----

    @Test
    fun aForeignRowDrawsTheBalanceAndTheApproximateTwdValueAsTwoLines() {
        val usd = accounts.create("美元活存帳戶", AccountType.CURRENT, 123_456, currency = Currency.USD, initialRate = ExchangeRate.parse("32.00"))
        val row = home.load().accounts.first { it.id == usd.id }

        assertEquals(listOf("USD 1,234.56", "約 NT$ 39,506"), homeBalanceLines(row))
    }

    @Test
    fun aYenRowDrawsTheYenBalanceAndTheTwdValueAsTwoLines() {
        val yen = accounts.create("日本旅遊現金", AccountType.CASH, 12_000, currency = Currency.JPY, initialRate = ExchangeRate.parse("0.21"))

        assertEquals(listOf("JPY 12,000", "約 NT$ 2,520"), homeBalanceLines(home.load().accounts.first { it.id == yen.id }))
    }

    @Test
    fun aTwdRowDrawsOneLine() {
        val twd = accounts.create("郵局定存", AccountType.FIXED_DEPOSIT, 200_000)

        assertEquals(listOf("NT$ 200,000"), homeBalanceLines(home.load().accounts.first { it.id == twd.id }))
    }

    @Test
    fun aNegativeForeignBalanceDrawsTheMinusBeforeTheCodeAndBeforeTheDollarSign() {
        val usd = accounts.create("美元活存帳戶", AccountType.CURRENT, -120_000, currency = Currency.USD, initialRate = ExchangeRate.parse("32.00"))

        assertEquals(listOf("-USD 1,200.00", "約 -NT$ 38,400"), homeBalanceLines(home.load().accounts.first { it.id == usd.id }))
    }
}
