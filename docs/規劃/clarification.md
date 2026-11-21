## stage-2 2026-11-21

## Clarification: accounting app, stage-2

### Request
/Volumes/SSD/ai-agent-tasks/20261120/230540-記帳App階段二規格設計/details/pm/request.md

### Baseline
/Volumes/SSD/ai-agent-tasks/20261120/230540-記帳App階段二規格設計/details/pm/baseline-summary.md

### Questions and answers

1. Question: stage-1 的底部導覽列有 4 項（首頁、帳戶、分類、月份）；stage-2 的「預算」與「週期紀錄」兩個新頁面要從哪裡進入？
   - Recommended: 預算為第 5 個分頁；「週期紀錄」從首頁頂端的按鈕進入。
   - Answer of the user: 預算為第 5 個分頁 (Recommended)
2. Question: 帳戶預算、分類預算、帳戶存款下限這三個金額要在哪裡設定？
   - Recommended: 預算頁設預算，帳戶表單設下限。
   - Answer of the user: 預算頁設預算，帳戶表單設下限 (Recommended)
3. Question: 每月預算的金額是「設一次、每個月沿用」，還是「每個月各自設定」？
   - Recommended: 設一次每月沿用。
   - Answer of the user: 每個月各自設定（每個月份可以有不同的預算金額，新月份預設帶入上個月的金額；可以回頭看過去月份的預算與已用金額。）
4. Question: 週期紀錄可以建立哪些類型的紀錄？
   - Recommended: 支出、收入、轉帳。
   - Answer of the user: 支出、收入、轉帳 (Recommended)
5. Question: 週期紀錄要支援哪些週期？
   - Recommended: 每日、每週、每月、每年，間隔固定為 1。
   - Answer of the user: 每日、每週、每月、每年 (Recommended)
6. Question: 週期紀錄規則暫停後再恢復時，暫停期間內到期的紀錄要不要補建？
   - Recommended: 不補建。
   - Answer of the user: 不補建 (Recommended)
7. Question: 帳戶餘額低於存款下限時，警示要怎麼呈現？
   - Recommended: 儲存時確認＋持續標記。
   - Answer of the user: 儲存時確認＋持續標記 (Recommended)
8. Question: 建立週期紀錄規則時，起始日可以選過去的日期嗎？
   - Recommended: 只能選今天或未來。
   - Answer of the user: 只能選今天或未來 (Recommended)
9. Question: stage-2 要定義整個 App 的共用主題（stage-1 畫面也會套用），你想要哪一種視覺風格？
   - Recommended: 清爽綠色理財風。
   - Answer of the user: 清爽綠色理財風 (Recommended)（Material 3，主色為沉穩的藍綠色，淺色底、大圓角卡片、金額用大字粗體；收入綠、支出紅、警示琥珀色；有淺色與深色兩種主題。）

### Decisions

#### Navigation and stage-1 screens
- D-1 (validated): The bottom navigation gets a fifth item 「預算」 after the four stage-1 items (首頁、帳戶、分類、月份). The order and content of the four stage-1 items do not change.
- D-2 (validated): The page 「週期紀錄」 opens from a button at the top of the home page.
- D-3 (validated, from the request): The functions and layouts of the stage-1 screens do not change, except the additions that this file names: the fifth navigation item (D-1), the button on the home page (D-2), the minimum balance field on the account form (D-5), the warning dialog at record save (D-14), and the warning mark on the home page and the account list (D-15). All screens get the shared theme (D-30).
- D-4 (assumed): The stage-1 documents are updated where stage-2 changes them: the deferral rows that say budget, minimum balance warning, and recurring records are "not provided" (baseline S-1 to S-5), and the text that says a save never checks the balance (baseline C-1).

#### Budgets
- D-5 (validated): Account budgets and category budgets are set on the page 「預算」: the user selects a row and enters the amount. The minimum balance of an account is an optional field on the account add and edit form.
- D-6 (validated): A budget is set for each month. Each month can have a different amount. A new month uses the amount of the month before it. The user can look at the budgets and used amounts of past months.
- D-7 (assumed): A month with no amount of its own uses the amount of the nearest earlier month that has one. A change to the amount of one month therefore also applies to the later months that have no amount of their own. 「不設限」 for a month removes the budget from that month on, until a later month sets an amount.
- D-8 (assumed): The page 「預算」 shows one month. The default is the current month. The user can go to the month before and the month after. The budget of any month can be changed, also a past or a future month.
- D-9 (assumed): A budget amount is an integer from 1 to 999,999,999 (New Taiwan dollars). An account or a category with no budget shows 「不設限」 and its used amount, with no remaining amount.
- D-10 (assumed): Used amount of an account budget = the sum of the expense records of that account whose date is in the month. Income and transfers do not count. Future-dated records in the month count, as in stage-1.
- D-11 (assumed): Only expense categories can have a budget. Used amount of a category budget = the sum of the expense records of that category in the month, across all accounts, also archived accounts.
- D-12 (assumed): Remaining amount = budget − used amount. When the used amount is larger than the budget, the row shows the amount over the budget (超支) in the warning style. A record save shows no budget warning and is never blocked by a budget.
- D-13 (assumed): The page 「預算」 lists the active accounts and the enabled expense categories. An archived account and a disabled category are not listed; their budget settings are kept and show again after restore or enable.

