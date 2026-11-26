package com.accountingapp.presentation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.location.GeoPoint
import com.accountingapp.domain.location.LocationMessages
import com.accountingapp.domain.location.LocationRequest
import com.accountingapp.domain.location.LocationResult
import com.accountingapp.domain.location.LocationSource
import com.accountingapp.domain.store.StoreEntry
import com.accountingapp.domain.store.StoreService
import kotlinx.coroutines.CancellationException
import kotlin.concurrent.Volatile

/** The fixed texts of the store list page (商店-商店清單.md 篩選 and 資料表格). */
object StoreListTexts {
    const val TITLE = "商店清單"
    const val SORT_LABEL = "排序"
    const val ADD = "新增商店"
    const val BACK = "返回"
    const val EMPTY = "尚無商店"

    /** The columns of the table; the distance column shows only in the distance order. */
    val COLUMNS = listOf("#", "名稱", "位置", "距離", "備註", "狀態", "動作")
}

/** The two orders of the store list. [label] is the text of the dropdown option. */
enum class StoreSort(val label: String) {
    DEFAULT("預設順序"),
    DISTANCE("依距離"),
}

/** The action icons of a row. [label] is the tooltip. */
enum class StoreAction(val label: String) {
    EDIT("編輯"),
    DISABLE("停用"),
    ENABLE("啟用"),
}

/** The icons of a row by state: `edit` for both, `visibility_off` for an enabled store, `visibility` for a disabled one. */
fun storeActions(enabled: Boolean): List<StoreAction> =
    if (enabled) listOf(StoreAction.EDIT, StoreAction.DISABLE) else listOf(StoreAction.EDIT, StoreAction.ENABLE)

fun storeStateLabel(enabled: Boolean): String = if (enabled) "啟用中" else "已停用"

/** One store of the table, with texts ready to show. The full [name] and [noteText] are the tooltips. */
data class StoreRow(
    val id: String,
    /** From 1, after the ordering of the whole list (enabled stores first). */
    val number: Int,
    val name: String,
    /** 已設定 or `-`. */
    val locationText: String,
    /** The distance, or `-` for a store without location; null in the default order, which has no distance column. */
    val distanceText: String?,
    /** The note, or `-` when there is none. */
    val noteText: String,
    val enabled: Boolean,
    val stateText: String,
    val actions: List<StoreAction>,
) {
    /** The location line of the card (frame 90:46). */
    val summaryLocation: String get() = "位置 $locationText"

    /** The distance line of the card; null in the default order. */
    val summaryDistance: String? get() = distanceText?.let { "距離 $it" }

    /** The note line of the card. */
    val summaryNote: String get() = "備註 $noteText"
}

/** The disable dialog (size S). While [saving], a mask with a spinner covers it and its buttons take no tap. */
data class StoreDisableDialog(val storeId: String, val storeName: String, val saving: Boolean) {
    val title: String get() = "停用"
    val body: String get() = "是否確認停用此商店($storeName)？停用後新增紀錄時無法選擇此商店，既有紀錄不變，可隨時重新啟用。"
    val cancelLabel: String get() = "取消"
    val confirmLabel: String get() = "確認"
    val buttonLook: DialogButtonLook get() = dialogButtonLook(saving)
}

/**
 * What the list page shows. While [loading] the table area shows a loading indicator (at the entry, and while the
 * position of the distance order is requested). [sortEnabled] is false while the position is requested. [busy] is the
 * mask over the list while a store is enabled. [emptyText] is set only after a successful read that found no store.
 * [formOpen] is true while the add and edit dialog is open ([StoreListModel.form] holds its logic).
 */
data class StoreListState(
    val sort: StoreSort,
    val loading: Boolean,
    val sortEnabled: Boolean,
    val rows: List<StoreRow>,
    val emptyText: String?,
    val busy: Boolean,
    val message: UserMessage?,
    val disableDialog: StoreDisableDialog?,
    val formOpen: Boolean,
) {
    /** The distance column shows only in the distance order. */
    val showsDistance: Boolean get() = sort == StoreSort.DISTANCE
}

/**
 * The rows of the last successful read in the default order. The app keeps one for its whole run, so that a failed
 * query on a later visit of the page can show the rows of the last successful query.
 */
class StoreListMemory {
    internal var rows: List<StoreRow>? = null
}

