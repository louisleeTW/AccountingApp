package com.accountingapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.accountingapp.app.theme.AccountingAppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The database opens at the first call, on Dispatchers.IO, not here on the main thread.
        val app = (application as AccountingApplication).container
        setContent {
            AccountingAppTheme {
                AppRoot(app)
            }
        }
    }
}
