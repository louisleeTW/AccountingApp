@file:OptIn(ExperimentalCoroutinesApi::class)

package com.accountingapp.presentation

import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The add and edit store dialog: field rules, the position buttons, and every row of 點擊儲存. */
class StoreFormModelTest {
    private val repository = FlakyStoreRepository()
    private val service = StoreService(repository, InMemoryTransactionRepository())
    private val source = FakeLocationSource()

    private val taipei = GeoPoint(25.033964, 121.564468)
    private val kaohsiung = GeoPoint(22.627278, 120.301435)

    private fun addForm() = StoreFormModel.add(service, source)

    private fun editForm(id: String) = assertNotNull(StoreFormModel.edit(service, source, id))

    private suspend fun locate(form: StoreFormModel): StoreFormState {
        assertTrue(form.beginLocate())
        return form.locate()
    }

    private fun save(form: StoreFormModel): StoreFormState {
        assertTrue(form.beginSave())
        return form.save()
    }

    // --- defaults ---

    @Test
    fun theAddFormStartsEmptyWithTheLocationNotSetAndSaveDisabled() {
        val state = addForm().state

        assertEquals("新增商店", state.title)
        assertEquals("", state.name)
        assertEquals("", state.note)
        assertNull(state.location)
        assertEquals("未設定", state.locationText)
        assertFalse(state.showsClearLocation)
        assertFalse(state.canSave)
        assertEquals(SaveButtonLook.DISABLED, state.saveLook)
        assertNull(state.nameError)
        assertNull(state.noteError)
        assertTrue(state.canUseLocation)
        assertTrue(state.canCancel)
        assertFalse(state.closed)
    }

    @Test
    fun theEditFormStartsWithTheValuesOfTheStoreAndSaveDisabled() {
        val store = service.add(StoreDraft("全聯", taipei, "營業到 22:00"))

        val state = editForm(store.id).state

        assertEquals("編輯商店", state.title)
        assertEquals("全聯", state.name)
        assertEquals("營業到 22:00", state.note)
        assertEquals(taipei, state.location)
        assertEquals("已設定", state.locationText)
        assertTrue(state.showsClearLocation)
        assertFalse(state.canSave)
    }

    @Test
    fun theEditFormOfAStoreWithoutLocationShowsNotSet() {
        val store = service.add(StoreDraft("市場"))

        val state = editForm(store.id).state

        assertEquals("未設定", state.locationText)
        assertFalse(state.showsClearLocation)
    }

    @Test
    fun theEditFormOfAStoreThatDoesNotExistIsNotOpened() {
        assertNull(StoreFormModel.edit(service, source, "store-404"))
    }

    @Test
    fun theTextsOfTheFormFollowTheSpec() {
        assertEquals("新增商店", StoreFormTexts.ADD_TITLE)
        assertEquals("編輯商店", StoreFormTexts.EDIT_TITLE)
        assertEquals("名稱", StoreFormTexts.NAME_LABEL)
        assertEquals("請輸入商店名稱", StoreFormTexts.NAME_PLACEHOLDER)
        assertEquals("位置", StoreFormTexts.LOCATION_LABEL)
        assertEquals("已設定", StoreFormTexts.LOCATION_SET)
        assertEquals("未設定", StoreFormTexts.LOCATION_NOT_SET)
        assertEquals("使用目前位置", StoreFormTexts.USE_LOCATION)
        assertEquals("清除位置", StoreFormTexts.CLEAR_LOCATION)
        assertEquals("備註", StoreFormTexts.NOTE_LABEL)
        assertEquals("請輸入備註", StoreFormTexts.NOTE_PLACEHOLDER)
        assertEquals("取消", StoreFormTexts.CANCEL)
        assertEquals("儲存", StoreFormTexts.SAVE)
    }

    // --- name and note rules ---