/**
 * Logic of the store list page and of its disable dialog; the add and edit dialog is [StoreFormModel]. It has no
 * Android types. The position comes from [source]; the 10 second limit of the position request is [LocationRequest]
 * (virtual time in a test).
 *
 * Reads and writes run in the call that does them; the caller runs those calls off the main thread and shows the
 * state meanwhile. A tap that starts something first calls its `begin` function (false: nothing may start, for example
 * a second tap while an action runs), so the screen shows the loading state or the mask before the work starts.
 * Call the `begin` and `tap` functions from one thread (the main thread of the screen).
 */
class StoreListModel(
    private val stores: StoreService,
    private val source: LocationSource,
    private val memory: StoreListMemory = StoreListMemory(),
) {
    @Volatile private var pendingLoad = false
    @Volatile private var pendingSort: StoreSort? = null

    /** The position of the last distance order; the list keeps its distances until the user chooses the order again. */
    private var here: GeoPoint? = null

    /** The last posted message, shown or not: the serial of the next one counts on from it. */
    private var lastPosted: UserMessage? = null

    var form: StoreFormModel? = null
        private set

    var state: StoreListState = enteredState()
        private set

    /** True while the first read of the entry waits for [load]. */
    val needsLoad: Boolean get() = pendingLoad

    /**
     * True when a tap on the sort dropdown, an icon, or the add button starts something. False while the list loads, a
     * position is requested, a store is enabled, a dialog is open, or a read waits: such a tap starts nothing.
     */
    val acceptsTaps: Boolean
        get() = !(state.loading || state.busy || pendingLoad || pendingSort != null || state.disableDialog != null || form != null)

    /** Enters the page: default order, loading. The rows of the last successful read stay for a failed read. */
    fun open(): StoreListState {
        pendingLoad = true
        pendingSort = null
        here = null
        form = null
        state = enteredState()
        return state
    }

    /**
     * Reads the stores of the entry. A failed read keeps the rows of the last successful read (of this visit or an
     * earlier one) and shows the query failure. Does nothing when no read waits.
     */
    fun load(): StoreListState {
        if (!pendingLoad) return state
        state = try {
            val rows = readRows(StoreSort.DEFAULT, null)
            memory.rows = rows
            state.copy(loading = false, rows = rows, emptyText = emptyTextOf(rows), message = null)
        } catch (e: Exception) {
            rethrowCancellation(e)
            state.copy(loading = false, emptyText = memory.rows?.let(::emptyTextOf), message = post(QUERY_FAILED_MESSAGE))
        }
        pendingLoad = false
        return state
    }

    // --- sort ---

    /**
     * The choice of a sort option. By distance the table shows loading and the dropdown is off from now until
     * [completeSort] ends. Choosing the default order when it is chosen already starts nothing; choosing the distance order
     * again asks for a new position. False when the page takes no tap ([acceptsTaps]).
     */
    fun beginSort(sort: StoreSort): Boolean {
        if (!acceptsTaps) return false
        if (sort == StoreSort.DEFAULT && state.sort == StoreSort.DEFAULT) return false
        pendingSort = sort
        state = if (sort == StoreSort.DISTANCE) state.copy(loading = true, sortEnabled = false, message = null) else state.copy(message = null)
        return true
    }

    /**
     * Does the choice that [beginSort] started. The distance order asks for the position first (permission, then at
     * most 10 seconds from the permission answer). A denied permission, a missing position, or a failed read keeps the
     * sort and the rows as they were and shows the message of the failure.
     */
    suspend fun completeSort(): StoreListState {
        val sort = pendingSort ?: return state
        try {
            state = if (sort == StoreSort.DISTANCE) byDistance() else byDefaultOrder()
        } catch (e: CancellationException) {
            state = state.copy(loading = false, sortEnabled = true)
            throw e
        } finally {
            pendingSort = null
        }
        return state
    }

    private suspend fun byDistance(): StoreListState {
        val result = LocationRequest.request(source)
        val point = (result as? LocationResult.Position)?.point
            ?: return sortKept(LocationMessages.errorOf(result)!!)
        val rows = try {
            readRows(StoreSort.DISTANCE, point)
        } catch (e: Exception) {
            rethrowCancellation(e)
            return sortKept(QUERY_FAILED_MESSAGE)
        }
        here = point
        return state.copy(
            sort = StoreSort.DISTANCE, loading = false, sortEnabled = true, rows = rows, emptyText = emptyTextOf(rows),
        )
    }

    private fun byDefaultOrder(): StoreListState {
        val rows = try {
            readRows(StoreSort.DEFAULT, null)
        } catch (e: Exception) {
            rethrowCancellation(e)
            return sortKept(QUERY_FAILED_MESSAGE)
        }
        memory.rows = rows
        return state.copy(sort = StoreSort.DEFAULT, rows = rows, emptyText = emptyTextOf(rows))
    }

    /** The sort and the rows stay; the loading ends, the dropdown works again, and the error shows. */
    private fun sortKept(text: String): StoreListState =
        state.copy(loading = false, sortEnabled = true, message = post(text))

    // --- enable ---

    /** The tap on `visibility`: the mask covers the list until [enable] ends. False when the page takes no tap. */
    fun beginEnable(): Boolean {
        if (!acceptsTaps) return false
        state = state.copy(busy = true, message = null)
        return true
    }

    /**
     * Enables the store. Success and an already enabled store reload the list (in the sort that is shown) and show their
     * message; a failed write keeps the store disabled, ends the mask, and shows the failure message. Does nothing when
     * [beginEnable] did not start it.
     */
    fun enable(id: String): StoreListState {
        if (!state.busy) return state
        try {
            val store = stores.enable(id)
            reload("啟用成功，此商店(${store.name})已啟用。", isError = false)
        } catch (e: DomainException) {
            val name = nameOf(id)
            if (e.error == DomainError.StoreNotDisabled && name != null) {
                reload("啟用失敗，此商店($name)已啟用。", isError = true)
            } else {
                enableFailed()
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            enableFailed()
        }
        return state
    }

    private fun enableFailed() {
        state = state.copy(busy = false, message = post("啟用失敗，請重新操作。"))
    }

    // --- add and edit dialog ---

    /** The tap on the add button: the dialog opens. Null when the page takes no tap. */
    fun tapAdd(): StoreFormModel? {
        if (!acceptsTaps) return null
        return open(StoreFormModel.add(stores, source))
    }

    /** The tap on `edit`: the dialog of the store opens. Null when the page takes no tap or the store cannot be read. */
    fun tapEdit(id: String): StoreFormModel? {
        if (!acceptsTaps) return null
        val opened = try {
            StoreFormModel.edit(stores, source, id)
        } catch (e: Exception) {
            rethrowCancellation(e)
            state = state.copy(message = post(QUERY_FAILED_MESSAGE))
            null
        }
        return opened?.let(::open)
    }

    private fun open(opened: StoreFormModel): StoreFormModel {
        form = opened
        state = state.copy(formOpen = true, message = null)
        return opened
    }

    /** The tap on 取消 of the dialog. False while the dialog may not close (a position is requested or the save runs). */
    fun cancelForm(): Boolean {
        val open = form ?: return false
        if (!open.cancel()) return false
        form = null
        state = state.copy(formOpen = false)
        return true
    }

    /** The tap on 儲存 of the dialog: see [StoreFormModel.beginSave]. */
    fun beginSaveForm(): Boolean = form?.beginSave() ?: false

    /**
     * Saves the dialog. On success the dialog closes, the list reloads, and the page shows the success message of the
     * save. On a failure the dialog stays open and [StoreFormModel.state] holds the message or the field error.
     */
    fun saveForm(): StoreListState {
        val open = form ?: return state
        val saved = open.save()
        if (saved.closed) {
            form = null
            reload(saved.message?.text ?: "", isError = false)
        }
        return state
    }

    // --- disable dialog ---

    /** The tap on `visibility_off`: the dialog opens. False when the page takes no tap or the store cannot be read. */
    fun tapDisable(id: String): Boolean {
        if (!acceptsTaps) return false
        val store = try {
            stores.get(id)
        } catch (e: Exception) {
            rethrowCancellation(e)
            state = state.copy(message = post(QUERY_FAILED_MESSAGE))
            return false
        } ?: return false
        state = state.copy(disableDialog = StoreDisableDialog(id, store.name, saving = false), message = null)
        return true
    }

    /** 取消: the dialog closes and the store stays. Does nothing while the disable runs. */
    fun cancelDisable(): StoreListState {
        val dialog = state.disableDialog ?: return state
        if (dialog.saving) return state
        state = state.copy(disableDialog = null)
        return state
    }

    /** The tap on 確認: the mask covers the dialog until [confirmDisable] ends. False when a disable already runs. */
    fun beginDisable(): Boolean {
        val dialog = state.disableDialog ?: return false
        if (dialog.saving) return false
        state = state.copy(disableDialog = dialog.copy(saving = true), message = null)
        return true
    }

    /**
     * Disables the store. Success and an already disabled store close the dialog, reload the list, and show their
     * message; a failed write keeps the dialog open without the mask and shows the failure message, and 確認 can be
     * tapped again. Does nothing when [beginDisable] did not start it.
     */
    fun confirmDisable(): StoreListState {
        val dialog = state.disableDialog ?: return state
        if (!dialog.saving) return state
        try {
            stores.disable(dialog.storeId)
            reload("停用成功，此商店(${dialog.storeName})已停用。", isError = false)
        } catch (e: DomainException) {
            if (e.error == DomainError.StoreDisabled) {
                reload("停用失敗，此商店(${dialog.storeName})已停用。", isError = true)
            } else {
                disableFailed(dialog)
            }
        } catch (e: Exception) {
            rethrowCancellation(e)
            disableFailed(dialog)
        }
        return state
    }

    private fun disableFailed(dialog: StoreDisableDialog) {
        state = state.copy(disableDialog = dialog.copy(saving = false), message = post("停用失敗，請重新操作。"))
    }

    // --- reading ---

    /**
     * Reads the list again in the sort that is shown, closes the dialogs, ends the mask, and shows [text]. A failed read
     * keeps the rows and shows the query failure instead.
     */
    private fun reload(text: String, isError: Boolean) {
        val sort = state.sort
        val rows = try {
            readRows(sort, here)
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }
        form = null
        val closed = state.copy(busy = false, disableDialog = null, formOpen = false)
        state = if (rows == null) {
            closed.copy(message = post(QUERY_FAILED_MESSAGE))
        } else {
            memory.rows = if (sort == StoreSort.DEFAULT) rows else defaultRowsOrKeep()
            closed.copy(rows = rows, emptyText = emptyTextOf(rows), message = post(text, isError))
        }
    }

    /** The rows in the default order after a write done in the distance order; a failed read keeps the old memory. */
    private fun defaultRowsOrKeep(): List<StoreRow>? = try {
        readRows(StoreSort.DEFAULT, null)
    } catch (e: Exception) {
        rethrowCancellation(e)
        memory.rows
    }

    /** Enabled stores first, then the disabled ones, each group in the order of the entries; numbered from 1. */
    private fun readRows(sort: StoreSort, point: GeoPoint?): List<StoreRow> {
        val byDistance = sort == StoreSort.DISTANCE && point != null
        val entries = if (byDistance) stores.listByDistance(point) else stores.list()
        val ordered = entries.filter { it.store.enabled } + entries.filter { !it.store.enabled }
        return ordered.mapIndexed { index, entry -> row(index + 1, entry, withDistance = sort == StoreSort.DISTANCE) }
    }

    private fun row(number: Int, entry: StoreEntry, withDistance: Boolean): StoreRow {
        val store = entry.store
        return StoreRow(
            id = store.id,
            number = number,
            name = store.name,
            locationText = if (store.location != null) StoreFormTexts.LOCATION_SET else "-",
            distanceText = if (withDistance) entry.distanceText ?: "-" else null,
            noteText = store.note.ifBlank { "-" },
            enabled = store.enabled,
            stateText = storeStateLabel(store.enabled),
            actions = storeActions(store.enabled),
        )
    }

    private fun emptyTextOf(rows: List<StoreRow>): String? = StoreListTexts.EMPTY.takeIf { rows.isEmpty() }

    /** The name that the user sees for [id]: the row, else the stored store; null when neither is known. */
    private fun nameOf(id: String): String? =
        state.rows.firstOrNull { it.id == id }?.name ?: try {
            stores.get(id)?.name
        } catch (e: Exception) {
            rethrowCancellation(e)
            null
        }

    private fun post(text: String, isError: Boolean = true): UserMessage {
        val posted = nextMessage(lastPosted, text, isError)
        lastPosted = posted
        return posted
    }

    private fun enteredState() = StoreListState(
        sort = StoreSort.DEFAULT,
        loading = true,
        sortEnabled = true,
        rows = memory.rows ?: emptyList(),
        emptyText = null,
        busy = false,
        message = null,
        disableDialog = null,
        formOpen = false,
    )
}
