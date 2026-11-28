package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.Names
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationMessages
import com.accountingapp.domain.location.LocationRequest
import com.accountingapp.domain.location.LocationResult
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import kotlinx.coroutines.CancellationException
import kotlin.concurrent.Volatile

/** The fixed texts of the add and edit store dialog (商店-商店清單.md 欄位說明). */
object StoreFormTexts {
    const val ADD_TITLE = "新增商店"
    const val EDIT_TITLE = "編輯商店"
    const val NAME_LABEL = "名稱"

    /** The label of the name field: the name is required. */
    const val NAME_LABEL_REQUIRED = "$NAME_LABEL *"
    const val NAME_PLACEHOLDER = "請輸入商店名稱"
    const val LOCATION_LABEL = "位置"
    const val LOCATION_SET = "已設定"
    const val LOCATION_NOT_SET = "未設定"
    const val USE_LOCATION = "使用目前位置"
    const val CLEAR_LOCATION = "清除位置"
    const val NOTE_LABEL = "備註"
    const val NOTE_PLACEHOLDER = "請輸入備註"
    const val CANCEL = "取消"
    const val SAVE = "儲存"
    const val NAME_TOO_LONG = "名稱最多 30 字。"
    const val NAME_TAKEN = "此名稱已存在。"
    const val NOTE_TOO_LONG = "備註最多 100 字。"
    const val ADD_FAILED = "新增失敗，請重新操作。"
    const val EDIT_FAILED = "編輯失敗，請重新操作。"
}

/**
 * What the add and edit store dialog shows. Every field is a value, so a screen that holds this state in a Compose state
 * redraws after each edit.
 *
 * [location] is the position that a save would store; it is only a draft until the save succeeds.
 * [closed] is true after a successful save ([savedStore] is then set, [message] holds the success text) and after 取消.
 */
data class StoreFormState(
    val title: String,
    val name: String,
    val note: String,
    val location: GeoPoint?,
    val nameError: String?,
    val noteError: String?,
    val locating: Boolean,
    val saving: Boolean,
    val canSave: Boolean,
    val message: UserMessage?,
    val closed: Boolean,
    val savedStore: Store?,
) {
    val locationText: String get() = if (location != null) StoreFormTexts.LOCATION_SET else StoreFormTexts.LOCATION_NOT_SET

    /** 清除位置 shows only while the location is set. */
    val showsClearLocation: Boolean get() = location != null

    /** 使用目前位置 takes a tap; while the position is requested it is off and shows a spinner. */
    val canUseLocation: Boolean get() = !locating && !saving && !closed

    val canClearLocation: Boolean get() = location != null && !locating && !saving && !closed

    /** 取消 is off while the position is requested or the save runs. */
    val canCancel: Boolean get() = !locating && !saving && !closed

    val saveLook: SaveButtonLook get() = saveButtonLook(canSave, saving)
}

/**
 * Logic of the add and edit store dialog. The store list and the record form both open it. It has no Android types.
 *
 * A tap that starts a request first calls its `begin` function (it returns false when nothing may start, for example a
 * second tap while the first runs), so the screen shows the new state before the request runs; then it calls the
 * function that does the work. Call all functions from one thread, except that the work functions may run on another.
 */
