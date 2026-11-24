package com.accountingapp.domain

import java.time.LocalDate

actual fun systemToday(): CalendarDate = LocalDate.now().let { CalendarDate(it.year, it.monthValue, it.dayOfMonth) }
