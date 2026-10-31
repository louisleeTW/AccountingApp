package com.accountingapp.app

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountListItem
import com.accountingapp.presentation.AccountsScreenController
import com.accountingapp.presentation.AddAccountError
import com.accountingapp.presentation.AddAccountField
import com.accountingapp.presentation.AddAccountForm
import com.accountingapp.presentation.AddAccountResult
import com.accountingapp.presentation.calendarDateFromPickerMillis
import com.accountingapp.presentation.formatDate
import com.accountingapp.presentation.toPickerMillis
import com.accountingapp.presentation.validate
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen(controller: AccountsScreenController) {
    var accounts by remember { mutableStateOf<List<AccountListItem>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }

    LaunchedEffect(reload) { accounts = controller.accounts() }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        if (adding) {
            AddAccountForm(
                controller = controller,
                onSaved = {
                    reload++
                    adding = false
                },
                onCancel = { adding = false },
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("帳戶", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                Button(onClick = { adding = true }) { Text("新增帳戶") }
            }
            val list = accounts
            if (list == null) {
                Text("載入中", modifier = Modifier.padding(top = 24.dp))
            } else if (list.isEmpty()) {
                Text("尚無帳戶", modifier = Modifier.padding(top = 24.dp))
            } else {
                LazyColumn {
                    items(list, key = { it.id }) { item ->
                        AccountRow(item)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(item: AccountListItem) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(item.name)
            Text(item.typeLabel, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
        }
        Text(item.balanceText)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddAccountForm(controller: AccountsScreenController, onSaved: () -> Unit, onCancel: () -> Unit) {
    var form by remember { mutableStateOf(AddAccountForm()) }
    /** An error that only a save finds, for example a duplicate name. It is cleared when its field changes. */
    var saveError by remember { mutableStateOf<AddAccountError?>(null) }
    var saving by remember { mutableStateOf(false) }
    var pickingDate by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val validation = form.validate()

    fun change(field: AddAccountField, update: (AddAccountForm) -> AddAccountForm) {
        form = update(form)
        if (saveError?.field == field) saveError = null
    }

    fun errorOf(field: AddAccountField, realTime: AddAccountError?): String? =
        (realTime ?: saveError?.takeIf { it.field == field })?.message

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("新增帳戶", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        FormTextField(
            value = form.name,
            onValueChange = { text -> change(AddAccountField.Name) { it.copy(name = text) } },
            label = "名稱",
            placeholder = "請輸入帳戶名稱",
            error = errorOf(AddAccountField.Name, validation.nameError),
        )
        typeOptions.forEach { (option, label) ->
            Row(
                modifier = Modifier.fillMaxWidth().selectable(
                    selected = form.type == option,
                    onClick = { form = form.copy(type = option) },
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = form.type == option, onClick = { form = form.copy(type = option) })
                Text(label)
            }
        }
        FormTextField(
            value = form.balanceText,
            onValueChange = { text -> change(AddAccountField.Balance) { it.copy(balanceText = text) } },
            label = "初始餘額",
            placeholder = "請輸入初始餘額",
            error = errorOf(AddAccountField.Balance, validation.balanceError),
        )
        if (form.type == AccountType.FIXED_DEPOSIT) {
            MaturityDateField(
                date = form.maturityDate,
                onClick = { pickingDate = true },
                onClear = { form = form.copy(maturityDate = null) },
            )
            FormTextField(
                value = form.interestRateText,
                onValueChange = { text -> change(AddAccountField.InterestRate) { it.copy(interestRateText = text) } },
                label = "利率（%）",
                placeholder = "請輸入年利率",
                error = errorOf(AddAccountField.InterestRate, validation.interestRateError),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel) { Text("取消") }
            Button(
                enabled = validation.canSave && saveError == null && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val result = controller.add(
                            form.name,
                            form.type,
                            form.balanceText,
                            form.maturityDate,
                            form.interestRateText,
                        )
                        when (result) {
                            is AddAccountResult.Saved -> onSaved()
                            is AddAccountResult.Invalid -> saveError = result.error
                        }
                        saving = false
                    }
                },
            ) { Text("儲存") }
        }
    }

    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = form.maturityDate?.toPickerMillis())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { form = form.copy(maturityDate = calendarDateFromPickerMillis(it)) }
                    pickingDate = false
                }) { Text("確認") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("取消") } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    error: String?,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Read-only field that opens the date picker. The date can only be picked, so it has no format message. */
@Composable
private fun MaturityDateField(date: CalendarDate?, onClick: () -> Unit, onClear: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { if (it is PressInteraction.Release) onClick() }
    }
    OutlinedTextField(
        value = date?.let(::formatDate) ?: "",
        onValueChange = {},
        readOnly = true,
        label = { Text("到期日") },
        placeholder = { Text("yyyy/MM/dd") },
        trailingIcon = if (date != null) {
            { TextButton(onClick = onClear) { Text("清除") } }
        } else {
            null
        },
        singleLine = true,
        interactionSource = interactions,
        modifier = Modifier.fillMaxWidth(),
    )
}

private val typeOptions = listOf(
    AccountType.CURRENT to "活存",
    AccountType.FIXED_DEPOSIT to "定存",
    AccountType.CASH to "隨身現金",
)