class StoreFormModel private constructor(
    private val stores: StoreService,
    private val source: LocationSource,
    private val original: Store?,
    /** The names of all other stores, disabled ones too, read when the dialog opened. */
    private val otherNames: List<String>,
) {
    private var name = original?.name ?: ""
    private var note = original?.note ?: ""
    private var position: GeoPoint? = original?.location

    @Volatile private var locating = false
    @Volatile private var saving = false
    private var closed = false
    private var savedStore: Store? = null

    /** A save found that another store took the name; the error stays until the name changes. */
    private var nameTakenAtSave = false
    private var message: UserMessage? = null

    /** The last message that was posted, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var state: StoreFormState = build()
        private set

    fun setName(text: String) {
        if (saving || closed) return
        name = text
        nameTakenAtSave = false
        publish()
    }

    fun setNote(text: String) {
        if (saving || closed) return
        note = text
        publish()
    }

    /** The tap on 使用目前位置. False while a position is requested, a save runs, or the dialog is closed. */
    fun beginLocate(): Boolean {
        if (!state.canUseLocation) return false
        locating = true
        message = null
        publish()
        return true
    }

    /**
     * Requests the position once, with the 10 second limit that starts at the permission answer (see [LocationRequest]).
     * A position replaces the draft location and shows no message; a failure keeps the location as it was and shows its
     * message. Does nothing when [beginLocate] did not start a request.
     */
    suspend fun locate(): StoreFormState {
        if (!locating) return state
        val result = try {
            LocationRequest.request(source)
        } catch (e: CancellationException) {
            locating = false
            publish()
            throw e
        }
        locating = false
        when (result) {
            is LocationResult.Position -> position = result.point
            else -> post(LocationMessages.errorOf(result)!!, isError = true)
        }
        publish()
        return state
    }

    /** The tap on 清除位置: the draft location becomes not set. Off while a position is requested. */
    fun clearLocation(): Boolean {
        if (!state.canClearLocation) return false
        position = null
        publish()
        return true
    }

    /** The tap on 取消: the dialog closes and every unsaved change, the location too, is dropped. False while it may not close. */
    fun cancel(): Boolean {
        if (!state.canCancel) return false
        closed = true
        publish()
        return true
    }

    /** The tap on 儲存: the mask covers the dialog until [save] ends. False when save is off or a save already runs. */
    fun beginSave(): Boolean {
        if (!state.canSave) return false
        saving = true
        message = null
        publish()
        return true
    }

    /**
     * Writes the store. Success closes the dialog with the success message. A name that another store took shows the
     * duplicate message under the name; any other failure shows the failure message of the action. In both failures the
     * dialog stays open with the input and a retry can save. Does nothing when [beginSave] did not start a save.
     */
    fun save(): StoreFormState {
        if (!saving) return state
        val draft = StoreDraft(name = name, location = position, note = note)
        try {
            val saved = if (original == null) stores.add(draft) else stores.update(original.id, draft)
            closed = true
            savedStore = saved
            post(
                if (original == null) "新增成功，商店(${saved.name})已新增。" else "編輯成功，此商店(${saved.name})已更新。",
                isError = false,
            )
        } catch (e: DomainException) {
            if (e.error == DomainError.DuplicateName) nameTakenAtSave = true else postFailure()
        } catch (e: Exception) {
            rethrowCancellation(e)
            postFailure()
        }
        saving = false
        publish()
        return state
    }

    private fun postFailure() =
        post(if (original == null) StoreFormTexts.ADD_FAILED else StoreFormTexts.EDIT_FAILED, isError = true)

    private fun post(text: String, isError: Boolean) {
        val posted = nextMessage(lastPosted, text, isError)
        lastPosted = posted
        message = posted
    }

    private fun publish() {
        state = build()
    }

    private fun build(): StoreFormState {
        val trimmed = name.trim()
        val nameError = when {
            trimmed.length > StoreService.MAX_NAME_LENGTH -> StoreFormTexts.NAME_TOO_LONG
            trimmed.isNotEmpty() && (nameTakenAtSave || otherNames.any { Names.sameName(it, trimmed) }) ->
                StoreFormTexts.NAME_TAKEN
            else -> null
        }
        val noteError = if (note.length > StoreService.MAX_NOTE_LENGTH) StoreFormTexts.NOTE_TOO_LONG else null
        val changed = original == null || trimmed != original.name || position != original.location || note != original.note
        return StoreFormState(
            title = if (original == null) StoreFormTexts.ADD_TITLE else StoreFormTexts.EDIT_TITLE,
            name = name,
            note = note,
            location = position,
            nameError = nameError,
            noteError = noteError,
            locating = locating,
            saving = saving,
            canSave = !saving && !locating && !closed && trimmed.isNotEmpty() && nameError == null && noteError == null && changed,
            message = message,
            closed = closed,
            savedStore = savedStore,
        )
    }

    companion object {
        /** The dialog of a new store. */
        fun add(stores: StoreService, source: LocationSource): StoreFormModel =
            StoreFormModel(stores, source, original = null, otherNames = namesExcept(stores, null))

        /** The dialog of the store [id], disabled or not; null when no such store exists. */
        fun edit(stores: StoreService, source: LocationSource, id: String): StoreFormModel? {
            val store = stores.get(id) ?: return null
            return StoreFormModel(stores, source, original = store, otherNames = namesExcept(stores, id))
        }

        /** A failed read gives no names: the save then finds a duplicate through the service. */
        private fun namesExcept(stores: StoreService, id: String?): List<String> = try {
            stores.list().filter { it.store.id != id }.map { it.store.name }
        } catch (e: Exception) {
            rethrowCancellation(e)
            emptyList()
        }
    }
}
