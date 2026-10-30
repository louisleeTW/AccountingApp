package com.accountingapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.presentation.AccountsScreenModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val services = AccountingServices(openAccountingDatabase(this))
        val model = AccountsScreenModel(services.accounts)
        setContent {
            MaterialTheme {
                AccountsScreen(model)
            }
        }
    }
}
