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

## stage-3 2026-11-21

## Clarification: accounting app, stage-3

### Request
/Volumes/SSD/ai-agent-tasks/20261121/114301-記帳App階段三規格設計/details/pm/request.md

### Baseline
/Volumes/SSD/ai-agent-tasks/20261121/114301-記帳App階段三規格設計/details/pm/baseline-summary.md

Earlier decisions D-1 to D-33 (stage-2) are in `docs/規劃/clarification.md`. They stay settled. Facts about exchange-rate sources: /Volumes/SSD/ai-agent-tasks/20261121/114301-記帳App階段三規格設計/details/grilling/fact-1.md

### Questions and answers

1. Question: 外幣帳戶可以選哪些幣別？（建立帳戶時選定，之後不可改）
   - Recommended: 固定常用幣別（約 10 種）。
   - Answer of the user: 固定常用幣別 (Recommended)
2. Question: 「自動取得匯率」要取哪一天的匯率？（臺灣銀行牌告匯率網站會擋程式存取，無法使用；可用的是免金鑰的公開市場參考匯率，屬中價，不是銀行買賣牌價）
   - Recommended: 紀錄日期當天。
   - Answer of the user: 紀錄日期當天 (Recommended)
3. Question: 外幣帳戶的餘額要怎麼換算成新台幣（用於帳戶的新台幣約值與總資產）？收支報表與預算不受影響，一律用每筆紀錄自己的匯率。
   - Recommended: 外幣餘額 × 最近一筆匯率。
   - Answer of the user: 外幣餘額 × 最近一筆匯率 (Recommended)（與 roadmap 文字略有不同；餘額 0 就是 0 元，每記一筆新匯率，該帳戶的新台幣約值整體跟著變。）
4. Question: 不同幣別的帳戶之間可以轉帳嗎？
   - Recommended: 新台幣↔外幣可轉；兩種不同外幣之間不支援。
   - Answer of the user: 新台幣↔外幣可轉 (Recommended)（同幣別、或其中一方是新台幣時可轉帳：輸入轉出金額與匯率，自動算出轉入金額，兩邊金額都保存。）
5. Question: 週期紀錄規則用在外幣帳戶時，自動產生的紀錄要用什麼匯率？
   - Recommended: 規則內存固定匯率。
   - Answer of the user: 規則內存固定匯率 (Recommended)
6. Question: 一筆紀錄拆成多個明細後，分類要設在哪一層？
   - Recommended: 整筆紀錄一個分類。
   - Answer of the user: 整筆紀錄一個分類 (Recommended)
7. Question: 「商店清單」管理頁要從哪裡進入？
   - Recommended: 首頁頂端按鈕（「週期紀錄」按鈕旁）。
   - Answer of the user: 首頁頂端按鈕 (Recommended)
8. Question: 商店的位置要怎麼設定？（不做地圖）
   - Recommended: 商店表單按「使用目前位置」。
   - Answer of the user: 商店表單按「使用目前位置」 (Recommended)
9. Question: 明細項目要不要有「數量」欄位？
   - Recommended: 要，數量預設 1。
   - Answer of the user: 要，數量預設 1 (Recommended)
10. Question: 「商店」與「明細項目」要用在哪些類型的紀錄？
    - Recommended: 只有支出。
    - Answer of the user: 支出與收入

### Decisions

#### Foreign-currency accounts
- D-34 (validated): An account has a currency: New Taiwan dollar (TWD) or one of ten foreign currencies: USD, JPY, EUR, CNY, HKD, KRW, GBP, AUD, SGD, THB. The user selects the currency when the account is created. The currency cannot be changed after the account is saved. The default is TWD.
- D-35 (assumed): Each account type (活存、定存、隨身現金) can have a foreign currency. All amounts of an account are in the currency of the account: initial balance, balance, minimum balance, and the amounts of its records.
- D-36 (assumed): Decimals: TWD, JPY, and KRW amounts are integers. The other currencies have at most 2 decimal places. An amount of a record is from the smallest unit of the currency (1, or 0.01) to 999,999,999 (with decimals: 999,999,999.99).
- D-37 (assumed): Format: a TWD amount stays `NT$ #,##0`. A foreign amount shows the currency code and the amount, for example `USD 1,234.56` and `JPY 12,000`.
- D-38 (assumed): The minimum balance of a foreign account is in the currency of the account and is compared with the foreign balance. The warning rules of stage-2 (D-14 to D-17) do not change.
- D-39 (assumed): The form of a foreign account has the required field 「初始匯率」 (the rate of the initial balance). D-47 uses it while no record of the account has a rate.

