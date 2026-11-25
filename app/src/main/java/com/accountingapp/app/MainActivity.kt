package com.accountingapp.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.accountingapp.app.theme.AccountingAppTheme

class MainActivity : ComponentActivity() {
    /**
     * Counts the starts of the activity. `onStart` runs when the app opens and each time it returns from the background
     * to the foreground; [AppRoot] starts the catch-up of recurring records at each new value.
     */
    private var starts by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system bars are transparent, and their icons are dark or light by the system theme, as the Compose theme is.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The database opens at the first call, on Dispatchers.IO, not here on the main thread.
        val app = (application as AccountingApplication).container
        setContent {
            AccountingAppTheme {
                AppRoot(app, starts)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        starts++
    }
}
