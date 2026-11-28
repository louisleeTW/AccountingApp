package com.accountingapp.presentation

import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationMessages
import com.accountingapp.domain.location.LocationRequest
import com.accountingapp.domain.location.LocationResult
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.Store
import com.accountingapp.domain.store.StoreEntry
import com.accountingapp.domain.store.StoreOrdering
import com.accountingapp.domain.store.StoreService
import kotlinx.coroutines.CancellationException
import kotlin.concurrent.Volatile

/** The fixed texts of the 選擇商店 Dialog (收支紀錄-新增編輯.md 選擇商店 Dialog). */
object StorePickerTexts {
    const val TITLE = "選擇商店"
    const val SORT_LABEL = "排序"
    const val ADD = "新增商店"
    const val CANCEL = "取消"
    const val EMPTY = "尚無商店，請先新增商店。"
}

/** A position source for a form that has none: the permission is never given. */
object NoLocationSource : LocationSource {
    override suspend fun permissionGranted(): Boolean = false

    override suspend fun positionOrNull(): GeoPoint? = null
}

/** One store of the dialog list. [distanceText] is set only in the distance order and only for a store with a location. */
data class StorePickerRow(val id: String, val name: String, val distanceText: String?)

/**
 * What the dialog shows. While [loading] the list shows a loading indicator and [sortEnabled] is false (the position is
 * requested). [emptyText] is set when no store can be chosen. [addFormOpen] is true while the add store dialog is open
 * ([StorePickerModel.addForm] holds its logic). [closed] is true once the dialog ended with a store or with 取消.
 */
data class StorePickerState(
    val sort: StoreSort,
    val loading: Boolean,
    val sortEnabled: Boolean,
    val rows: List<StorePickerRow>,
    val emptyText: String?,
    val message: UserMessage?,
    val addFormOpen: Boolean,
    val closed: Boolean,
) {
    /** The distance shows beside a name only in the distance order. */
    val showsDistance: Boolean get() = sort == StoreSort.DISTANCE
}

/**
 * Logic of the 選擇商店 Dialog of the record form. It has no Android types. [entries] are the stores that can be chosen
 * (the form decides which: enabled stores, and the disabled store that the edited record keeps); the dialog sorts them
 * with the shared rules of [StoreOrdering] and reads nothing. The position comes from [source], with the 10 second limit
 * of [LocationRequest] (virtual time in a test). [onClose] gets the chosen store, or null for 取消; it runs once.
 *
 * A tap that starts something first calls its `begin` function (false: nothing may start), so the screen shows the loading
 * state before the work starts; call all functions from one thread, except that the work functions may run on another.
 */
