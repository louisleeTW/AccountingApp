package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_SIDE_MARGIN
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.CardPageNavigation
import com.accountingapp.presentation.CatchUpReloadHold
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.PaymentFormEntry
import com.accountingapp.presentation.PaymentFormOrigin
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.nextMessage
import com.accountingapp.presentation.snackbarPlacement
import com.accountingapp.presentation.takesKeyboardInset
import com.accountingapp.presentation.pageShowsSnackbar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

internal enum class Tab(val label: String, val icon: ImageVector) {
    Home("首頁", TealFinanceIcons.Home),
    Accounts("帳戶", TealFinanceIcons.Card),
    Categories("分類", TealFinanceIcons.Apps),
    Month("月份", TealFinanceIcons.Calendar),
    Budget("預算", TealFinanceIcons.Wallet),
}

/**
 * True only for the entry of the month list that follows the return from the edit of a record that was opened from the month list:
 * the list then reads the month that was selected (月度檢視-月份清單 情境 點擊紀錄列). Every other entry (a tap on the bottom bar) opens
 * the current month. `AppRoot` remembers one per composition, so a recreated activity (which shows Home) starts without it.
 */
internal class MonthReturnSignal {
    var returning by mutableStateOf(false)
        private set

    /** The edit of a record or an account ends and the page of [returnTab] shows again. */
    fun onBackFromRecord(returnTab: Tab) {
        returning = returnTab == Tab.Month
    }

    /** Any tap on the bottom bar: the entry is a normal one. */
    fun onBarTap() {
        returning = false
    }
}

internal sealed class Page {
    data class Main(val tab: Tab) : Page()
    data class AccountForm(val editId: String?) : Page()
    data class RecordForm(val editId: String?) : Page()
    data object RecurringList : Page()
    /** The store list, opened from the home page; it keeps the bottom bar with 首頁 selected (frame 90:2). */
    data object StoreList : Page()
    data class RecurringForm(val editId: String?) : Page()
    /** The points account page, opened from a points row of the account list; it has no bottom bar (frames 214:103 and the others). */
    data class PointsAccount(val accountId: String) : Page()
    /** The card page, opened from a card row of the account list; it has no bottom bar (frames 198:29 and the others). */
    data class CardPage(val cardId: String) : Page()
    /** The card add form ([editId] null) or edit form, opened from the account list or the card page; it has no bottom bar (frames 200:28 and the others). */
    data class CardForm(val editId: String?) : Page()
    /**
     * The payment form of the card [cardId]: an add ([entry] `Add`) or the edit of a payment, opened from the card page; [origin] is the page that
     * opened it. It has no bottom bar (frames 202:584 and the others).
     */
    data class PaymentForm(val cardId: String, val entry: PaymentFormEntry, val origin: PaymentFormOrigin) : Page()
    /** The reconciliation page, opened by the button 對帳 of the home page; it has no bottom bar (frames 260:3 and the others). */
    data object Reconciliation : Page()
}

/** The kind of each page, for the decision of `:shared` about the end of a catch-up. */
internal fun Page.kind(): PageKind = when (this) {
    is Page.Main -> when (tab) {
        Tab.Home -> PageKind.Home
        Tab.Accounts -> PageKind.AccountList
        Tab.Categories -> PageKind.CategoryList
        Tab.Month -> PageKind.MonthList
        Tab.Budget -> PageKind.Budget
    }
    is Page.AccountForm -> PageKind.AccountForm
    is Page.RecordForm -> PageKind.RecordForm
    Page.RecurringList -> PageKind.RecurringList
    // A page that opens from the home page, with the bottom bar: the snackbar and the catch-up treat it as the home page.
    Page.StoreList -> PageKind.Home
    is Page.RecurringForm -> PageKind.RecurringForm
    is Page.PointsAccount -> PageKind.PointsAccount
    is Page.CardPage -> PageKind.CardPage
    is Page.CardForm -> PageKind.CardForm
    is Page.PaymentForm -> paymentFormPageKind(entry)
    // A page of the account area with no bottom bar and no text field of its own: it takes the snackbar 16 above the screen bottom, the
    // reload after a catch-up, and no keyboard inset, as the card page does.
    Page.Reconciliation -> PageKind.CardPage
}

/**
 * [starts] counts the starts of the activity (`onStart`: the app opens, or returns to the foreground). Each new value asks
 * the [AppContainer.catchUp] coordinator for a catch-up run of the recurring records.
 */
