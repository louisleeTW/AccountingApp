package com.accountingapp.app

import android.app.Application

/** Holds the one [AppContainer] of the process, so that an activity recreation keeps what the container holds. */
class AccountingApplication : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
