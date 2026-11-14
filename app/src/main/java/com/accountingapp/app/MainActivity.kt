package com.accountingapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The database opens at the first call, on Dispatchers.IO, not here on the main thread.
        val app = AppContainer(applicationContext)
        setContent {
            MaterialTheme {
                AppRoot(app)
            }
        }
    }
}
