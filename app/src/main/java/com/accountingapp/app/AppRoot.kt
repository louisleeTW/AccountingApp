package com.accountingapp.app

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.accountingapp.app.theme.TealFinanceIcons
import com.accountingapp.app.theme.tealFinanceSecondaryTextColor
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.presentation.FormLink
import com.accountingapp.presentation.UserMessage
import com.accountingapp.presentation.nextMessage
import kotlinx.coroutines.launch

private val RECORD_FORM_SNACKBAR_OFFSET = 88.dp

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
    // Set by the link 前往新增分類 of the recurring rule form: the category list opens with the add dialog on this type.
    var pendingCategoryAdd by remember { mutableStateOf<CategoryType?>(null) }
    val snackbar = remember { SnackbarHostState() }
    // The catch-up state is an immutable value, so the home page redraws when it changes (see CatchUpState).
    var catchUp by remember { mutableStateOf(app.catchUp.state) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it.text) }
    }
    fun say(text: String, error: Boolean) { message = nextMessage(message, text, error) }

    // Catch-up of the recurring records at the app start and at each return to the foreground. The run lives in the scope
    // of the root, not in this effect, so the next start (which changes the key) does not cancel a run that goes on.
    LaunchedEffect(starts) {
        if (starts == 0 || !app.catchUp.tryStart()) return@LaunchedEffect
        catchUp = app.catchUp.state
        scope.launch {
            val outcome = try {
                app.catchUp.finish(app.runCatchUp())
            } catch (e: Exception) {
                app.catchUp.failed(e)
            }
            // One block on the main thread: the state, the message and the reload reach the screens in the same frame.
            catchUp = app.catchUp.state
            outcome.message?.let { say(it, outcome.isError) }
            if (outcome.reload) reload++
        }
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

    Scaffold(
        // The record form keeps its button row at the bottom; the frame draws the message above it.
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = if (current is Page.RecordForm) RECORD_FORM_SNACKBAR_OFFSET else 0.dp)) },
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
                    )
                    Tab.Categories -> CategoryScreen(app, ::say, pendingCategoryAdd) { pendingCategoryAdd = null }
                    Tab.Month -> MonthlyScreen(app, reload, ::say) { returnTab = Tab.Month; page = Page.RecordForm(it) }
                    Tab.Budget -> BudgetScreen(app, reload, ::say)
                }
                is Page.AccountForm -> AccountFormScreen(app, current.editId, ::say, ::back)
                is Page.RecordForm -> TransactionFormScreen(app, current.editId, onDone = ::back, onLink = ::openLink)
                is Page.RecurringList -> RecurringListScreen(
                    app, ::say,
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
}
