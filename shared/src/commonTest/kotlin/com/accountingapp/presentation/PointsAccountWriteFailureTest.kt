package com.accountingapp.presentation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** An account store whose write can be told to fail, and then to work again. */
private class WriteFailingAccountRepository(private val inner: AccountRepository) : AccountRepository by inner {
    var failWrites = false

    override fun save(account: Account) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(account)
    }
}

/**
 * The row 儲存失敗 of the 情境 table of 帳戶管理-新增編輯 for a points account: a write that fails shows the retry
 * message, keeps the input, stores nothing, and a second tap saves.
 */
class PointsAccountWriteFailureTest {
    private val repository = WriteFailingAccountRepository(InMemoryAccountRepository())
    private val service = AccountService(repository, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val model = AccountFormModel(service)

    private val failed = AccountSaveOutcome.Failed("儲存失敗，請重新操作。")

    private fun namesInTheList() = service.list(includeArchived = true).map { it.name }

    private fun existing(): Account =
        service.create("Edit Me", AccountType.POINTS, 0, pointsUnit = "哩", initialPoints = 20)

    private val addForm = AddAccountForm(name = "Miles", type = AccountType.POINTS, pointsUnit = "點", initialPointsText = "10")

    @Test
    fun aFailedWriteOnAddShowsTheRetryMessageAndTheListKeepsOnlyTheExistingAccount() {
        existing()
        repository.failWrites = true

        val outcome = model.create(addForm)

        assertEquals(failed, outcome)
        assertEquals(listOf("Edit Me"), namesInTheList())
    }

    @Test
    fun aFailedWriteOnAddKeepsTheFormValuesAsTyped() {
        existing()
        val typed = addForm.copy()
        repository.failWrites = true

        model.create(addForm)

        // The form is an immutable value: the screen keeps the same one, so the input stays as typed.
        assertEquals(typed, addForm)
        assertEquals("Miles", addForm.name)
        assertEquals("點", addForm.pointsUnit)
        assertEquals("10", addForm.initialPointsText)
    }

    @Test
    fun theSecondTapOfTheSameFormAfterAFailedWriteOnAddSavesAndTheListHoldsBothAccounts() {
        existing()
        repository.failWrites = true
        assertEquals(failed, model.create(addForm))
        repository.failWrites = false

        val outcome = model.create(addForm)

        assertEquals(AccountSaveOutcome.Saved("新增成功，帳戶(Miles)已建立。"), outcome)
        assertEquals(listOf("Edit Me", "Miles"), namesInTheList())
        val miles = service.list().single { it.name == "Miles" }
        assertEquals(AccountType.POINTS, miles.type)
        assertEquals("點", miles.pointsUnit)
        assertEquals(10L, miles.initialPoints)
    }

    @Test
    fun aFailedWriteOnEditShowsTheRetryMessageAndTheAccountKeepsItsUnit() {
        val account = existing()
        val editForm = (model.loadForEdit(account.id) as AccountEditLoad.Form).form.copy(pointsUnit = "里")
        repository.failWrites = true

        val outcome = model.update(account.id, editForm)

        assertEquals(failed, outcome)
        assertEquals("哩", service.get(account.id)?.pointsUnit)
        assertEquals(20L, service.get(account.id)?.initialPoints)
        assertEquals("里", editForm.pointsUnit)
    }

    @Test
    fun theSecondTapOfTheSameEditAfterAFailedWriteSavesAndTheUnitBecomesTheNewOne() {
        val account = existing()
        val editForm = (model.loadForEdit(account.id) as AccountEditLoad.Form).form.copy(pointsUnit = "里")
        repository.failWrites = true
        assertEquals(failed, model.update(account.id, editForm))
        repository.failWrites = false

        val outcome = model.update(account.id, editForm)

        assertEquals(AccountSaveOutcome.Saved("儲存成功，帳戶(Edit Me)已更新。"), outcome)
        assertEquals("里", service.get(account.id)?.pointsUnit)
        assertEquals(20L, service.get(account.id)?.initialPoints)
        assertEquals(AccountType.POINTS, service.get(account.id)?.type)
    }

    @Test
    fun aFailedWriteOfAnotherAccountTypeAlsoShowsTheRetryMessageAndStoresNothing() {
        repository.failWrites = true

        val outcome = model.create(AddAccountForm(name = "Cash", type = AccountType.CASH, balanceText = "100"))

        assertEquals(failed, outcome)
        assertNull(service.list(includeArchived = true).firstOrNull())
    }

    @Test
    fun aCancelledSaveIsNotAFailureAndIsThrownAgain() {
        val cancelling = object : AccountRepository by InMemoryAccountRepository() {
            override fun save(account: Account) = throw CancellationException("cancelled")
        }

        assertFailsWith<CancellationException> {
            AccountFormModel(AccountService(cancelling, InMemoryPointsRecordRepository(), InMemoryCardRepository())).create(addForm)
        }
    }
}
