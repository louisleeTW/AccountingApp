package com.accountingapp.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TEAL_FINANCE_DIALOG_DIM_AMOUNT
import com.accountingapp.app.theme.TEAL_FINANCE_SNACKBAR_SIDE_MARGIN
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceScrimColor
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.CatchUpReloadHold
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.PageKind
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.nextMessage
import com.accountingapp.presentation.pageIsDimmed
import com.accountingapp.presentation.snackbarPlacement

private enum class Tab(val label: String, val icon: ImageVector) {
    Home("首頁", TealFinanceIcons.Home),
    Accounts("帳戶", TealFinanceIcons.Card),
    Categories("分類", TealFinanceIcons.Apps),
    Month("月份", TealFinanceIcons.Calendar),
    Budget("預算", TealFinanceIcons.Wallet),
}

private sealed class Page {
    data class Main(val tab: Tab) : Page()
    data class AccountForm(val editId: String?) : Page()
    data class RecordForm(val editId: String?) : Page()
    data object RecurringList : Page()
    data class RecurringForm(val editId: String?) : Page()
}

/** The kind of each page, for the decision of `:shared` about the end of a catch-up. */
private fun Page.kind(): PageKind = when (this) {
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
    is Page.RecurringForm -> PageKind.RecurringForm
}

/**
 * [starts] counts the starts of the activity (`onStart`: the app opens, or returns to the foreground). Each new value asks
 * the [AppContainer.catchUp] coordinator for a catch-up run of the recurring records.
 */
@Composable
fun AppRoot(app: AppContainer, starts: Int = 0) {
    var page by remember { mutableStateOf<Page>(Page.Main(Tab.Home)) }
    var returnTab by remember { mutableStateOf(Tab.Home) }
    var reload by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<UserMessage?>(null) }
    // Whether a dialog of the page that is open is open (reported by the page), and the reload that it holds back.
    var dialogOpen by remember { mutableStateOf(false) }
    val reloadHold = remember { CatchUpReloadHold() }
    // Set by the link 前往新增分類 of the recurring rule form: the category list opens with the add dialog on this type.
    var pendingCategoryAdd by remember { mutableStateOf<CategoryType?>(null) }
    val snackbar = remember { SnackbarHostState() }
    // The dialogs that are open (each registers in `DialogDim`) and the space under the page content (the bottom bar, or the
    // system inset): the snackbar and the dim are drawn here, above the Scaffold, so that the snackbar is above the dim.
    val dialogLayers = remember { DialogLayers() }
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
            FormLink.ToAddAccount -> { returnTab = Tab.Accounts; page = Page.AccountForm(null) }
            is FormLink.ToAddCategory -> { pendingCategoryAdd = link.type; page = Page.Main(Tab.Categories) }
        }
    }
    fun back(text: String?, error: Boolean) {
        text?.let { say(it, error) }
        reload++
        page = Page.Main(returnTab)
    }

    val current = page
    if (current is Page.Main && current.tab != Tab.Home) BackHandler { page = Page.Main(Tab.Home); reload++ }
    if (current is Page.RecurringList) BackHandler { page = Page.Main(Tab.Home); reload++ }

    CompositionLocalProvider(LocalDialogLayers provides dialogLayers) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                bottomBar = {
                    if (current is Page.Main) {
                        NavigationBar {
                            Tab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = current.tab == tab,
                                    onClick = { page = Page.Main(tab); reload++ },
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
                            )
                            Tab.Accounts -> AccountListScreen(
                                app, reload, ::say,
                                onAdd = { returnTab = Tab.Accounts; page = Page.AccountForm(null) },
                                onEdit = { returnTab = Tab.Accounts; page = Page.AccountForm(it) },
                                onDialogChange = ::dialogChanged,
                            )
                            Tab.Categories -> CategoryScreen(
                                app, reload, ::say, ::dialogChanged, pendingCategoryAdd,
                            ) { pendingCategoryAdd = null }
                            Tab.Month -> MonthlyScreen(app, reload, ::say) { returnTab = Tab.Month; page = Page.RecordForm(it) }
                            Tab.Budget -> BudgetScreen(app, reload, ::say)
                        }
                        is Page.AccountForm -> AccountFormScreen(app, current.editId, ::say, ::back)
                        is Page.RecordForm -> TransactionFormScreen(app, current.editId, onDone = ::back, onLink = ::openLink)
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
            // The dim of the dialogs. A dialog window dims nothing here (`DialogDim`), because a dim of that window would cover the
            // snackbar too. Touches are taken by the dialog window, not by this layer.
            val dim by animateFloatAsState(
                targetValue = if (pageIsDimmed(dialogLayers.count)) TEAL_FINANCE_DIALOG_DIM_AMOUNT else 0f,
                animationSpec = tween(durationMillis = 150),
                label = "dialogDim",
            )
            if (dim > 0f) Box(Modifier.fillMaxSize().background(tealFinanceScrimColor(MaterialTheme.colorScheme, dim)))
            // The snackbar is the last layer: above the page and above the dim of a dialog, at the place of the page (`:shared`
            // `snackbarPlacement`). It is the only snackbar host, so a message shows once, with or without a dialog.
            val placement = snackbarPlacement(current.kind())
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = TEAL_FINANCE_SNACKBAR_SIDE_MARGIN)
                    .padding(bottom = contentBottom + placement.bottomOffsetDp.dp),
            ) { data -> TealFinanceSnackbar(data.visuals.message, placement.style) }
        }
    }
}