#### Exchange rate of a record
- D-40 (validated, from the roadmap): Each record on a foreign account stores its rate, in the form "1 unit of the foreign currency = X TWD". The TWD value of the record = amount × rate, rounded to the nearest integer (half up). A record on a TWD account has no rate.
- D-41 (assumed): The rate is required for a record on a foreign account. It is larger than 0 and has at most 6 decimal places. The form shows the TWD value below the amount while the user types.
- D-42 (validated): The user can type the rate, or select 「取得匯率」. 「取得匯率」 gets the market reference rate (a mid rate, not a bank buying or selling rate) of the date of the record from a public rate service and puts it in the rate field. The user can change the value. The save of the record is the confirmation. The Bank of Taiwan posted rate is not used, because its site refuses access by programs.
- D-43 (assumed): 「取得匯率」 needs a network connection. When the service gives no rate (no network, a failure, or no rate for the date), a message shows and the user types the rate. For a future date, the newest rate is used. The app sends only the currency code and the date. Development selects the service from the verified sources in `fact-1.md` (Frankfurter v2 with the fawazahmed0 mirror as fallback); the specification names only the behavior.
- D-44 (assumed): The rate field is empty for a new record. When the user changes the account to an account of another foreign currency, the rate field is cleared. When the user changes the account to a TWD account, the rate field is not shown. A change of the date keeps the typed rate; the user selects 「取得匯率」 again when needed. The rate of a saved record can be edited.

#### New Taiwan dollar figures
- D-45 (validated, from the roadmap): Reports and budgets are in TWD and use the TWD value of each record (its own stored rate): the monthly income and expense totals, the monthly category totals, the used amount of an account budget, and the used amount of a category budget.
- D-46 (assumed): A budget is always a TWD amount, also the budget of a foreign account. The budget rules of stage-2 (D-5 to D-13) do not change, with "amount of the record" read as "TWD value of the record".
- D-47 (validated; differs from the roadmap text, approved by the user in answer 3): The TWD value of a foreign account = the foreign balance × the latest rate of the account. The latest rate is the rate of the record of the account with the latest date among the records that have a rate (for the same date, the record saved last). While no record of the account has a rate, the latest rate is the 「初始匯率」 of the account (D-39). Total assets = the sum of the balances of the TWD accounts and the TWD values of the foreign accounts, for the accounts that stage-1 counts.
- D-48 (assumed): A foreign account shows its foreign balance as the main amount and its TWD value as a second line (「約 NT$ …」) on the home page and the account list. A record of a foreign account shows its foreign amount and its TWD value in the lists (month view). Future-dated records count as in stage-1, also for the latest rate.

#### Transfers
- D-49 (validated): A transfer is allowed between two accounts of the same currency, and between a TWD account and a foreign account. A transfer between two accounts of two different foreign currencies is not provided (a deferred need). The form says so when the user selects such a pair.
- D-50 (validated; the part about a changed 轉入金額 is assumed): A transfer between a TWD account and a foreign account has 轉出金額 (in the currency of the source account), the rate (typed, or from 「取得匯率」), and 轉入金額 (in the currency of the target account). The app calculates 轉入金額 from 轉出金額 and the rate, rounded to the decimals of the target currency. The user can change 轉入金額; the app then calculates the rate again from the two amounts (TWD amount ÷ foreign amount, 6 decimal places). The record stores both amounts and the rate. Each account changes by its own amount.
- D-51 (assumed): A transfer between two accounts of the same foreign currency has one amount and no rate. A transfer never counts in the reports and budgets, as in stage-1.

#### Recurring records
- D-52 (validated): A recurring record rule on a foreign account stores a fixed rate. The user types it, or gets it with 「取得匯率」 (the rate of today) and confirms it, when the rule is created or edited. Each generated record copies the rate of the rule. The user can edit each generated record. The amount of the rule is in the currency of the account. A transfer rule between a TWD account and a foreign account stores 轉出金額, the rate, and 轉入金額 (D-50).
- D-53 (assumed): A recurring record rule has no store and no line items.

#### Line items and receipt discount
- D-54 (validated): An expense record and an income record can have line items and a store. A transfer has neither.
- D-55 (validated): A line item has 品項名稱 (required, at most 50 characters), 單價 (the original price of one unit, required, larger than 0), 數量 (an integer from 1 to 999, default 1), and 折扣 (a discount amount for the line, optional, default 0, not a percentage). 小計 = 單價 × 數量 − 折扣. 小計 cannot be less than 0.
- D-56 (validated, from the roadmap; the limits are assumed): A record with line items has one 整單折扣 (the discount amount of the whole receipt, optional, default 0). The amount of the record = the sum of the 小計 − 整單折扣. The app calculates it, and the amount field cannot be typed while the record has line items. The amount must be at least the smallest unit of the currency. 整單折扣 shows only when the record has line items.
- D-57 (assumed): Line items are optional. A record without line items works as in stage-1 (the user types the amount). A record has at most 100 line items. 單價, 折扣, and 整單折扣 are in the currency of the account, with its decimals. When the user removes all line items, the amount field can be typed again and keeps the last calculated value.
- D-58 (validated): The whole record has one category. A line item has no category. The monthly totals and the category budgets use the amount of the record as before.
- D-59 (assumed): When a change of the account would give amounts with more decimal places than the new currency allows (for example to a JPY account), the save is blocked with a message at the amount fields.
- D-60 (assumed): In the lists, a record with a store shows the store name, and a record with line items shows the number of line items.

