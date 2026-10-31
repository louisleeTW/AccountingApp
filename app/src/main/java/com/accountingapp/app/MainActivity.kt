package com.accountingapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import com.accountingapp.data.AccountingServices
import com.accountingapp.data.openAccountingDatabase
import com.accountingapp.presentation.AccountsScreenController
import com.accountingapp.presentation.AccountsScreenModel
import kotlinx.coroutines.Dispatchers

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appContext = applicationContext
        // The database opens at the first call, on Dispatchers.IO, not here on the main thread.
        val controller = AccountsScreenController(Dispatchers.IO) {
            AccountsScreenModel(AccountingServices(openAccountingDatabase(appContext)).accounts)
        }
        setContent {
            MaterialTheme {
                AccountsScreen(controller)
            }
        }
    }
}
