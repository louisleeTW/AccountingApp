package com.accountingapp.app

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.accountingapp.domain.account.AccountType
import com.accountingapp.presentation.AccountListItem
import com.accountingapp.presentation.AccountsScreenController
import com.accountingapp.presentation.AddAccountResult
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

@Composable
private fun AddAccountForm(controller: AccountsScreenController, onSaved: () -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(AccountType.CURRENT) }
    var balance by remember { mutableStateOf("0") }
    var maturityDate by remember { mutableStateOf("") }
    var interestRate by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("新增帳戶", style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("名稱") },
            placeholder = { Text("請輸入帳戶名稱") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        typeOptions.forEach { (option, label) ->
            Row(
                modifier = Modifier.fillMaxWidth().selectable(selected = type == option, onClick = { type = option }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = type == option, onClick = { type = option })
                Text(label)
            }
        }
        OutlinedTextField(
            value = balance,
            onValueChange = { balance = it },
            label = { Text("初始餘額") },
            placeholder = { Text("請輸入初始餘額") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (type == AccountType.FIXED_DEPOSIT) {
            OutlinedTextField(
                value = maturityDate,
                onValueChange = { maturityDate = it },
                label = { Text("到期日") },
                placeholder = { Text("yyyy/MM/dd") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = interestRate,
                onValueChange = { interestRate = it },
                label = { Text("利率（%）") },
                placeholder = { Text("請輸入年利率") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onCancel) { Text("取消") }
            Button(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        when (val result = controller.add(name, type, balance, maturityDate, interestRate)) {
                            is AddAccountResult.Saved -> onSaved()
                            is AddAccountResult.Invalid -> error = result.error.message
                        }
                        saving = false
                    }
                },
            ) { Text("儲存") }
        }
    }
}

private val typeOptions = listOf(
    AccountType.CURRENT to "活存",
    AccountType.FIXED_DEPOSIT to "定存",
    AccountType.CASH to "隨身現金",
)
