package com.accountingapp.presentation

/**
 * Whether the page moves above the on-screen keyboard: the form pages (account, record, recurring rule, credit card, payment, add and edit). Their content
 * scrolls and their button row (取消, 儲存, and 刪除 on an edit form) stays above the keyboard, so every field, the helper
 * and error line of a field, and each button stay reachable while the keyboard is open. Every other page has no text field
 * of its own (a dialog handles the keyboard for itself) and keeps its layout.
 */
fun PageKind.takesKeyboardInset(): Boolean = when (this) {
    PageKind.AccountForm, PageKind.RecordForm, PageKind.RecurringForm, PageKind.CardForm, PageKind.PaymentForm, PageKind.PaymentEditForm -> true
    PageKind.Home, PageKind.AccountList, PageKind.CategoryList, PageKind.MonthList, PageKind.Budget, PageKind.RecurringList, PageKind.PointsAccount, PageKind.CardPage -> false
}
