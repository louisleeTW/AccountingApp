package com.accountingapp.presentation

import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun saveIsOffWhileTheRecordOfAnEditLoadsAndOnAfterTheRecordIsRead() {
        val id = storedRecordId()
        val m = f.newModel(id)
        m.open()

        assertFalse(m.view().canSave)
        assertEquals(SaveButtonLook.DISABLED, m.view().saveButton)
        assertNull(m.beginSave())

        // The options are read first, as on the device where the two reads end in either order: the form is still not ready.
        m.finishOptionsRead(m.readOptions())

        assertFalse(m.view().formReady)
        assertFalse(m.view().canSave)
        assertEquals(SaveButtonLook.DISABLED, m.view().saveButton)
        assertNull(m.beginSave())

        assertNull(m.finishRecordRead(m.readRecord()))

        assertTrue(m.view().formReady)
        assertTrue(m.view().canSave)
        assertEquals(SaveButtonLook.ENABLED, m.view().saveButton)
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

    // ---- with a view: one assertion pair for each state of the record read ----

    @Test
    fun aNewFormWithItsViewShowsNoLoadingCircleAndTheButtonRow() {
        val view = f.opened().view()

        assertFalse(RecordFormModel.showsRecordLoading(null, view))
        assertTrue(RecordFormModel.showsFormButtons(null, view))
    }

    @Test
    fun anEditFormWhileTheRecordLoadsShowsTheLoadingCircleAndNoButtonRow() {
        val id = storedRecordId()
        val view = f.newModel(id).also { it.open() }.view()

        assertEquals(LoadState.LOADING, view.state.recordLoad)
        assertTrue(RecordFormModel.showsRecordLoading(id, view))
        assertFalse(RecordFormModel.showsFormButtons(id, view))
    }

    @Test
    fun anEditFormWithTheRecordReadShowsNoLoadingCircleAndTheButtonRow() {
        val id = storedRecordId()
        val view = f.opened(id).view()

        assertEquals(LoadState.READY, view.state.recordLoad)
        assertFalse(RecordFormModel.showsRecordLoading(id, view))
        assertTrue(RecordFormModel.showsFormButtons(id, view))
    }

    @Test
    fun anEditFormWhoseReadFailedShowsNoLoadingCircleAndTheButtonRowBesideTheErrorBox() {
        val id = storedRecordId()
        val m = f.newModel(id)
        m.open()
        assertNull(m.finishRecordRead(RecordRead.Failed))
        val view = m.view()

        assertEquals(LoadState.FAILED, view.state.recordLoad)
        assertFalse(RecordFormModel.showsRecordLoading(id, view))
        assertTrue(RecordFormModel.showsFormButtons(id, view))
    }

    @Test
    fun anEditFormWhoseRecordIsMissingKeepsTheLoadingCircleAndNoButtonRowWhileThePageGoesBack() {
        val id = "record-that-was-deleted"
        val m = f.newModel(id)
        m.open()
        val goBackMessage = m.finishRecordRead(m.readRecord())
        val view = m.view()

        assertEquals("編輯失敗，此紀錄已不存在。", goBackMessage)
        assertEquals(LoadState.LOADING, view.state.recordLoad)
        assertTrue(RecordFormModel.showsRecordLoading(id, view))
        assertFalse(RecordFormModel.showsFormButtons(id, view))
    }
}