#### Minimum balance
- D-14 (validated): When the save of a record (new or edit) lowers the balance of an account to below its minimum balance, a confirmation dialog shows with the choices 「仍要儲存」 and 「返回修改」. The save is never blocked.
- D-15 (validated): An account whose balance is below its minimum balance shows a warning mark on the home page and on the account list, as long as the balance stays below the minimum.
- D-16 (assumed): The minimum balance is optional, an integer from 0 to 999,999,999. Empty means no minimum. "Below" means balance < minimum. The balance is the stage-1 balance (future-dated records count).
- D-17 (assumed): The dialog shows only when the save lowers the balance of the account and the new balance is below the minimum. It applies to each account that the record lowers (the account of an expense, the source account of a transfer, an edited income with a lower amount). The delete of a record and the automatic generation of a recurring record show no dialog; the warning mark (D-15) shows the state.

#### Recurring records
- D-18 (validated): A recurring record rule has a type: expense, income, or transfer. An expense or income rule has an account and a category. A transfer rule has a source account and a target account and no category.
- D-19 (validated): Cycles: daily, weekly, monthly, yearly. The interval is always 1. A weekly rule follows the weekday of the start date. A monthly rule follows the day of the start date; in a month that does not have this day, the due date is the last day of the month. A yearly rule on 29 February uses 28 February in a year that is not a leap year (assumed for the yearly case).
- D-20 (validated): The start date is today or a future date. With today as the start date, the first record is generated when the rule is saved.
- D-21 (assumed): The rule fields are type, amount (1 to 999,999,999), account or source and target account, category, cycle, start date, and an optional note (at most 100 characters). The account and category options follow the stage-1 rules for new records (active accounts, enabled categories).
- D-22 (assumed): Records are generated when the app starts and when it comes back to the foreground. There is no background job (background push reminders are out of scope). For each active rule, each due date up to today that has no record yet gets one record with the due date as its date.
- D-23 (validated): When the app generates one or more records at a start, it tells the user the number of records.
- D-24 (assumed): A generated record is a normal record. The user can edit and delete it. It copies the note of the rule and shows a mark that it came from a recurring rule. A deleted generated record is not generated again.
- D-25 (validated): The user can pause, edit, and delete a rule. After a pause, resume does not generate the records of the due dates inside the pause; generation continues with the next due date on or after the day of the resume.
- D-26 (assumed): An edit of a rule applies only to records generated after the edit. Records that exist do not change. The type cannot be changed. The start date can be changed only before the first record is generated. After a change of the cycle, the next due date is one new cycle after the last due date that the rule handled.
- D-27 (assumed): The delete of a rule asks for confirmation and keeps the records that the rule generated.
- D-28 (assumed): When the account of a rule (for a transfer, either account) is archived or its category is disabled, the rule generates no record and the rule list shows the reason. Due dates in this period are skipped, as in a pause. Generation continues after the account is restored, the category is enabled, or the rule is edited.
- D-29 (assumed): A rule has no end date and no maximum count. The number of records in one catch-up has no limit. An end date is a deferred need.

#### Visual style
- D-30 (validated): Shared theme for the whole app: Material 3, primary color a calm teal (blue-green), light background, cards with large corner radius, amounts in large bold type, income green, expense red, warning amber, a light and a dark theme. The stage-2 design defines this theme; the stage-1 screens get the theme with no change to their functions or layouts.

#### Scope and process
- D-31 (validated, from the request): Only stage-2. Stage-3 to stage-6 are not written. No development and no change under `app/` or `shared/`.
- D-32 (validated, from the request): When an approved specification and the roadmap do not agree, the approved specification applies.
- D-33 (validated, from the roadmap): Out of scope for stage-2: foreign currency, line items and stores, credit cards and points, e-invoice scan, background push reminders, tablet layout, iOS and web.

### Scope of the change
Stage: stage-2 (第一階段). Confirmed by the user at Gate A ("確認範圍") at 2026-11-21T00:41:41+0800. The scope is the seven scope items of stage-2 in `規劃/roadmap.md`, with the decisions of this file:
- 使用者可為每個帳戶設定每月預算，也可不設限
- 使用者可設定全域分類預算（跨所有帳戶合計），與帳戶預算並存，由使用者選擇是否設定
- 使用者可看到本月各帳戶預算與各分類預算的已用金額與剩餘金額
- 使用者可設定帳戶存款下限；紀錄會使餘額低於下限時只顯示警示，仍可儲存
- 使用者可建立週期紀錄（金額、帳戶、分類、週期、起始日），到期日自動產生紀錄
- 開啟 App 時自動補建錯過期間的週期紀錄，並告知補建的筆數
- 使用者可暫停、編輯、刪除週期紀錄規則

The scope also holds the update of the stage-1 documents that stage-2 changes (D-3, D-4) and the shared theme (D-30).

### Confirmed
2026-11-21T00:39:21+0800 — the user confirmed this file as the shared understanding ("確認，繼續").