@Composable
fun AppRoot(app: AppContainer, starts: Int = 0) {
    var page by remember { mutableStateOf<Page>(Page.Main(Tab.Home)) }
    var returnTab by remember { mutableStateOf(Tab.Home) }
    // The card page that the record form was opened from (a tap on a card expense or a card refund): the end of the form returns to it.
    var recordReturnCard by remember { mutableStateOf<String?>(null) }
    val monthReturn = remember { MonthReturnSignal() }
    var reload by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<UserMessage?>(null) }
    // Whether a dialog of the page that is open is open (reported by the page), and the reload that it holds back.
    var dialogOpen by remember { mutableStateOf(false) }
    val reloadHold = remember { CatchUpReloadHold() }
    // Set by the link 前往新增分類 of the recurring rule form: the category list opens with the add dialog on this type.
    var pendingCategoryAdd by remember { mutableStateOf<CategoryType?>(null) }
    val snackbar = remember { SnackbarHostState() }
    // The dialogs that are open (each registers in `DialogDim`) and the space under the page content (the bottom bar, or the
    // system inset). The top dialog window dims the whole screen; while a dialog is open it shows the snackbar above its dim.
    val dialogLayers = remember { DialogLayers(snackbar) }
    var contentBottom by remember { mutableStateOf(0.dp) }
    // The state of the catch-up. It comes from the coordinator of the process, which also holds the run, so a screen that
    // is created again during the run (rotation, system theme change) reads the state that is current, not a copy.
    val catchUp by app.catchUp.stateFlow.collectAsState()

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it.text) }
    }
    fun say(text: String, error: Boolean) { message = nextMessage(message, text, error) }

    // Catch-up of the recurring records at the app start and at each return to the foreground. The run belongs to the
    // process (`AppContainer.catchUpScope`), not to this composition: a recreation of the activity does not cancel it.
    LaunchedEffect(starts) {
        if (starts > 0) app.startCatchUp()
    }
    // The end of a run: `catchUpEffect` of `:shared` decides the message and the reload for the page that is open. A run
    // that ends while no activity exists waits here for the next one. This effect lives as long as this composition.
    LaunchedEffect(Unit) {
        app.catchUp.outcomes.collect { outcome ->
            val effect = reloadHold.onOutcome(page.kind(), dialogOpen, outcome)
            effect.message?.let { say(it, effect.isError) }
            if (effect.reload) reload++
        }
    }
    // A dialog that held a reload back closes: the page reads now.
    fun dialogChanged(open: Boolean) {
        dialogOpen = open
        if (reloadHold.onDialogChanged(open)) reload++
    }
    // The links of the record form and of the recurring rule form leave the form without keeping its input.
    fun openLink(link: FormLink) {
        when (link) {
            // The account form returns to the account list after a save or a cancel.
            FormLink.ToAddAccount -> { recordReturnCard = null; returnTab = Tab.Accounts; page = Page.AccountForm(null) }
            is FormLink.ToAddCategory -> { recordReturnCard = null; pendingCategoryAdd = link.type; page = Page.Main(Tab.Categories) }
        }
    }
    fun back(text: String?, error: Boolean) {
        text?.let { say(it, error) }
        reload++
        val card = recordReturnCard
        recordReturnCard = null
        if (card != null) {
            // The edit of a card record ends: the card page shows again and reads its rows again.
            monthReturn.onBackFromRecord(Tab.Accounts)
            page = Page.CardPage(card)
        } else {
            monthReturn.onBackFromRecord(returnTab)
            page = Page.Main(returnTab)
        }
    }
    // A tap on a record of the card page: the existing edit of a record opens; a tap on a payment row or on 繳款 opens the payment form.
    fun openFromCardPage(cardId: String, navigation: CardPageNavigation) {
        when (navigation) {
            is CardPageNavigation.Record -> { recordReturnCard = cardId; page = Page.RecordForm(navigation.recordId) }
            // The edit form of the card; its end returns to the card page (信用卡-新增編輯.md 情境).
            CardPageNavigation.EditCard -> { recordReturnCard = null; page = Page.CardForm(cardId) }
            // The payment form: an add for this card, or the edit of a payment row (信用卡-信用卡頁.md 點擊繳款, 點擊紀錄列); its end returns to the card page.
            is CardPageNavigation.Payment -> { recordReturnCard = null; page = Page.PaymentForm(cardId, PaymentFormEntry.Edit(navigation.paymentId), PaymentFormOrigin.CardPage) }
            CardPageNavigation.NewPayment -> { recordReturnCard = null; page = Page.PaymentForm(cardId, PaymentFormEntry.Add(cardId), PaymentFormOrigin.CardPage) }
        }
    }
    // The card form ends: the page before it shows again and reads again, with the message (an error or a success). The model can name the
    // card page or the account list ([cardFormDestination]).
    fun leaveCardForm(editId: String?, leave: CardFormLeave) {
        leave.message?.let { say(it, leave.isError) }
        reload++
        monthReturn.onBackFromRecord(Tab.Accounts)
        when (val destination = cardFormDestination(editId, leave.target)) {
            CardFormDestination.AccountList -> { returnTab = Tab.Accounts; page = Page.Main(Tab.Accounts) }
            is CardFormDestination.CardPage -> page = Page.CardPage(destination.cardId)
        }
    }

    // The payment form ends: the page before it shows again (it reads again when the form says so), with the message (an error or a success).
    fun leavePaymentForm(cardId: String, leave: PaymentFormLeave) {
        leave.message?.let { say(it, leave.isError) }
        if (leave.reload) reload++
        when (val destination = paymentFormDestination(leave.returnTo, cardId)) {
            is PaymentFormDestination.CardPage -> {
                monthReturn.onBackFromRecord(Tab.Accounts)
                page = Page.CardPage(destination.cardId)
            }
            is PaymentFormDestination.MonthList -> {
                returnTab = Tab.Month
                monthReturn.onBackFromRecord(Tab.Month)
                page = Page.Main(Tab.Month)
            }
        }
    }

    val current = page
    if (current is Page.Main && current.tab != Tab.Home) BackHandler { page = Page.Main(Tab.Home); reload++ }
    if (current is Page.RecurringList) BackHandler { page = Page.Main(Tab.Home); reload++ }
    if (current is Page.StoreList) BackHandler { page = Page.Main(Tab.Home); reload++ }
    // The system back key of the reconciliation page returns to the home page, as `arrow_back` does; the home page reads again.
    if (current is Page.Reconciliation) BackHandler { page = Page.Main(Tab.Home); reload++ }
    // The system back key of the points account page returns to the account list, as `arrow_back` does.
    if (current is Page.PointsAccount) BackHandler { back(null, false) }
    // The system back key of the card page returns to the account list, as `arrow_back` does.
    if (current is Page.CardPage) BackHandler { back(null, false) }

    CompositionLocalProvider(LocalDialogLayers provides dialogLayers) {
        // A form page moves above the keyboard (`takesKeyboardInset` of `:shared`). `imePadding` sits outside the Scaffold, so the
        // Scaffold reads the system inset that it already consumed: with the keyboard open the bottom padding is the keyboard
        // height once (not the keyboard plus the navigation bar), and the snackbar slot below follows the page. Without the keyboard
        // `imePadding` is 0 and consumes nothing, so the Scaffold padding and the snackbar offset are the values they were.
        val keyboardInset = if (current.kind().takesKeyboardInset()) Modifier.imePadding() else Modifier
        Box(Modifier.fillMaxSize().then(keyboardInset)) {
            Scaffold(
                bottomBar = {
                    if (current is Page.Main || current is Page.StoreList) {
                        val selectedTab = (current as? Page.Main)?.tab ?: Tab.Home
                        NavigationBar {
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { monthReturn.onBarTap(); page = Page.Main(tab); reload++ },
                                    icon = { Icon(tab.icon, contentDescription = null) },
                                    label = { Text(tab.label) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        unselectedIconColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                        unselectedTextColor = tealFinanceSecondaryTextColor(MaterialTheme.colorScheme),
                                    ),
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                val bottom = padding.calculateBottomPadding()
                SideEffect { contentBottom = bottom }
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (current) {
                        is Page.Main -> when (current.tab) {
                            Tab.Home -> HomeScreen(
                                app, reload, catchUp.holdsHome, ::say,
                                onAddRecord = { returnTab = Tab.Home; page = Page.RecordForm(null) },
                                onOpenRecurring = { page = Page.RecurringList },
                                onOpenStores = { page = Page.StoreList },
                                onOpenReconciliation = { page = Page.Reconciliation },
                            )
                            Tab.Accounts -> AccountListScreen(
                                app, reload, ::say,
                                onAdd = { returnTab = Tab.Accounts; page = Page.AccountForm(null) },
                                onEdit = { returnTab = Tab.Accounts; page = Page.AccountForm(it) },
                                onDialogChange = ::dialogChanged,
                                onOpenPoints = { returnTab = Tab.Accounts; page = Page.PointsAccount(it) },
                                onOpenCard = { returnTab = Tab.Accounts; page = Page.CardPage(it) },
                                onAddCard = { returnTab = Tab.Accounts; page = Page.CardForm(null) },
                            )
                            Tab.Categories -> CategoryScreen(
                                app, reload, ::say, ::dialogChanged, pendingCategoryAdd,
                            ) { pendingCategoryAdd = null }
                            Tab.Month -> MonthlyScreen(
                app, reload, ::say, monthReturn.returning,
                onOpenRecord = { returnTab = Tab.Month; page = Page.RecordForm(it) },
                // The edit of a payment row: it returns to the month list of the month in view (the card is not needed to return there).
                onOpenPayment = { paymentId, month -> returnTab = Tab.Month; page = Page.PaymentForm("", PaymentFormEntry.Edit(paymentId), PaymentFormOrigin.MonthList(month)) },
            )
                            Tab.Budget -> BudgetScreen(app, reload, ::say)
                        }
                        is Page.StoreList -> StoreListScreen(
                            app, ::say, ::dialogChanged,
                            onBack = { page = Page.Main(Tab.Home); reload++ },
                        )
                        is Page.Reconciliation -> ReconciliationScreen(
                            app, reload, ::say, ::dialogChanged,
                            onBack = { page = Page.Main(Tab.Home); reload++ },
                        )
                        is Page.PointsAccount -> PointsAccountScreen(
                            app, current.accountId, reload, ::say, ::dialogChanged,
                            onBack = { back(null, false) },
                            // The account is gone or is not a points account: the list shows the message of the page.
                            onLeave = { text -> back(text, true) },
                        )
                        is Page.CardPage -> CardPageScreen(
                            app, current.cardId, reload, ::say, ::dialogChanged,
                            onBack = { back(null, false) },
                            // The card cannot be read: the account list shows the message of the page.
                            onLeave = { text -> back(text, true) },
                            onNavigate = { openFromCardPage(current.cardId, it) },
                        )
                        is Page.AccountForm -> AccountFormScreen(app, current.editId, ::say, ::back)
                        is Page.CardForm -> CardFormScreen(
                            app, current.editId, ::say,
                            onLeave = { leaveCardForm(current.editId, it) },
                            // The account form returns to the account list after a save or a cancel; the input of this form is not kept.
                            onLink = ::openLink,
                        )
                        is Page.PaymentForm -> PaymentFormScreen(
                            app, current.entry, current.origin, ::say,
                            onLeave = { leavePaymentForm(current.cardId, it) },
                        )
                        is Page.RecordForm -> TransactionFormScreen(app, current.editId, onDone = ::back, onLink = ::openLink, onMessage = ::say)
                        is Page.RecurringList -> RecurringListScreen(
                            app, reload, ::say, ::dialogChanged,
                            onBack = { page = Page.Main(Tab.Home); reload++ },
                            onAdd = { page = Page.RecurringForm(null) },
                            onEdit = { page = Page.RecurringForm(it) },
                        )
                        is Page.RecurringForm -> RecurringFormScreen(
                            app, current.editId, ::say,
                            onDone = { text, error ->
                                text?.let { say(it, error) }
                                page = Page.RecurringList
                            },
                            onLink = ::openLink,
                        )
                    }
                }
            }
            // The slot of the snackbar: above the page, at the place of the page (`:shared` `snackbarPlacement`). The page shows the
            // snackbar here while no dialog is open; while a dialog is open the top dialog shows it at this place on the screen,
            // above its dim (`DialogDim`), and this host shows nothing, so a message shows once.
            val placement = snackbarPlacement(current.kind())
            SideEffect { dialogLayers.style = placement.style }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = TEAL_FINANCE_SNACKBAR_SIDE_MARGIN)
                    .padding(bottom = contentBottom + placement.bottomOffsetDp.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { coordinates ->
                        val topLeft = coordinates.positionOnScreen()
                        dialogLayers.slot = Rect(topLeft, Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
                    },
                contentAlignment = Alignment.BottomCenter,
            ) {
                if (pageShowsSnackbar(dialogLayers.open)) {
                    SnackbarHost(snackbar) { data -> TealFinanceSnackbar(data.visuals.message, placement.style) }
                }
            }
        }
    }
}
