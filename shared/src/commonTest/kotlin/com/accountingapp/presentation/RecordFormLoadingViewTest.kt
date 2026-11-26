package com.accountingapp.presentation

import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The frame `stage-3 編輯紀錄 載入中` (124:492): while the record of an edit loads, the page shows only the spinner in the white
 * circle, with no 取消 and 儲存 row. The add form and the loaded edit form show the row.
 */
class RecordFormLoadingViewTest {
    private val f = RecordFormFixture()

    private fun storedRecordId(): String {
        val bank = f.twd("活存")
        f.transactions.add(TransactionDraft(TransactionType.EXPENSE, f.today, 100, bank.id, categoryId = f.food.id))
        return f.transactionRepo.getAll().single().id
    }

    @Test
    fun theButtonRowIsHiddenWhileTheRecordOfAnEditLoads() {
        val m = f.newModel(storedRecordId())
        m.open()

        val view = m.view()

        assertFalse(view.formReady)
        assertFalse(view.showsFormButtons)
    }

    @Test
    fun theButtonRowShowsOnTheAddFormAndAfterTheRecordIsRead() {
        assertTrue(f.opened().view().showsFormButtons)

        val m = f.opened(storedRecordId())

        assertTrue(m.view().formReady)
        assertTrue(m.view().showsFormButtons)
    }

    @Test
    fun theButtonRowShowsWhenTheReadOfTheRecordFailedBecauseTheErrorBoxOffersRetry() {
        val m = f.newModel(storedRecordId())
        m.open()
        m.finishRecordRead(RecordRead.Failed)

        assertTrue(m.view().showsFormButtons)
    }

    // ---- the first frames, before the model gives a view ----

    @Test
    fun beforeTheFirstViewAnEditShowsTheLoadingCircleAndNoButtonRow() {
        assertTrue(RecordFormModel.showsRecordLoading("record-1", null))
        assertFalse(RecordFormModel.showsFormButtons("record-1", null))
    }

    @Test
    fun beforeTheFirstViewANewRecordShowsNoLoadingCircleAndTheButtonRow() {
        assertFalse(RecordFormModel.showsRecordLoading(null, null))
        assertTrue(RecordFormModel.showsFormButtons(null, null))
    }

    @Test
    fun withAViewTheCircleAndTheRowFollowTheStateOfTheRecordRead() {
        val id = storedRecordId()
        val loading = f.newModel(id).also { it.open() }.view()
        val loaded = f.opened(id).view()
        val added = f.opened().view()

        assertTrue(RecordFormModel.showsRecordLoading(id, loading))
        assertFalse(RecordFormModel.showsFormButtons(id, loading))
        assertFalse(RecordFormModel.showsRecordLoading(id, loaded))
        assertTrue(RecordFormModel.showsFormButtons(id, loaded))
        assertFalse(RecordFormModel.showsRecordLoading(null, added))
        assertTrue(RecordFormModel.showsFormButtons(null, added))
    }
}