    @Test
    fun aNameIsRequiredAndSpacesDoNotCount() {
        val form = addForm()

        form.setName("")
        assertFalse(form.state.canSave)
        form.setName("    ")
        assertFalse(form.state.canSave)
        assertNull(form.state.nameError)
        form.setName(" 全聯 ")
        assertTrue(form.state.canSave)
    }

    @Test
    fun aNameOfThirtyCharactersIsAcceptedAndThirtyOneShowsTheLimitMessage() {
        val form = addForm()

        form.setName("名".repeat(30))
        assertNull(form.state.nameError)
        assertTrue(form.state.canSave)

        form.setName("名".repeat(31))
        assertEquals("名稱最多 30 字。", form.state.nameError)
        assertFalse(form.state.canSave)
    }

    @Test
    fun spacesAroundTheNameDoNotCountForTheLimit() {
        val form = addForm()

        form.setName("  " + "名".repeat(30) + "  ")
        assertNull(form.state.nameError)
        assertTrue(form.state.canSave)

        form.setName(" " + "名".repeat(31) + " ")
        assertEquals("名稱最多 30 字。", form.state.nameError)
    }

    @Test
    fun aNameThatAnotherStoreHasShowsTheDuplicateMessageWhateverTheLetterCaseAndSpacesAndEvenForADisabledStore() {
        service.add(StoreDraft("Costco"))
        service.disable(service.add(StoreDraft("全聯")).id)
        val form = addForm()

        form.setName("  cOSTCO ")
        assertEquals("此名稱已存在。", form.state.nameError)
        assertFalse(form.state.canSave)

        form.setName("全聯")
        assertEquals("此名稱已存在。", form.state.nameError)
        assertFalse(form.state.canSave)

        form.setName("好市多")
        assertNull(form.state.nameError)
        assertTrue(form.state.canSave)
    }

    @Test
    fun theLimitMessageComesBeforeTheDuplicateMessage() {
        val long = "名".repeat(31)
        // the service refuses a name over the limit, so the clashing store is written to the repository directly
        repository.save(Store("store-long", long))
        val form = addForm()

        form.setName(long)

        assertEquals("名稱最多 30 字。", form.state.nameError)
    }

    @Test
    fun anEditKeepsItsOwnNameWithoutADuplicateMessage() {
        val store = service.add(StoreDraft("全聯"))
        service.add(StoreDraft("好市多"))
        val form = editForm(store.id)

        form.setName("全聯 ")
        assertNull(form.state.nameError)
        form.setName("好市多")
        assertEquals("此名稱已存在。", form.state.nameError)
    }

    @Test
    fun aNoteOfOneHundredCharactersIsAcceptedAndOneHundredOneShowsTheLimitMessage() {
        val form = addForm()
        form.setName("店")

        form.setNote("備".repeat(100))
        assertNull(form.state.noteError)
        assertTrue(form.state.canSave)

        form.setNote("備".repeat(101))
        assertEquals("備註最多 100 字。", form.state.noteError)
        assertFalse(form.state.canSave)
    }

    // --- edit that changes nothing ---

    @Test
    fun anEditThatChangesNothingKeepsSaveDisabledAndAnyChangeEnablesIt() = runTest {
        val store = service.add(StoreDraft("全聯", taipei, "備註"))
        source.position = kaohsiung
        val form = editForm(store.id)
        assertFalse(form.state.canSave)

        form.setName("全聯 ")
        assertFalse(form.state.canSave)

        form.setName("全聯店")
        assertTrue(form.state.canSave)
        form.setName("全聯")
        assertFalse(form.state.canSave)

        form.setNote("新備註")
        assertTrue(form.state.canSave)
        form.setNote("備註")
        assertFalse(form.state.canSave)

        assertTrue(form.clearLocation())
        assertTrue(form.state.canSave)

        locate(form)
        assertEquals(kaohsiung, form.state.location)
        assertTrue(form.state.canSave)
    }

    @Test
    fun anEditThatOnlyChangesTheLetterCaseOfTheNameCanBeSaved() {
        val store = service.add(StoreDraft("costco"))
        val form = editForm(store.id)

        form.setName("Costco")

        assertNull(form.state.nameError)
        assertTrue(form.state.canSave)
        assertEquals("Costco", save(form).savedStore?.name)
    }