class StorePickerModel(
    private val entries: List<StoreEntry>,
    private val stores: StoreService,
    private val source: LocationSource,
    private val onClose: (Store?) -> Unit,
) {
    @Volatile private var pendingSort: StoreSort? = null

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    /** The add store dialog while it is open; its save selects the new store. */
    var addForm: StoreFormModel? = null
        private set

    var state: StorePickerState = StorePickerState(
        sort = StoreSort.DEFAULT,
        loading = false,
        sortEnabled = true,
        rows = rowsOf(StoreOrdering.default(entries), withDistance = false),
        emptyText = StorePickerTexts.EMPTY.takeIf { entries.isEmpty() },
        message = null,
        addFormOpen = false,
        closed = false,
    )
        private set

    /** True when a tap on a store, the sort, 新增商店 or 取消 starts something: not while the position is requested, not under the add dialog. */
    val acceptsTaps: Boolean get() = !(state.closed || state.loading || pendingSort != null || addForm != null)

    // --- sort ---

    /**
     * The choice of a sort option. By distance the list shows loading and the sort is off from now until [completeSort]
     * ends. The default order while it is chosen starts nothing; the distance order again asks for a new position.
     */
    fun beginSort(sort: StoreSort): Boolean {
        if (!acceptsTaps) return false
        if (sort == StoreSort.DEFAULT && state.sort == StoreSort.DEFAULT) return false
        pendingSort = sort
        state = if (sort == StoreSort.DISTANCE) state.copy(loading = true, sortEnabled = false, message = null) else state.copy(message = null)
        return true
    }

    /**
     * Does the choice that [beginSort] started. The distance order asks for the position first (permission, then at most
     * 10 seconds from the permission answer). A denied permission or a missing position keeps the sort and the rows and
     * shows the message of the failure. A dialog that closed meanwhile stays as it is.
     */
    suspend fun completeSort(): StorePickerState {
        val sort = pendingSort ?: return state
        try {
            if (sort == StoreSort.DISTANCE) byDistance() else byDefaultOrder()
        } catch (e: CancellationException) {
            if (!state.closed) state = state.copy(loading = false, sortEnabled = true)
            throw e
        } finally {
            pendingSort = null
        }
        return state
    }

    private suspend fun byDistance() {
        val result = LocationRequest.request(source)
        if (state.closed) return
        val point = (result as? LocationResult.Position)?.point
        state = if (point == null) {
            state.copy(loading = false, sortEnabled = true, message = post(LocationMessages.errorOf(result)!!))
        } else {
            state.copy(
                sort = StoreSort.DISTANCE,
                loading = false,
                sortEnabled = true,
                rows = rowsOf(StoreOrdering.byDistance(entries, point), withDistance = true),
            )
        }
    }

    private fun byDefaultOrder() {
        if (state.closed) return
        state = state.copy(sort = StoreSort.DEFAULT, rows = rowsOf(StoreOrdering.default(entries), withDistance = false))
    }

    // --- choosing and closing ---

    /** The tap on a store: it is selected and the dialog closes. False for a store that is not in the list or when no tap is taken. */
    fun tapStore(id: String): Boolean {
        if (!acceptsTaps) return false
        val store = entries.firstOrNull { it.store.id == id }?.store ?: return false
        close(store)
        return true
    }

    /** The tap on 取消: the dialog closes and the store stays. False when no tap is taken (the add dialog is open). */
    fun cancel(): Boolean {
        if (state.closed || addForm != null) return false
        close(null)
        return true
    }

    // --- 新增商店 ---

    /** The tap on 新增商店: the add store dialog opens. Null when no tap is taken. */
    fun tapAddStore(): StoreFormModel? {
        if (!acceptsTaps) return null
        val opened = StoreFormModel.add(stores, source)
        addForm = opened
        state = state.copy(addFormOpen = true, message = null)
        return opened
    }

    /** 取消 of the add dialog: it closes and this dialog shows again with the input unchanged. False while the add dialog may not close. */
    fun cancelAddStore(): Boolean {
        val open = addForm ?: return false
        if (!open.cancel()) return false
        addForm = null
        state = state.copy(addFormOpen = false)
        return true
    }

    /** The tap on 儲存 of the add dialog: see [StoreFormModel.beginSave]. */
    fun beginSaveNewStore(): Boolean = addForm?.beginSave() ?: false

    /**
     * Saves the add dialog. On success this dialog closes and the new store is chosen; on a failure the add dialog stays
     * open with its input and [StoreFormModel.state] holds the message or the field error.
     */
    fun saveNewStore(): StorePickerState {
        val open = addForm ?: return state
        val saved = open.save()
        val store = saved.savedStore
        if (saved.closed && store != null) {
            addForm = null
            close(store)
        }
        return state
    }

    private fun close(store: Store?) {
        state = state.copy(closed = true, addFormOpen = false, loading = false)
        onClose(store)
    }

    private fun rowsOf(sorted: List<StoreEntry>, withDistance: Boolean): List<StorePickerRow> =
        sorted.map { StorePickerRow(it.store.id, it.store.name, if (withDistance) it.distanceText else null) }

    private fun post(text: String): UserMessage {
        val posted = nextMessage(lastPosted, text, isError = true)
        lastPosted = posted
        return posted
    }
}