#### Stores
- D-61 (validated): The page 「商店」 (the store list of the user) opens from a button at the top of the home page, next to the button 「週期紀錄」. The bottom navigation does not change. The store selection of the record form has 「新增商店」.
- D-62 (assumed): A store has a name (required, at most 30 characters, no two stores with the same name), a location (optional), and a note (optional, at most 100 characters). The user can add, edit, disable, and enable a store, by the same pattern as categories (no delete). A disabled store is not offered for a new record; records that use it keep it.
- D-63 (assumed): The store of a record is optional. Only the stores of the user's own list can be selected. There is no online map and no store search service.
- D-64 (validated): The location of a store is set only when the user selects 「使用目前位置」 on the store form: the app stores the current coordinates of the phone as the location of the store. The user can clear it or set it again. No map is shown.
- D-65 (assumed): The app asks for the location permission the first time the user selects 「使用目前位置」 or turns on the sort by distance. When the permission is refused or the location is not available, a message shows, and the list keeps the default order. The location stays on the device.
- D-66 (validated, from the roadmap; the details are assumed): The store list page and the store selection of the record form have a sort choice: the default order (the store used most recently first, then by name) or 「依距離」 (the nearest store first, by straight-line distance from the current location, with the distance shown). Stores without a location come last, in the default order.
- D-67 (validated, from the roadmap; the details are assumed): After the user selects a store on the record form, 「從過去品項帶入」 lists the distinct item names of the past records of that store whose account has the same currency as the record, the newest first, each with its latest 單價. The user selects one or more items. Each selected item becomes a line item with the name, the latest 單價, 數量 1, and 折扣 0.

#### Documents, design, and process
- D-68 (assumed): The stage-1 and stage-2 documents are updated where stage-3 changes them: the deferral rows for foreign currency, exchange rate, line items, and stores (baseline S-1 to S-5), and the rules that fix the currency to TWD or sum amounts with no conversion (baseline S-9 to S-28). The wording 「第一階段」 in `預算管理.md` that means stage-1 (baseline C-1) is corrected in the same edit.
- D-69 (validated, from the request): The design uses the shared theme of stage-2 (Figma variable collection `AccountingApp/TealFinance`, style file `style-teal-finance.md`). No new style. No stage-1 or stage-2 frame in Figma is changed or deleted. New frames go below the frames that exist in the section of the same name, or in a new section, on the Figma page `Android`.
- D-70 (validated, from the request): Only stage-3. Stage-4 to stage-6 are not written. No development and no change under `app/` or `shared/`. When an approved specification and the roadmap do not agree, the approved specification applies (this holds for D-47).
- D-71 (validated, from the roadmap): Out of scope for stage-3: a coupon or promotion rule engine, an online map or store search, credit card rewards and points accounts, e-invoice scan, tablet layout, iOS and web.
- D-72 (assumed): Deferred needs to record in the documents: a transfer between two different foreign currencies; a category for each line item; a currency outside the fixed list; a store or line items on a recurring record rule; a bank posted rate.

### Scope of the change
Stage: stage-3 (第二階段). Confirmed by the user at Gate A (「確認範圍」) at 2026-11-21T12:17:40+0800. The scope is the seven scope items of stage-3 in `規劃/roadmap.md`, with the decisions of this file:
- 使用者可建立外幣帳戶（例如美元帳戶）
- 外幣紀錄可手動輸入匯率，也可選擇自動取得匯率後再確認
- 每筆紀錄保存當時使用的匯率；報表、預算與總資產一律以新台幣顯示，用各紀錄保存的匯率換算
- 一筆紀錄可拆成多個明細項目（品項、原價、折扣），並支援整張單據的折扣金額
- 使用者可維護自己的商店清單，記帳時選擇商店
- 選擇商店後，可從該商店過去的明細品項快速帶入
- 使用者可依目前位置排序自己的商店清單來挑選商店，不做線上地圖搜尋

The scope also holds the update of the stage-1 and stage-2 documents that stage-3 changes (D-68).

### Confirmed
2026-11-21T12:17:12+0800 — the user confirmed this file as the shared understanding (「確認，繼續」).