    @Test
    fun clearingTheLocationAndLocatingAgainAtTheSamePointKeepsSaveDisabled() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.position = taipei
        val form = editForm(store.id)

        form.clearLocation()
        locate(form)

        assertEquals(taipei, form.state.location)
        assertFalse(form.state.canSave)
    }

    // --- use current location ---

    @Test
    fun aPositionThatIsGotSetsTheLocationAndShowsNoMessageAndWritesNothing() = runTest {
        val store = service.add(StoreDraft("全聯"))
        source.position = taipei
        val form = editForm(store.id)

        val state = locate(form)

        assertEquals(taipei, state.location)
        assertEquals("已設定", state.locationText)
        assertTrue(state.showsClearLocation)
        assertNull(state.message)
        assertFalse(state.locating)
        assertNull(service.get(store.id)!!.location)
    }

    @Test
    fun aNewPositionReplacesTheOldOne() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.position = kaohsiung
        val form = editForm(store.id)

        locate(form)

        assertEquals(kaohsiung, form.state.location)
    }

    @Test
    fun whileThePositionIsRequestedTheLocateButtonCancelAndSaveAreOffAndTheNameStaysEditable() = runTest {
        source.position = taipei
        source.permissionDelay = 3_000
        source.positionDelay = 2_000
        val form = addForm()
        form.setName("全聯")
        assertTrue(form.state.canSave)

        assertTrue(form.beginLocate())
        val waiting = form.state
        val result = async { form.locate() }
        runCurrent()

        assertTrue(waiting.locating)
        assertFalse(waiting.canUseLocation)
        assertFalse(waiting.canCancel)
        assertFalse(waiting.canSave)
        assertFalse(form.beginLocate())
        assertFalse(form.beginSave())
        assertFalse(form.cancel())
        form.setName("好市多")
        assertEquals("好市多", form.state.name)
        advanceTimeBy(5_000)
        runCurrent()
        val done = result.await()
        assertFalse(done.locating)
        assertTrue(done.canUseLocation)
        assertTrue(done.canCancel)
        assertTrue(done.canSave)
        assertEquals("好市多", done.name)
        assertEquals(taipei, done.location)
        assertEquals(1, source.positionAsks)
    }

    @Test
    fun theClearButtonDoesNothingWhileThePositionIsRequested() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.position = kaohsiung
        source.positionDelay = 1_000
        val form = editForm(store.id)

        assertTrue(form.beginLocate())
        val result = async { form.locate() }
        runCurrent()

        assertFalse(form.clearLocation())
        assertFalse(form.state.canClearLocation)
        advanceTimeBy(1_000)
        runCurrent()
        result.await()
        assertEquals(kaohsiung, form.state.location)
    }

    @Test
    fun aDeniedPermissionKeepsTheLocationAsItWasAndShowsTheSettingsMessage() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.permission = false
        val form = editForm(store.id)
        form.setName("全聯店") // a valid change, so that canSave can show the restore
        assertTrue(form.state.canSave)

        val state = locate(form)

        assertEquals(taipei, state.location)
        assertEquals("無法取得目前位置，請在系統設定中允許本 App 使用位置。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertFalse(state.locating)
        assertTrue(state.canUseLocation)
        assertTrue(state.canCancel)
        assertTrue(state.canSave)
        assertNull(state.nameError)
        assertEquals(0, source.positionAsks)
    }

    @Test
    fun aDeniedPermissionOfAnAddFormKeepsTheLocationNotSet() = runTest {
        source.permission = false
        val form = addForm()

        val state = locate(form)

        assertNull(state.location)
        assertEquals("未設定", state.locationText)
    }

    @Test
    fun aPermissionQuestionThatTheUserDeniesAfterAWaitGivesTheSettingsMessageAtOnceAndAsksNoPosition() = runTest {
        source.permission = false
        source.permissionDelay = 20_000
        val form = addForm()
        val start = currentTime

        val state = locate(form)

        assertEquals(1, source.permissionAsks)
        assertEquals(0, source.positionAsks)
        assertEquals(20_000L, currentTime - start)
        assertEquals("無法取得目前位置，請在系統設定中允許本 App 使用位置。", state.message?.text)
        assertNull(state.location)
    }

    @Test
    fun aPermissionQuestionThatTheUserAllowsIsFollowedByTheRequestOfThePosition() = runTest {
        source.position = taipei
        source.permissionDelay = 20_000
        val form = addForm()

        val state = locate(form)

        assertEquals(1, source.permissionAsks)
        assertEquals(1, source.positionAsks)
        assertEquals(taipei, state.location)
    }

    @Test
    fun aPositionThatIsNotAvailableKeepsTheLocationAsItWasAndShowsTheTryAgainMessage() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.position = null
        val form = editForm(store.id)
        form.setName("全聯店") // a valid change, so that canSave can show the restore
        assertTrue(form.state.canSave)

        val state = locate(form)

        assertEquals(taipei, state.location)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
        assertEquals(true, state.message?.isError)
        assertTrue(state.canUseLocation)
        assertTrue(state.canCancel)
        assertTrue(state.canSave)
        assertNull(state.nameError)
    }

    @Test
    fun noPositionWithinTenSecondsAfterThePermissionAnswerGivesTheTryAgainMessageAndKeepsTheLocation() = runTest {
        val store = service.add(StoreDraft("全聯", taipei))
        source.never = true
        source.permissionDelay = 45_000
        val form = editForm(store.id)
        form.setName("全聯店") // a valid change, so that canSave can show the restore
        assertTrue(form.state.canSave)
        val start = currentTime

        val state = locate(form)

        // the 45 seconds before the answer do not count
        assertEquals(55_000L, currentTime - start)
        assertEquals(taipei, state.location)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
        assertFalse(state.locating)
        assertTrue(state.canUseLocation)
        assertTrue(state.canCancel)
        assertTrue(state.canSave)
        assertNull(state.nameError)
    }

    @Test
    fun withNoPermissionQuestionTheTenSecondsStartAtTheTap() = runTest {
        source.never = true
        val form = addForm()
        form.setName("全聯") // a valid name, so that canSave can show the restore
        assertTrue(form.state.canSave)
        val start = currentTime

        val state = locate(form)

        assertEquals(10_000L, currentTime - start)
        assertEquals("無法取得目前位置，請稍後再試。", state.message?.text)
        assertTrue(state.canSave)
        assertNull(state.nameError)
    }

    @Test
    fun aLongPermissionAnswerDoesNotUseUpTheTimeForThePosition() = runTest {
        source.position = taipei
        source.permissionDelay = 120_000
        source.positionDelay = 9_999
        val form = addForm()

        val state = locate(form)

        assertEquals(taipei, state.location)
        assertNull(state.message)
    }

    @Test
    fun aSecondMessageWithTheSameTextHasANewSerialNumber() = runTest {
        source.position = null
        val form = addForm()

        val first = locate(form).message
        val second = locate(form).message

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(first.text, second.text)
        assertNotEquals(first.serial, second.serial)
    }

    // --- clear location, cancel ---

    @Test
    fun clearingTheLocationMakesItNotSetAndHidesTheClearButtonButTheStoreKeepsItUntilSave() {
        val store = service.add(StoreDraft("全聯", taipei))
        val form = editForm(store.id)

        assertTrue(form.clearLocation())

        assertNull(form.state.location)
        assertEquals("未設定", form.state.locationText)
        assertFalse(form.state.showsClearLocation)
        assertEquals(taipei, service.get(store.id)!!.location)
        assertFalse(form.clearLocation())
    }

    @Test
    fun aClearedLocationIsKeptOnlyAfterSave() {
        val store = service.add(StoreDraft("全聯", taipei))
        val form = editForm(store.id)
        form.clearLocation()

        save(form)

        assertNull(service.get(store.id)!!.location)
    }

    @Test
    fun cancelDropsAClearedLocationAndAGotLocation() = runTest {
        val withLocation = service.add(StoreDraft("有位置", taipei))
        val without = service.add(StoreDraft("無位置"))
        source.position = kaohsiung

        val cleared = editForm(withLocation.id)
        cleared.clearLocation()
        assertTrue(cleared.cancel())

        val got = editForm(without.id)
        locate(got)
        assertTrue(got.cancel())

        assertEquals(taipei, service.get(withLocation.id)!!.location)
        assertNull(service.get(without.id)!!.location)
    }

    @Test
    fun cancelClosesTheFormWithoutASavedStore() {
        val form = addForm()
        form.setName("新店")

        assertTrue(form.cancel())

        assertTrue(form.state.closed)
        assertNull(form.state.savedStore)
        assertTrue(service.list().isEmpty())
        assertFalse(form.beginSave())
    }

    // --- save: success ---

    @Test
    fun savingMasksTheDialogAndTakesNoSecondTap() {
        val form = addForm()
        form.setName("新店")

        assertTrue(form.beginSave())

        assertTrue(form.state.saving)
        assertEquals(SaveButtonLook.SAVING, form.state.saveLook)
        assertFalse(form.state.canCancel)
        assertFalse(form.beginSave())
        assertFalse(form.cancel())
        assertFalse(form.beginLocate())
    }

    @Test
    fun aNewStoreIsSavedWithTheTrimmedNameTheGotLocationAndTheNoteAndTheDialogCloses() = runTest {
        source.position = taipei
        val form = addForm()
        form.setName("  全聯  ")
        form.setNote("營業到 22:00")
        locate(form)

        val state = save(form)

        val saved = assertNotNull(state.savedStore)
        assertEquals(Store(saved.id, "全聯", taipei, "營業到 22:00", true), service.get(saved.id))
        assertTrue(state.closed)
        assertFalse(state.saving)
        assertEquals("新增成功，商店(全聯)已新增。", state.message?.text)
        assertEquals(false, state.message?.isError)
    }

    @Test
    fun aNewStoreWithoutLocationAndNoteIsSaved() {
        val form = addForm()
        form.setName("市場")

        val saved = assertNotNull(save(form).savedStore)

        assertNull(saved.location)
        assertEquals("", saved.note)
        assertTrue(saved.enabled)
    }

    @Test
    fun anEditIsSavedAndShowsTheUpdatedMessageWithTheNewName() = runTest {
        val store = service.add(StoreDraft("舊名", taipei, "舊備註"))
        source.position = kaohsiung
        val form = editForm(store.id)
        form.setName("新名")
        form.setNote("新備註")
        locate(form)

        val state = save(form)

        assertEquals(Store(store.id, "新名", kaohsiung, "新備註", true), service.get(store.id))
        assertTrue(state.closed)
        assertEquals("編輯成功，此商店(新名)已更新。", state.message?.text)
        assertEquals(false, state.message?.isError)
    }

    @Test
    fun aStoreThatIsDisabledCanBeEditedAndStaysDisabled() {
        val store = service.add(StoreDraft("舊名"))
        service.disable(store.id)
        val form = editForm(store.id)
        form.setName("新名")

        val state = save(form)

        assertEquals("編輯成功，此商店(新名)已更新。", state.message?.text)
        assertEquals(false, service.get(store.id)!!.enabled)
        assertEquals("新名", service.get(store.id)!!.name)
    }

    @Test
    fun aStoreThatWasDisabledWhileTheFormWasOpenIsStillSavedAndStaysDisabled() {
        val store = service.add(StoreDraft("舊名"))
        val form = editForm(store.id)
        form.setName("新名")
        service.disable(store.id)

        val state = save(form)

        assertTrue(state.closed)
        assertEquals("編輯成功，此商店(新名)已更新。", state.message?.text)
        assertEquals(false, service.get(store.id)!!.enabled)
    }

    // --- save: failures ---

    @Test
    fun aNameThatAnotherStoreTookWhileTheFormWasOpenKeepsTheDialogWithTheInputAndShowsTheDuplicateMessageUnderTheName() {
        val form = addForm()
        form.setName("全聯")
        form.setNote("備註")
        service.add(StoreDraft("全聯"))

        val state = save(form)

        assertFalse(state.closed)
        assertFalse(state.saving)
        assertEquals("此名稱已存在。", state.nameError)
        assertNull(state.message)
        assertEquals("全聯", state.name)
        assertEquals("備註", state.note)
        assertFalse(state.canSave)
        assertEquals(1, service.list().size)

        form.setName("全聯二店")
        assertNull(form.state.nameError)
        assertTrue(form.state.canSave)
        assertTrue(save(form).closed)
        assertEquals(2, service.list().size)
    }

    @Test
    fun aDuplicateFoundWhileEditingKeepsTheDialogOpenToo() {
        val store = service.add(StoreDraft("舊名"))
        val form = editForm(store.id)
        form.setName("全聯")
        service.add(StoreDraft("全聯"))

        val state = save(form)

        assertFalse(state.closed)
        assertEquals("此名稱已存在。", state.nameError)
        assertEquals("舊名", service.get(store.id)!!.name)
    }

    @Test
    fun aFailedAddKeepsTheDialogOpenWithTheInputShowsTheAddFailureMessageAndCanBeSavedAgain() = runTest {
        source.position = taipei
        val form = addForm()
        form.setName("全聯")
        form.setNote("備註")
        locate(form)
        repository.failWrites = true

        val failed = save(form)

        assertFalse(failed.closed)
        assertFalse(failed.saving)
        assertEquals("新增失敗，請重新操作。", failed.message?.text)
        assertEquals(true, failed.message?.isError)
        assertEquals("全聯", failed.name)
        assertEquals("備註", failed.note)
        assertEquals(taipei, failed.location)
        assertNull(failed.nameError)
        assertTrue(failed.canSave)
        repository.failWrites = false
        assertTrue(service.list().isEmpty())

        val retried = save(form)

        assertTrue(retried.closed)
        assertEquals("新增成功，商店(全聯)已新增。", retried.message?.text)
        assertEquals(taipei, service.list().single().store.location)
    }

    @Test
    fun aFailedEditKeepsTheDialogOpenWithTheInputShowsTheEditFailureMessageAndCanBeSavedAgain() {
        val store = service.add(StoreDraft("舊名"))
        val form = editForm(store.id)
        form.setName("新名")
        repository.failWrites = true

        val failed = save(form)

        assertFalse(failed.closed)
        assertEquals("編輯失敗，請重新操作。", failed.message?.text)
        assertEquals(true, failed.message?.isError)
        assertEquals("新名", failed.name)
        assertTrue(failed.canSave)
        assertEquals("舊名", service.get(store.id)!!.name)
        repository.failWrites = false

        val retried = save(form)

        assertTrue(retried.closed)
        assertEquals("編輯成功，此商店(新名)已更新。", retried.message?.text)
        assertEquals("新名", service.get(store.id)!!.name)
    }

    @Test
    fun twoFailedSavesWithTheSameTextHaveDifferentSerialNumbers() {
        val form = addForm()
        form.setName("全聯")
        repository.failWrites = true

        val first = save(form).message
        val second = save(form).message

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(first.text, second.text)
        assertNotEquals(first.serial, second.serial)
    }

    @Test
    fun aSavedFormTakesNoFurtherTap() = runTest {
        val form = addForm()
        form.setName("全聯")
        save(form)

        assertFalse(form.beginSave())
        assertFalse(form.beginLocate())
        assertFalse(form.cancel())
        assertFalse(form.clearLocation())
        assertEquals(1, service.list().size)
    }
}
