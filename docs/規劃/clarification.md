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

## stage-4 2026-11-25

## Clarification: accounting app, stage-4

### Request
/Volumes/SSD/ai-agent-tasks/20261125/232238-記帳App階段四規格設計/details/pm/request.md

The request has two sources and two later additions of the user: the stage-4 row of `docs/規劃/roadmap.md`; items 1 to 6 of `/Volumes/SSD/ai-agent-tasks/20261120/192626-記帳App階段二至六開發/details/stage-4-additions.en.md`; and the note in the list of recurring rules (the words of the user in this Session).

### Baseline
/Volumes/SSD/ai-agent-tasks/20261125/232238-記帳App階段四規格設計/details/pm/baseline-summary.md

Earlier decisions D-1 to D-73 (stage-2 and stage-3) are in `docs/規劃/clarification.md` and in the stage-3 task folder. They stay settled, except where a decision below changes them.

### Questions and answers

1. Question: 信用卡在 App 裡要用哪一種形式？（刷卡先累計未繳金額、繳款時才從帳戶扣款，兩種形式都做得到）
   - Recommended: 帳戶類型「信用卡」。
   - Answer of the user: 應該會屬於帳戶的付款方式，而不是新增帳戶，這樣會不好管理，因為信用卡還是會綁定某個帳戶
2. Question: 信用卡要不要記錄「結帳日」與「繳款截止日」？
   - Recommended: 選填。
   - Answer of the user: 選填 (Recommended)
3. Question: 刷卡消費要在哪一天計入月度報表與預算？
   - Recommended: 消費日。
   - Answer of the user: 消費日 (Recommended)
4. Question: 每張信用卡的回饋規則要多細？
   - Recommended: 每張卡一個回饋率。
   - Answer of the user: 每張卡一個回饋率 (Recommended)
5. Question: 信用卡要在哪裡管理（新增、編輯、看未繳明細、繳款）？
   - Recommended: 帳戶分頁內：每個帳戶列的下方列出綁定它的信用卡與未繳金額；點卡片進入信用卡頁。
   - Answer of the user: 帳戶分頁內 (Recommended)
6. Question: 繳款紀錄要怎麼產生？（繳款會減少綁定帳戶的餘額與該卡的未繳金額，不計入報表與預算）
   - Recommended: 手動繳款，可部分繳：金額預設帶入本期應繳（沒填結帳日就帶未繳總額），可改金額與日期。
   - Answer of the user: 手動繳款，可部分繳 (Recommended)
7. Question: 信用卡未繳金額要怎麼反映在首頁的總資產？
   - Recommended: 另列未繳與淨資產：總資產算法不變；下方多顯示「信用卡未繳」合計與「淨資產」（總資產 − 未繳）。
   - Answer of the user: 另列未繳與淨資產 (Recommended)
8. Question: 要不要記錄信用卡的「信用額度」？
   - Recommended: 不做。
   - Answer of the user: 不做 (Recommended)
9. Question: 信用卡回饋可以存入哪裡？（每筆刷卡支出儲存時，依回饋率自動算出回饋並入帳；現金回饋是一筆固定分類「信用卡回饋」的收入，計入當月收入）
   - Recommended: 現金帳戶或點數帳戶。
   - Answer of the user: 現金帳戶或點數帳戶 (Recommended)
10. Question: 用信用卡刷外幣消費時要怎麼記？
    - Recommended: 一律記新台幣。
    - Answer of the user: 可輸入外幣金額與匯率（刷卡時可選消費幣別，輸入外幣金額與匯率（可按「取得匯率」），App 換算成新台幣計入未繳金額，並保存外幣金額。）
11. Question: 轉帳的手續費（選填）要怎麼計算？
    - Recommended: 轉出帳戶付，計為支出：轉出帳戶多扣手續費（轉入帳戶收到的金額不變）；手續費計為轉出帳戶的支出，固定分類「手續費」，計入月度報表與預算；轉帳本金仍不計入。
    - Answer of the user: 轉出帳戶付，計為支出 (Recommended)
12. Question: 週期紀錄新增「每 N 天」週期（從起始日起每 N 天到期一次）。沿用現有規則：產生第一筆紀錄後起始日不可改；改 N 之後，下一次到期日 = 最後一次到期日 + 新的 N 天，已產生的紀錄不變。N 的範圍要多大？
    - Recommended: 2 到 365 天。
    - Answer of the user: 2 到 365 天 (Recommended)
13. Question: 週期紀錄的「轉帳」規則也要有手續費欄位嗎？
    - Recommended: 要。
    - Answer of the user: 要 (Recommended)
14. Question: 週期紀錄規則（支出）可以選信用卡付款嗎？（例如每 30 天刷卡扣款的訂閱）
    - Recommended: 可以。
    - Answer of the user: 可以 (Recommended)
15. Question: 點數帳戶（自訂單位，例如「點」「哩」；餘額為整數；不計入總資產、報表與預算）除了自動入帳的信用卡回饋之外，可以手動記哪些紀錄？
    - Recommended: 手動增加與減少（只有點數、日期、備註，沒有分類）。
    - Answer of the user: 手動增加與減少 (Recommended)
16. Question: 刷卡紀錄自動算出的回饋（紀錄金額 × 回饋率，四捨五入到整數）可以手動修改嗎？
    - Recommended: 可以。
    - Answer of the user: 可以 (Recommended)
17. Message of the user during the clarification: stage-4 另外增加三項：圖表、週期紀錄的月與年收支統計、每月對帳。請重新讀取 stage-4-additions.en.md 的第 4 到第 6 項。
18. Message of the user during the clarification: stage-4也在週期紀錄的清單顯示備注，不然我現在其實看不出來是什麼
19. Question: 圖表要呈現哪些資料？（可複選）
    - Recommended: 當月分類支出佔比、近 12 個月收支、週期紀錄收支。
    - Answer of the user: 當月分類支出佔比 (Recommended), 近 12 個月收支 (Recommended), 週期紀錄收支 (Recommended), 淨資產走勢
20. Question: 月度收支的圖表要放在哪裡？（週期紀錄的圖會放在週期紀錄頁）
    - Recommended: 「月份」分頁內，加上「清單／圖表」切換。
    - Answer of the user: 「月份」分頁內 (Recommended)
21. Question: 週期紀錄的「一個月、一年收支」要怎麼算？
    - Recommended: 換算成平均：每日×365、每週×52、每月×12、每年×1、每 N 天×(365÷N)；月金額 = 年金額 ÷ 12。
    - Answer of the user: 換算成平均 (Recommended)
22. Question: 週期紀錄的收支統計要計入哪些規則？（外幣規則用規則內的固定匯率換算成新台幣）
    - Recommended: 只計啟用中的收入規則與支出規則；暫停的規則不計。轉帳規則的本金不計，只有它的手續費計入支出。
    - Answer of the user: 啟用中的收入與支出 (Recommended)
23. Question: 每月對帳時，要拿 App 的什麼跟銀行的資料比對？
    - Recommended: 比對月底餘額。
    - Answer of the user: 比對月底餘額 (Recommended)
24. Question: 對帳發現差額時，要怎麼修正？
    - Recommended: 可建立調整紀錄（固定分類「對帳調整」，日期為該月最後一天，計入報表）。
    - Answer of the user: 可建立調整紀錄 (Recommended)
25. Question: 一個月對帳完成後，該月的紀錄要鎖定嗎？
    - Recommended: 不鎖，但會提醒；儲存後該帳戶該月的狀態變回「未對帳」。
    - Answer of the user: 不鎖，但會提醒 (Recommended)
26. Question: 信用卡要不要也納入每月對帳？
    - Recommended: 要，比對帳單金額（有填結帳日的卡比對帳單金額；沒填的卡比對月底未繳總額）。
    - Answer of the user: 要，比對帳單金額 (Recommended)
27. Message of the user during the clarification: 有問題都先以建議進行沒關係
    - Effect: every point that was still open after this message uses the recommended answer and is recorded below as `assumed`.

### Decisions

#### Credit cards
- D-74 (validated; changes the roadmap text): A credit card is a payment method that is bound to one account (綁定帳戶). It is not an account and not an account type. A purchase with a card does not change the balance of an account. It adds to the unpaid amount (未繳金額) of the card. The balance of an account decreases only when the user pays the card.
- D-75 (assumed): The bound account is an active account of the type 活存 in TWD. The user can change the bound account of a card; the change applies to later payments only. An account that is the bound account or the reward account of a card that is not archived cannot be archived; a message tells the user to archive the card or to change its account first.
- D-76 (assumed): Card fields: 名稱 (required, at most 20 characters, no two cards with the same name), 綁定帳戶 (required), 結帳日 (optional, a day from 1 to 31), 繳款截止日 (optional, a day from 1 to 31, only when 結帳日 has a value), 回饋率 (optional), 回饋帳戶 (required when 回饋率 has a value), 初始未繳金額 (optional, an integer from 0 to 999,999,999, default 0: the amount that was unpaid before the user started to record the card). In a month that does not have the day of 結帳日 or 繳款截止日, the date is the last day of the month. A card can be archived and restored, by the same pattern as an account; it cannot be deleted. An archived card is not offered for a new record; its records stay.
- D-77 (validated): Cards are managed on the tab 「帳戶」. Below each account row, the tab lists the cards that are bound to the account, each with its unpaid amount. A tap on a card opens the card page: the unpaid amount, the list of the records of the card (purchases, refunds, payments), 「繳款」, and 「編輯」. The tab 「帳戶」 has an entry 「新增信用卡」 (assumed).
- D-78 (validated; the field details are assumed): The record form for an expense and for an income gets the field 「付款方式」 after the account field. Its options are 「帳戶扣款」 (default: the record changes the account balance, as before) and each active card that is bound to the selected account. The field shows only when the selected account has at least one active card. A transfer has no payment method. An expense with a card adds its TWD amount to the unpaid amount of the card. An income with a card is a refund (刷退): it lowers the unpaid amount of the card and does not change the account balance.
- D-79 (assumed): Unpaid amount of a card = 初始未繳金額 + card expenses − card refunds − payments, in TWD. Future-dated records count, as for an account balance in stage-1. The unpaid amount can be less than 0 (after a refund or a payment that is larger than the unpaid amount); it then shows as 「溢繳」 with the positive amount. A purchase with a card never opens the minimum-balance dialog (D-14), because the account balance does not change.
- D-80 (validated): A card expense counts in the reports and budgets on the date of the purchase: the monthly expense total, the category totals, the category budget, and the account budget of the bound account at the time of the record. A card refund counts as income on its date, as an income record does. A payment never counts in reports and budgets.
- D-81 (validated; the formulas are assumed): 結帳日 and 繳款截止日 are optional. For a card with 結帳日, the card page and the card row show 「本期應繳」 and 「未出帳」 next to the unpaid amount. 本期應繳 = the larger of 0 and (初始未繳金額 + card expenses − card refunds dated on or before the latest statement date that is not after today − all payments). 未出帳 = unpaid amount − 本期應繳. The card page shows the next 繳款截止日 as a date only. There is no push notification. A card without 結帳日 shows only the unpaid amount.
- D-82 (validated; the field details are assumed): A payment (繳款) is a record that the user makes on the card page with 「繳款」. Fields: 金額 (default: 本期應繳 when it is larger than 0, else the unpaid amount; the user can change it, so a partial payment is possible; an integer from 1 to 999,999,999), 日期 (default today), 扣款帳戶 (default the bound account; the user can select another active TWD account), 備註 (optional, at most 100 characters). The payment lowers the balance of 扣款帳戶 and the unpaid amount of the card by the amount. It has no category and no fee field. It shows in the month list and on the card page, and it can be edited and deleted. The minimum-balance dialog (D-14 to D-17) applies to 扣款帳戶.
- D-83 (validated): The home page keeps 總資產 with its stage-3 calculation. Below it, the home page shows 「信用卡未繳」 (the sum of the unpaid amounts of all cards that are not archived) and 「淨資產」 (= 總資產 − 信用卡未繳). Each account row of the home page shows the total unpaid amount of its cards, when it has cards (assumed).
- D-84 (validated): No credit limit. The limit is a deferred need.
- D-85 (validated; the details are assumed): For a record with a card, the form has 「消費幣別」: TWD (default) or one of the ten foreign currencies of D-34. With a foreign currency, the user enters the foreign amount and the rate (typed, or from 「取得匯率」; the rules D-41 to D-44 apply). The app calculates 「入帳金額」 in TWD = foreign amount × rate, rounded half up to an integer. The user can change 入帳金額 (for example to the amount on the bank statement); the app then calculates the rate again from the two amounts (the pattern of D-50). The record stores the foreign amount, the currency, the rate, and 入帳金額. The unpaid amount, the reports, the budgets, and the reward use 入帳金額. Line items of such a record are in the purchase currency. An overseas service fee is not a separate field (deferred need).
- D-86 (validated; the details are assumed): A recurring rule of type 支出 can select a card of its account as 付款方式. Each generated record adds to the unpaid amount of the card and gets its reward (D-89). A card rule with a foreign 消費幣別 stores a fixed rate (the pattern of D-52). When the card of a rule is archived, the rule generates no record and the rule list shows the reason (the pattern of D-28).

#### Rewards
- D-87 (validated): Each card has at most one reward rate (回饋率): a percentage larger than 0 and at most 100, with at most 2 decimal places (assumed limits). A card without a rate gives no reward. A monthly cap and a rate for each category are deferred needs.
- D-88 (validated, from the roadmap): Each card with a rate names one reward account (回饋帳戶): an active TWD account that is not a points account (a cash reward), or an active points account (a points reward). A reward that lowers the unpaid amount of the card (折抵卡費) is a deferred need.
- D-89 (validated; the details are assumed): When a card expense is saved, the app calculates the reward = 入帳金額 in TWD × 回饋率, rounded half up to an integer (New Taiwan dollars, or points). The record form shows the reward and the user can change it (an integer from 0 to 999,999,999). After the user changes it, the app does not calculate it again for that record, until the user selects 「重新計算」. A change of the rate of a card applies only to records that are saved later. A card refund gets no reward and changes no reward.
- D-90 (assumed): The reward is posted on the date of the purchase. A reward of 0 posts nothing. A cash reward is an income record on the reward account in the fixed income category 「信用卡回饋」; it counts in the monthly income. A points reward is a record 「增加」 on the points account. The posted reward is linked to the purchase: a change of the reward on the purchase changes it, and the delete of the purchase deletes it. The user cannot edit or delete the posted reward itself.
- D-91 (assumed): Three fixed categories exist from stage-4 on: 「手續費」 (expense), 「信用卡回饋」 (income), and 「對帳調整」 (one expense category and one income category). The user cannot rename or disable a fixed category. The user can select a fixed category for a manual record, and can set a category budget for a fixed expense category. When the user already has a category of the same name and type, that category becomes the fixed category.

#### Points accounts
- D-92 (validated, from the roadmap; the limits are assumed): A points account is a new account type 「點數」. Fields: 名稱, 點數單位 (required, at most 5 characters, for example 點, 哩), 初始點數 (an integer from 0 to 999,999,999, default 0). It has no currency, no rate, no minimum balance, no budget, and no cards. Its balance is an integer and shows with the unit, for example `1,234 點`. The type cannot change after save. It can be archived and restored as an account.
- D-93 (validated, from the roadmap): A points account never counts in 總資產, 淨資產, the reports, the budgets, the charts, and the reconciliation. A conversion of points to a TWD value is out of scope. A points account is not offered in the account fields of an expense, an income, a transfer, a payment, or a recurring rule.
- D-94 (validated; the details are assumed): The records of a points account are the posted rewards (D-90) and the manual records 「增加」 and 「減少」. A manual record has 點數 (an integer from 1 to 999,999,999), 日期, and 備註 (optional, at most 100 characters), and no category. The user makes, edits, and deletes them on the page of the points account, which lists all its records. A manual 「減少」 that would make the balance less than 0 is blocked. Points records do not show in the month list.
- D-95 (assumed): The tab 「帳戶」 and the home page show the points accounts in a separate group 「點數」, after the other accounts.

#### Fee of a transfer
- D-96 (validated): A record of type 轉帳 has the optional field 「手續費」. The source account pays it: the source account decreases by 轉出金額 + 手續費, and the target account increases by 轉入金額 as before. The fee is an expense of the source account in the fixed category 「手續費」. It counts in the monthly expense total, the category totals, the category budget of 「手續費」, and the account budget of the source account. The amount of the transfer itself still never counts.
- D-97 (assumed): The fee is in the currency of the source account, with its decimals, from 0 to 999,999,999; empty or 0 means no fee. The fee is a part of the transfer record, not a separate record. For a foreign source account, the TWD value of the fee = fee × the rate of the transfer. For a transfer between two accounts of the same foreign currency (no rate, D-51), the form requires a rate when the fee is larger than 0 (the rules D-41 to D-44). The minimum-balance check of the source account uses 轉出金額 + 手續費. The month list shows the fee on the row of the transfer.
- D-98 (validated): A recurring rule of type 轉帳 has the optional field 「手續費」. Each generated transfer copies it.

#### Recurring rules
- D-99 (validated): A new cycle 「每 N 天」: N is an integer from 2 to 365. The due dates are the start date and then each date N days after the one before (for N = 30: 2026-10-24, then 2026-11-23). This changes D-19 (interval always 1) only for this cycle.
- D-100 (validated): The edit rules of D-26 apply. The start date can be changed only before the first record is generated. After a change of N or of the cycle, the next due date is one new cycle after the last due date that the rule handled. Records that exist do not change.
- D-101 (validated; replaces the line of the request that said not to add it): The list of recurring rules shows the note (備註) of each rule on its row, when the rule has a note. A long note shows on one line and is cut with an ellipsis (assumed). The column 說明 does not change.
- D-102 (validated): The page 「週期紀錄」 shows the totals of the rules: 每月收入, 每月支出, 每年收入, 每年支出, as averages. Yearly amount of a rule = its amount × 365 (每日), × 52 (每週), × 12 (每月), × 1 (每年), × (365 ÷ N) (每 N 天). Monthly amount = yearly amount ÷ 12. The totals are in TWD, rounded half up to an integer after the sum (assumed rounding).
- D-103 (validated; the cases in brackets are assumed): Only active rules of type 收入 and 支出 count. A paused rule does not count. (A rule that generates no record because of D-28 or D-86 does not count.) A rule of type 轉帳 does not count with its amount; only its fee counts, as expense. A rule on a foreign account, or with a foreign 消費幣別, counts with amount × the fixed rate of the rule. (An expense rule with a card counts as expense.)

#### Charts
- D-104 (validated): The tab 「月份」 gets a switch 「清單／圖表」. The bottom navigation does not change. The view 「圖表」 has three charts: (1) a ring chart of the share of each category in the expense of the selected month, with amount and percentage, and a switch to the income categories; (2) a bar chart of the income and the expense of each of the last 12 months; (3) a line chart of 淨資產 at the end of each of the last 12 months. The place of chart (3) in this view is assumed.
- D-105 (validated): The page 「週期紀錄」 shows the totals of D-102 as charts: income against expense for one month and for one year, and the share of each rule in the expense and in the income.
- D-106 (assumed): The charts use the same figures as the month totals (TWD value of each record, transfers excluded, fees included, card purchases at the purchase date). The 12 months end with the selected month. The ring chart shows at most the 5 largest categories and 「其他」. 淨資產 at the end of a month = 總資產 − 信用卡未繳, calculated from the records dated on or before the last day of that month (a foreign account with the latest rate among those records, else its 初始匯率). A tap on a part of a chart shows its value. A chart with no data shows an empty state. Chart colors come from the shared theme.

#### Monthly reconciliation
- D-107 (validated): The user reconciles each account for one month: the user enters the real balance at the end of the month, and the app shows the book balance (from the records dated on or before the last day of the month), and the difference. When the difference is 0, the account is 「已對帳」 for that month. A check of each record against a statement line is a deferred need.
- D-108 (validated): With a difference, the user can add or correct records, or select 「建立調整紀錄」: the app makes one record with the amount of the difference, an income when the real balance is larger and an expense when it is smaller, in the fixed category 「對帳調整」, dated the last day of the month. It counts in the reports. The account is then 「已對帳」.
- D-109 (validated): A reconciled month is not locked. When the user saves a new, changed, or deleted record whose date is in a month that is 「已對帳」 for its account (or card), a reminder shows before the save, and after the save that account (or card) is 「未對帳」 for that month. A record that a recurring rule generates in such a month also sets 「未對帳」, with no dialog (assumed).
- D-110 (validated; the formulas are assumed): Cards are reconciled too. For a card with 結帳日, the user enters the statement amount of the statement whose date is in the month, and the app compares it with the unpaid amount of the card at that statement date (records and payments dated on or before it). For a card without 結帳日, the comparison uses the unpaid amount at the end of the month. An adjustment record for a card is a card expense or a card refund in 「對帳調整」, dated the statement date or the last day of the month, with no reward.
- D-111 (assumed): The page 「對帳」 opens from a button at the top of the home page, next to 「週期紀錄」 and 「商店」. It shows one month (default: the month before the current month; the user can go to other months up to the current month) and lists the active accounts that are not points accounts and the active cards, each with its status. A foreign account is reconciled in its own currency; its adjustment record uses the latest rate of the account. The app keeps the entered real balance and the date of the reconciliation, and the user can undo a reconciliation.
- D-112 (assumed): There is no push notification. When the month before the current month has an account or a card that is 「未對帳」, the home page shows a hint 「上個月尚未對帳」 that opens the page 「對帳」.

#### Documents, design, and process
- D-113 (assumed): The stage-1 to stage-3 documents are updated where stage-4 changes them: the deferral rows that name credit cards and points accounts (baseline S-1 to S-3), the account types, the balance formula, the transfer rules, the cycle list, the total assets, and the report and budget rules (baseline C-1 to C-12, C-14).
- D-114 (validated, from the request): The design uses the shared theme TealFinance (Figma variable collection `AccountingApp/TealFinance`, style file `style-teal-finance.md`). No new style. No frame of an earlier stage in Figma is changed or deleted. New frames go below the frames that exist in the section of the same name, or in a new section, on the Figma page `Android`.
- D-115 (validated, from the request): Only stage-4. Stage-5 and stage-6 are not written. No development and no change under `app/` or `shared/`. When an approved specification and the roadmap do not agree, the approved specification applies.
- D-116 (assumed, by answer 27): The roadmap is planned again, because the decisions of the user change the scope of stage-4 (D-74, and the added functions). All functions of this file are in stage-4; stage-4 is not split. The rows of stage-1, stage-2, stage-3, stage-5, and stage-6 keep their ID, label, scope, out-of-scope list, and blockers, word for word. In the stage-4 row, 「信用卡帳單、繳款與額度管理」 leaves the out-of-scope list; the credit limit and the automatic payment stay out of scope.
- D-117 (assumed): Deferred needs to record in the documents: credit limit; automatic payment and push reminders; a monthly reward cap and a reward rate for each category; a reward that lowers the unpaid amount; an overseas service fee field; a fee on a card payment; installments; the TWD value of points; a check of each record against a statement line; a lock of a reconciled month; reconciliation of points accounts.

### Confirmed
2026-11-25T23:45:43+0800 — the user approved the scope of stage-4 and this file at Gate A (「核准，開始寫規格」), after the replan of the roadmap (`roadmap.html`). By answer 27, the open points use the recommended answers and are marked `assumed`.

## stage-5 2026-11-28

## Clarification: accounting app, replan after stage-4 and the new stage-5

### Request
/Volumes/SSD/ai-agent-tasks/20261128/103135-記帳App階段五規格設計/details/pm/request.md

The request has these sources: the old stage-5 row (electronic invoice scan) and the old stage-6 row (platforms) of `docs/規劃/roadmap.md`; the words of the user in sections A to D of `/Volumes/SSD/ai-agent-tasks/20261120/192626-記帳App階段二至六開發/details/next-pm-session-input.md`; and the exchange-rate upper limit (decision of the user on 2026-11-27). The roadmap is planned again in this run: the caller asks for it.

The words of the user (verbatim):

- A (2026-11-27): 「下一個stage有幾個東西要納入規劃：重新設計月份畫面，目前看起來有些陽春，感覺和其他功能的設計不同；增加分期付款，概念類似週期付款，但會佔據信用卡可用額度的一部份，然後每月隨繳卡費付款；增加帳戶明細，我希望能看到各個帳戶自己的交易紀錄」
- B (2026-11-27): 「11/26 的需求也一起納入 stage-5 規劃。還有一個，我希望能夠查看週期紀錄 + 分期付款，每個月及每年各個帳戶要付多少錢，這樣我才能在扣款之前先存好錢」
- C (2026-11-26): 「增加一個系統設定的功能，主要是能夠選擇介面要用Light、Dark、System，預設System，然後可以顯示系統版本以及更新說明，每次App更新後第一次啟動，都要固定顯示更新說明。除此之外是打算增加匯入、匯出功能，能夠將資料輸出成一個壓縮檔備份，並且增加一個Google登入，在對帳完成之後，將該月的資料寫成Google試算表，放到使用者指定的位置，前面的匯出功能也可以指定位置」
- D (2026-11-27): item A2 of the stage-3 open-items review (Android system backup against the text 「位置只保存在手機上」) is decided in this planning, with the export backup and the Google functions. Item A12 (a theme change while a form is open loses the typed content) is advice of the main Session, not an instruction of the user.
- Exchange rate (2026-11-27): 「A1：匯率加上限 9,999.999999。」
- Instruction for this planning: 「規劃時，都依照建議進行就好」

### Baseline
/Volumes/SSD/ai-agent-tasks/20261128/103135-記帳App階段五規格設計/details/pm/baseline-summary.md

Earlier decisions D-1 to D-117 (stage-2 to stage-4) are in `docs/規劃/clarification.md`. They stay settled, except where a decision below changes them. Facts from the web (Google sign-in, Drive and Sheets permissions, Android file picker, Android system backup, the electronic invoice QR Code format) are in `/Volumes/SSD/ai-agent-tasks/20261128/103135-記帳App階段五規格設計/details/grilling/fact-1.md`.

### Questions and answers

The user gave the instruction 「規劃時，都依照建議進行就好」 before this run. So no question was put to the user in the clarification. Each question below has the recommended answer as its answer, and the decision is recorded as `assumed`, unless the words of the user or an earlier decision of the user give it (`validated`). The user sees the key decisions at Gate A and can change them there.

1. Question: 這些需求加上電子發票掃描，要放在同一個階段，還是拆成多個階段？
   - Recommended: 拆成多個階段，由 roadmap 步驟提出切法。建議的順序：先做補完 stage-4 記帳模型的功能（月份畫面、帳戶明細、信用額度與分期付款、各帳戶預計付款），再做系統設定與備份，再做 Google 試算表匯出，再做電子發票掃描，最後是平板、iOS 與網頁版。
   - Answer: recommended (by the instruction of the user).
2. Question: 加入 Google 登入後，「資料只存在本機、不需登入」的原則怎麼改？
   - Recommended: 不登入也能使用全部記帳功能，資料仍只存在裝置上；Google 登入是選用的，只用於把已對帳月份匯出成 Google 試算表。不做雲端同步與跨裝置同步。
   - Answer: recommended.
3. Question: 月份畫面的重新設計要改到什麼程度？
   - Recommended: 只改清單檢視的外觀與版面，使它和首頁、信用卡頁一致：上方是當月收入、支出、結餘的摘要卡片；紀錄依日期分組，每個日期標題顯示星期與當日收支小計；分類合計以列加上佔比長條呈現。顯示哪些紀錄、合計的算法、圖表的資料都不變。搜尋與篩選不做。
   - Answer: recommended.
4. Question: 帳戶明細要從哪裡開啟，顯示什麼？
   - Recommended: 在「帳戶」分頁與首頁點帳戶列開啟帳戶頁。帳戶頁顯示餘額與會改變該帳戶餘額的全部紀錄（收入、支出、轉入、轉出與手續費、信用卡繳款、現金回饋、對帳調整），一次顯示一個月並可切換月份，每一列顯示該筆之後的餘額。刷卡紀錄不改變帳戶餘額，所以不列在帳戶頁，帳戶頁另列出綁定的信用卡並可進入信用卡頁。
   - Answer: recommended.
5. Question: 信用額度要怎麼記？
   - Recommended: 信用卡加上選填欄位「信用額度」。有填額度的卡顯示「可用額度」= 信用額度 − 未繳金額 − 分期未入帳金額。刷卡或新增分期會使可用額度低於 0 時只顯示警示，仍可儲存（和存款下限相同的做法）。
   - Answer: recommended. The words of the user in A (「會佔據信用卡可用額度的一部份」) make the credit limit necessary; this replaces answer 8 of the stage-4 clarification (「不做」).
6. Question: 分期付款要在哪裡建立，怎麼入帳？
   - Recommended: 在信用卡頁的「分期付款」區塊新增。填名稱、總金額、期數、首期日期、分類；每期金額 = 總金額 ÷ 期數（捨去小數），餘數加在第一期。每期到期日自動產生一筆刷卡支出（做法和週期紀錄相同），計入該卡未繳金額，並在那一個月計入報表與預算。尚未產生的期數合計是「分期未入帳金額」，佔用可用額度。
   - Answer: recommended. The words of the user give the concept (「概念類似週期付款」「每月隨繳卡費付款」).
7. Question: 分期付款的手續費或利息要怎麼處理？
   - Recommended: 不另設欄位；總金額由使用者填寫實際要付的總額（含手續費）。利率計算不做。
   - Answer: recommended.
8. Question: 分期建立後可以改什麼？可以提前結束嗎？
   - Recommended: 產生第一期之前全部欄位可改；之後只能改名稱、分類、商店與備註（套用到之後的期數）。可「提前結清」（今天產生一筆剩餘金額的刷卡支出並結束分期）；可刪除分期（已產生的紀錄保留，剩餘金額不再佔用額度）。沒有暫停。
   - Answer: recommended.
9. Question: 「每個月及每年各個帳戶要付多少錢」要怎麼算、放在哪裡？
   - Recommended: 在「週期紀錄」頁新增檢視「預計付款」。依實際到期日（不是平均）計算選定月份或年度內，每個帳戶要付的金額：從帳戶扣款的啟用中支出規則、轉出規則（本金與手續費，另列一行）、以及綁定該帳戶的信用卡的刷卡支出規則與分期付款（列在該卡之下，標示隨卡費繳款，依刷卡日所在月份計算）。可逐月往後看 12 個月，也可看今年與明年的全年合計與各月金額。每個帳戶列出組成項目。stage-4 的每月、每年平均統計與圖表不變。
   - Answer: recommended.
10. Question: 系統設定從哪裡開啟？更新說明的內容從哪裡來、怎麼關閉？
    - Recommended: 首頁右上角的設定按鈕開啟「設定」頁。外觀可選淺色、深色、跟隨系統（預設跟隨系統），立即套用。顯示 App 版本；更新說明的文字隨 App 內建，每個版本一則，可在設定頁查看全部。每次更新後第一次啟動顯示更新說明對話框，按「知道了」關閉；第一次安裝不顯示。切換主題時保留目前頁面與表單已輸入的內容。
    - Answer: recommended. Theme options, default, version, and the release notes at the first start after an update are the words of the user.
11. Question: 備份檔的格式、密碼與匯入方式？
    - Recommended: 匯出把全部資料寫成一個 zip 檔（內含文字格式的資料檔與記載格式版本、App 版本、匯出時間的資訊檔），由 Android 系統的檔案選擇器指定位置（手機儲存空間，或出現在選擇器中的雲端硬碟，例如 Google 雲端硬碟；不需要在 App 內登入 Google）。不加密碼；匯出前提醒檔案未加密。匯入時檢查格式版本與完整性，顯示匯出時間與筆數，使用者確認後以備份內容取代裝置上的全部資料（不合併）；失敗時裝置上的資料不變。定期自動備份不做。
    - Answer: recommended.
12. Question: Android 系統備份（stage-3 待確認事項 A2）要怎麼處理？
    - Recommended: 在提供匯出備份的那個階段關閉 Android 系統備份與換機轉移（stage-3 審查頁的建議）。之後資料只會因為使用者自己的動作（匯出備份、匯出 Google 試算表）離開手機；換手機時用匯出與匯入搬移資料。在那個階段交付之前，系統備份維持開啟。規格中「位置只保存在手機上」的文字在那個階段改寫。
    - Answer: recommended. Cost: after that stage, Google no longer backs up the data automatically; a lost phone with no exported backup loses the data. This is a key decision to show at Gate A.
13. Question: Google 試算表要在什麼時候匯出、寫什麼、放在哪裡？
    - Recommended: 使用者在「設定」登入 Google（選用）。某個月的全部帳戶與信用卡都已對帳時，「對帳」頁顯示「匯出到 Google 試算表」，並在最後一個完成對帳時詢問是否匯出；由使用者確認後才送出，不自動送出。每個月一個試算表檔（例如「記帳本 2026-11」），內容是該月的紀錄、分類合計、各帳戶與信用卡的對帳結果。放在 App 在使用者的 Google 雲端硬碟建立的資料夾，資料夾名稱由使用者在設定指定。單向（App 到 Google）；同一個月再次匯出會取代同一個檔案的內容；已匯出的月份變回未對帳時，標示匯出已過期。沒有網路或失敗時顯示訊息，可重試。
    - Answer: recommended. These points are working values for the roadmap. The PM run of the stage that holds the Google export clarifies them again.
14. Question: 電子發票掃描與平板、iOS、網頁版的範圍要改嗎？
    - Recommended: 電子發票掃描的範圍不變。平板、iOS 與網頁版的範圍不變，但「不包含」中的「帳號登入」移除（Google 登入已是功能）；設定、備份與 Google 匯出在 iOS 與網頁版的做法在那個階段的 PM 流程釐清。
    - Answer: recommended.

### Decisions

#### Roadmap and principles
- D-118 (validated, from the request; the order is assumed): The roadmap is planned again. The rows of stage-1 to stage-4 keep their ID, label, scope, out-of-scope list, blockers, and status `ready`, word for word. Everything after stage-4 is planned again: the functions of A, B, C, and D, the exchange-rate limit, the electronic invoice scan (old stage-5), and the platforms (old stage-6). The work is too large for one stage. `pm-roadmap` proposes the split and the numbers. Preferred order: (1) the functions that complete the stage-4 accounting model and need no new permission and no outside service: month screen, account page, credit limit and installments, planned payments of each account, and the exchange-rate text; (2) settings, and backup export and import, with the decision on the Android system backup; (3) Google sign-in and the Google Sheets export, which needs the settings page and the reconciliation of stage-4; (4) the electronic invoice scan; (5) the platforms, last, because they repeat every function. This run writes the specification documents and the design of the first new stage only (new stage-5).
- D-119 (validated, from request C; the wording is assumed): The principle of stage-1 changes. The user needs no sign-in for any accounting function, and all data stays in the database on the device. Google sign-in is optional and has one use: the export of a reconciled month to Google Sheets. There is no cloud sync and no sync between devices. The texts 「不需登入」 and 「只存在本機」 in the specification documents are corrected in the stage that delivers the backup or the Google export, not before.

#### Month screen
- D-120 (validated, from request A; the details are assumed): The redesign changes the look and the layout of the tab 「月份」, inside the shared theme TealFinance, so that it agrees with the home page and the card page. View 「清單」: (1) at the top, a summary card with the income, the expense, and the balance (收入 − 支出) of the month, in large amounts, with the month switch; (2) the category totals as rows with a bar that shows the share of each category in the total of its type, in place of the two-column tables; (3) the records in groups by date; each date header shows the date, the weekday, and the income and expense subtotals of that day; (4) each record row shows the category, the note or the store, the account or the card, and the amount in the income or expense color.
- D-121 (assumed): The redesign changes no rule: which records show, the sort order, the sums, the fee and card rows, the switch 「清單／圖表」, and the data of the three charts stay as stage-4 wrote them. The view 「圖表」 uses the same card style. The day subtotals use the same counting rules as the month totals (transfers do not count; fees count). Search and filter of records are deferred needs.

#### Account page
- D-122 (validated, from request A; the details are assumed): Each account that is not a points account gets an account page (帳戶頁). A tap on the account row opens it, on the tab 「帳戶」 and on the home page. The page shows the name, the type, the currency, the balance (a foreign account also shows its New Taiwan dollar value), and the action 「編輯」 that opens the account form. The page of a points account does not change.
- D-123 (assumed): The account page lists every record that changes the balance of the account: income, expense paid from the account, transfer out (with its fee) and transfer in, card payment paid from the account, cash reward posted to the account, and reconciliation adjustment. A card purchase or refund does not show, because it does not change the balance; the page lists the cards that are bound to the account, each with its unpaid amount and a link to the card page.
- D-124 (assumed): The list shows one month at a time (default: the current month) with a month switch, the income total and the expense total of the account for that month, and the balance at the start and at the end of the month. The sort is date descending, then entry order descending. Each row shows the balance of the account after that record. A tap on a row opens the record form or the payment form, as in the month list. The page of an archived account shows its records as well.

#### Credit limit
- D-125 (validated, from request A; replaces D-84; the limits are assumed): A card gets the optional field 「信用額度」: a New Taiwan dollar integer from 1 to 999,999,999. A card with a limit shows 「可用額度」 = 信用額度 − 未繳金額 − 分期未入帳金額 (D-129) on the card page and on the card row of the tab 「帳戶」. A card without a limit shows no available amount.
- D-126 (assumed): When the save of a card expense, or of a new installment plan, makes 可用額度 less than 0, a warning dialog shows before the save; the user can save or cancel (the pattern of the minimum-balance dialog, D-14). A record that the app generates (recurring rule, installment period) never opens the dialog. An available amount less than 0 shows in the warning color.

#### Installments
- D-127 (validated, from request A; the fields are assumed): An installment plan (分期付款) belongs to one card. The user makes it on the card page, in a new block 「分期付款」 with the entry 「新增分期」. Fields: 名稱 (required, at most 30 characters), 總金額 (New Taiwan dollar integer from 1 to 999,999,999; it is the full amount that the user pays, fees included), 期數 (integer from 2 to 60), 首期日期 (default today; a past date is allowed), 分類 (an active expense category, required), 商店 (optional), 備註 (optional, at most 100 characters). There is no fee field and no interest calculation. An installment is in New Taiwan dollars only. The record form does not make an installment.
- D-128 (assumed): Amount of each period = 總金額 ÷ 期數, rounded down to an integer; the remainder is added to the first period. Period k is due on the day of 首期日期 in each following month; in a month without that day, it is due on the last day of the month.
- D-129 (validated, from request A; the details are assumed): On each due date the app generates one card expense record for the period, by the same mechanism as a recurring rule (at the start of the app, the periods that were missed are generated, and the message of the recurring records counts them). The record has the amount of the period, the category, the store, and a note that names the plan and the period (for example 「手機 第 3/12 期」). It adds to the unpaid amount of the card, so the user pays it with the card payment. It counts in the reports and the budgets in the month of its date. It gets the reward of the card as every card expense (D-89). 分期未入帳金額 of a plan = 總金額 − the amounts of the periods that are generated. It lowers 可用額度 and counts in nothing else (not in 未繳金額, 信用卡未繳 of the home page, 淨資產, reports, or budgets).
- D-130 (assumed): The block 「分期付款」 lists the active plans with name, amount of a period, progress (k/N), 分期未入帳金額, and the next due date; finished plans show in a separate list 「已結束」. Before the first period is generated, the user can change every field. After that, the user can change only 名稱, 分類, 商店, and 備註; the change applies to later periods. A generated record is a normal card record: the user can edit or delete it, and that does not change the plan. 「提前結清」 generates one card expense today with the remaining amount and ends the plan. 「刪除」 removes the plan after a confirmation: the generated records stay, and the remaining amount no longer lowers 可用額度. There is no pause.
- D-131 (assumed): A card with an active plan cannot be archived; a message tells the user to settle or delete its plans first. A period that is generated in a month that is 「已對帳」 for the card sets it to 「未對帳」 with no dialog (D-109). 本期應繳 and 未出帳 (D-81) count a generated period as a card expense; their formulas do not change.

#### Planned payments of each account
- D-132 (validated, from request B; the details are assumed): The page 「週期紀錄」 gets a second view 「預計付款」. It shows how much each account must pay in a period, from the active recurring rules and the active installment plans, by their real due dates in the period, not by averages. The averages and the charts of stage-4 (D-102, D-105) stay in the first view and do not change.
- D-133 (assumed): What counts for an account in a period: (a) each due date of an active expense rule that the account pays (帳戶扣款); (b) each due date of an active transfer rule out of the account, with its amount and its fee, shown in its own line 「轉出」; (c) for each card that is bound to the account, each due date of an active expense rule with that card and each period of an active installment plan of that card, shown below the card name with the label 「隨卡費繳款」. A card item counts in the month of its purchase date; the page says that the account pays it with the card payment after the statement. Income rules do not count. A paused rule and a rule that generates no record (D-28, D-86) do not count. A rule counts from its start date and has no end; an installment plan counts only its periods that are not generated yet, and the ones generated in the period.
- D-134 (assumed): Period 「每月」: one month, default the current month, and the user can go forward to the 11 months after it. Period 「每年」: a calendar year, the current year or the next year, with the total of the year and the amount of each of its 12 months for each account. Each account shows its total and the list of its items (name or note, due dates, amount). A sum of an account is in the currency of the account; the total of all accounts is in New Taiwan dollars, and a rule on a foreign account counts with its fixed rate (the pattern of D-103). An installment item opens the card page; a rule item opens the rule form.

#### Exchange-rate limit
- D-135 (validated; decision of the user on 2026-11-27, already in the code): An exchange rate is more than 0, has at most 6 decimals, and is at most 9,999.999999. It applies to 初始匯率 of the account form (message 「初始匯率不可大於 9,999.999999。」), to 匯率 of the record form and of the recurring form (message 「匯率不可大於 9,999.999999。」), to a rate from 「取得匯率」 (the rate goes into the field and the field shows the message; no new failure message), and to the rate that the record form calculates from the two amounts of a transfer. The other rate messages do not change. The documents 帳戶管理, 收支紀錄, and 週期紀錄 get this text in the first new stage. The rate of a card purchase in a foreign 消費幣別 (D-85) follows the same limit (assumed).

#### Settings
- D-136 (validated, from request C; the place is assumed): A page 「設定」 opens from a settings button at the top right of the home page. Section 「外觀」: 淺色, 深色, 跟隨系統 (default 跟隨系統). The choice applies at once and is kept on the device. Section 「關於」: the version of the app, and 「更新說明」.
- D-137 (validated, from request C; the details are assumed): The release notes are text in Traditional Chinese inside the app, one entry for each version; each delivery adds its entry. 「更新說明」 on the settings page shows all entries, newest first. At the first start after an update of the app, a dialog shows the notes of every version that is newer than the last version the user saw; 「知道了」 closes it. It does not show at the first start after a new install. It shows before the other start messages (recurring records).
- D-138 (assumed; advice A12 of the main Session): A change of the theme, in the app or in the system, keeps the current page and the content that the user typed in an open form.

#### Backup
- D-139 (validated, from request C; the details are assumed): 「匯出備份」 on the settings page writes all data of the app to one zip file. The user selects the place with the file picker of Android: the phone storage, or a cloud drive that shows in the picker, for example Google Drive, with no Google sign-in in the app (fact file, section 4). The default file name holds the date and the time. The zip holds data files in a text format and an information file with the format version, the app version, and the export time. There is no password; a text before the export says that the file is not encrypted. A password is a deferred need.
- D-140 (assumed): 「匯入備份」 lets the user select a zip file. The app checks the format version and that the file is complete, shows the export time and the number of records, and asks for a confirmation. Then the content of the backup replaces all data on the device. There is no merge. A file of a newer format version, or a damaged file, is refused with a message. When the import fails, the data on the device does not change. The theme choice and the Google sign-in are not part of a backup. A scheduled automatic backup is a deferred need.
- D-141 (assumed; the recommendation of the stage-3 open-items review for item A2): The stage that delivers the export backup also turns off the Android system backup and the transfer to a new device (fact file, section 5). From then on, data leaves the phone only by an action of the user: an export backup or a Google Sheets export. The settings page tells the user to move to a new phone with export and import. Until that stage is delivered, the system backup stays on. That stage rewrites the text 「位置只保存在手機上，不傳送到其他裝置或伺服器」 of the document 商店 to agree with this.

#### Google sign-in and Google Sheets export
- D-142 (validated, from request C; the details are working values): The user can sign in to Google on the settings page, see the account, and sign out. The app asks only for the permission to the files that the app itself makes in Google Drive (fact file, section 1). The export is one-way, from the app to Google.
- D-143 (working values): When every account and card that the page 「對帳」 lists for a month is 「已對帳」, the page shows 「匯出到 Google 試算表」, and the app asks at that moment if the user wants to export. The user confirms each export; the app never sends data without a confirmation. One spreadsheet file for each month, with the records of the month, the category totals, and the reconciliation result of each account and card. The file goes into a folder that the app makes in the Google Drive of the user; the user sets the folder name on the settings page. A second export of the same month replaces the content of the same file. When an exported month goes back to 「未對帳」 (D-109), the page marks the export as out of date. With no network, or after a failure, a message shows and the user can try again.
- D-144 (fact; blocker for that stage): The developer needs a Google Cloud project, a consent screen, and an Android client ID with the package name and the SHA-1 of the signing key. While the consent screen has the status "Testing", the consent of a user ends after 7 days (fact file, sections 1 and 2). The fact file could not confirm from an official source that the app can write into a Drive folder that the user selects and the app did not make.
- D-145 (assumed): D-142 and D-143 are working values for the roadmap. The PM run of the stage that holds the Google export clarifies them with the user again.

#### Electronic invoice scan and platforms
- D-146 (validated, from the roadmap and the request): The scope of the electronic invoice scan does not change (two QR Codes, draft record with line items, no second record for the same invoice number, the user can correct a cut item name). Acceptance: the QR Code content is checked with sample text on the emulator; the user checks the camera on a real phone. The format is the specification 「電子發票證明聯一維及二維條碼規格說明」 (fact file, section 6). Its PM run clarifies the details.
- D-147 (assumed): The scope of the platforms (tablet layout, iOS, web) does not change, and it stays the last stage. Its out-of-scope list no longer has 「帳號登入」; 「雲端同步或跨裝置同步」 stays out of scope. How settings, backup, and the Google export work on iOS and on the web is not clarified; its PM run does that.

#### Documents, design, and process
- D-148 (assumed): The stage-1 to stage-4 documents are updated where the new stage-5 changes them: the lines that say that the credit limit and installments are not provided (baseline C-1, C-2), the account list and the home page (account row opens the account page, C-7), the page 「週期紀錄」 (C-6), the tab 「月份」, and the exchange-rate fields (S-3 to S-6). The texts on sign-in, local data, and the system backup (C-3, C-4) change in their own later stage (D-119, D-141).
- D-149 (validated, from the request): The design uses the shared theme TealFinance (Figma variable collection `AccountingApp/TealFinance`, style file `style-teal-finance.md`). No new style. No frame of an earlier stage in Figma is changed or deleted. New frames go below the frames that exist in the section of the same name, or in a new section, on the Figma page `Android`. The name of the app is 「記帳本」.
- D-150 (validated, from the request): No development and no change under `app/` or `shared/`. Only `docs/` changes. When an approved specification and the roadmap do not agree, the approved specification applies. The stage-4 development works from the stage-4 documents of commit `8fe848f` in its own worktree.
- D-151 (assumed): Deferred needs to record: search and filter of records; a fee field and interest of an installment; an installment in a foreign currency; a pause of an installment; a password for the backup; a merge at import; a scheduled automatic backup; a choice of any Google Drive folder that exists; automatic export without a confirmation; cloud sync.
- D-152 (assumed; process): The confirmation of this file is part of Gate A, as in the stage-4 run: the user approves the roadmap and this file together.

### Confirmed
2026-11-28T10:46:27+0800 — the user approved the replanned roadmap (`roadmap.html`, stage-5 to stage-9) and this file at Gate A (「核准，開始寫 stage-5 規格」). By the instruction 「規劃時，都依照建議進行就好」, the open points use the recommended answers and are marked `assumed`. This run handles stage-5.

### Decisions after Gate A (open items of the writers and the group check)

The writers of the specification documents left open points, and the group check found rules that differed between two features. By the instruction of the user 「規劃時，都依照建議進行就好」, each point uses the recommended value. All are `assumed`.

#### Month screen
- D-153 (assumed): The summary card (month switch, income, expense, balance) is the top of the tab 「月份」 and shows in both views, 清單 and 圖表. The switch 「清單／圖表」 is below it.
- D-154 (assumed): Each category row shows the percentage next to the share bar, in the format of the ring chart (`#0.0%`).
- D-155 (assumed): The amount of a transfer and of a card payment uses the normal text color. A transfer fee uses the expense color.

#### Account page
- D-156 (assumed): The month switch of the account page has no limit: every earlier and later month, also a month with no record.
- D-157 (assumed): A tap on a 「現金回饋」 row opens the form of the card record that gave the reward.
- D-158 (assumed): The type label of a card payment is 「繳款」 in every list (month list, card page, account page).

#### Credit limit and installments
- D-159 (assumed): The buttons of the 可用額度 warning dialog are 「返回修改」 and 「仍要儲存」. The warning shows only when the save lowers 可用額度 and 可用額度 after the save is less than 0, for a card expense (new or edited) and for an installment plan (new or edited). On the record form, the 可用額度 warning shows before the reconciled-month reminder; each dialog shows at most one time for one save.
- D-160 (assumed): 總金額 of a plan must be equal to or larger than 期數 (message 「總金額不可小於期數。」).
- D-161 (assumed): The periods whose due date is today or earlier are generated at once when the plan is saved; the success message tells their number.
- D-162 (assumed): The store of a plan is selected from the store list, with the store dialog of the record form. The 備註 of a plan is not copied to the generated records; the note of a generated record is the plan name and the period (「手機 第 3/12 期」), and the note of a 提前結清 record is the plan name and 「提前結清」.
- D-163 (assumed): A finished plan is read-only and can be deleted after a confirmation; its records stay.
- D-164 (assumed): A period is generated also when the category or the store of the plan was disabled after the plan was made (this differs from a recurring rule).
- D-165 (assumed): 「提前結清」 is an action of the user: when its record is in a month that is 「已對帳」 for the card, the reconciled-month reminder shows before the save.

#### Planned payments
- D-166 (assumed): The two views of the page 「週期紀錄」 have the labels 「規則」 and 「預計付款」. After the rule form that 「預計付款」 opened, the app goes back to 「預計付款」 with the same period.
- D-167 (assumed): A foreign account has no card items, because a card is bound only to a New Taiwan dollar account (D-75). In the New Taiwan dollar total, a rule with no rate counts with the rate that the app uses for the New Taiwan dollar value of the balance of the source account.
- D-168 (assumed): 「預計付款」 counts each period of an installment plan whose due date is in the period, for a plan that is 進行中 and for a plan that is 已結束 because its last period was generated. A plan that the user settled early counts its generated periods and its 提前結清 record; a deleted plan counts nothing. A tap on an item of a plan that was deleted after the view loaded shows a message and the view loads again.

#### Exchange rate
- D-169 (assumed): The checks of a rate field run in this order: empty; not a number, or not more than 0; more than 6 decimals (the decimals message shows, and no limit message); the upper limit 9,999.999999.

#### Documents
- D-170 (assumed): The folders 首頁總覽 and 每月對帳 have no scope item of stage-5. The writer of 帳戶管理 edited 首頁總覽 (an account row opens the account page; the catch-up also generates installment periods), and the writer of 信用卡 edited 每月對帳 (a generated period sets a reconciled month back to 「未對帳」).

### Decisions after the stage review, round 0

The stage review found points that no decision covered. By the instruction of the user 「規劃時，都依照建議進行就好」, each point uses the recommended value. All are `assumed`.

- D-171 (assumed; finding backend-001): A record that an installment plan generates (a period, or 提前結清) is an expense with 付款方式 = the card of the plan, 消費幣別 New Taiwan dollar, 入帳金額 = the amount of the period (or the remaining amount), and the account = the bound account of the card at the time of the generation, as for a recurring card rule.
- D-172 (assumed; backend-002, qa-002): In the plan form, a store of the plan that was disabled later still shows and the user can keep it. A newly selected store that is disabled before the save stops the save: the form stays, the store field is cleared, and the message is 「儲存失敗，商店(*)已停用，請重新選擇。」, as on the record form.
- D-173 (assumed; backend-003): 「預計付款」 lists only accounts that are not archived and cards that are not archived. A finished plan of an archived card, or of a card whose bound account is archived, does not count.
- D-174 (assumed; backend-004): The save of a plan (new or edited) is an action of the user. When the periods that the save generates are in a month that is 「已對帳」 for the card, the reconciled-month reminder shows before the save, after the 可用額度 warning (D-159); after the save the card is 「未對帳」 for each such month. Only the periods that the app generates at its start set 「未對帳」 with no reminder.
- D-175 (assumed; backend-005): Each period is generated at most one time. After the user edits or deletes a generated record, the period is not generated again, and the progress and 分期未入帳金額 of the plan do not change.
- D-176 (assumed; backend-007, frontend-006): The check 「總金額不可小於期數。」 runs again when 總金額 or 期數 changes, only when 期數 is a valid integer from 2 to 60; the message shows or clears under 總金額 at once. After the first period is generated, the fields 總金額, 期數, and 首期日期 are read-only with the Title 「已產生期數，不可更改」.
- D-177 (assumed; frontend-001, frontend-002): A page with a month or period switch (帳戶頁, 預計付款): when a load fails after a switch, the switch goes back to the month or period of the last load that succeeded, the page keeps that content, and the message is 「查詢失敗，請重新操作。」. When the first load fails, the page shows no data and the same message; the user loads again by a switch of the month or period, or by a new entry to the page.
- D-178 (assumed; frontend-003, frontend-004, consistency-002): The button 「新增週期紀錄」 shows in both views of the page 「週期紀錄」. After the rule form (new or edit) or the card page that the view 「預計付款」 opened, the app goes back to 「預計付款」 with the same 期間 and the same month or year, and the view loads again. A switch between 「規則」 and 「預計付款」 keeps the period while the page stays open; a new entry to the page shows 「規則」 and the default period.
- D-179 (assumed; frontend-005, backend-006): After a catch-up that generated 1 or more records, the pages 帳戶頁, 信用卡頁, and 「預計付款」 load their data again, as the list pages do; forms and dialogs keep their input. After an account is renamed, the 帳戶頁 and 「預計付款」 show the new name.
- D-180 (assumed; qa-003): On the account page, a 轉出 row with a fee shows the second line 「手續費 <amount>」 in the currency of the account (for example 「手續費 NT$ 15」), as the month list does; with no fee, the row has no second line.
- D-181 (assumed; qa-004, qa-006): Sort in 「預計付款」 inside one account: the 帳戶扣款 items, then the line 「轉出」 and its items, then the cards by name ascending; items by the first due date in the period ascending, then by name ascending. The lists 「進行中」 and 「已結束」 of the card page sort by 首期日期 descending, then by the time of creation descending.
- D-182 (assumed; requester-001, requester-002): The account page lists only the cards that are not archived (an archived card shows in the account list with 「顯示已封存」). In 「預計付款」, an account or a card with no counted item is not listed. The documents mark both as assumptions with the reason.

### Decisions after the stage review, round 1

All are `assumed` (recommended values, by the instruction of the user).

- D-183 (assumed; finding frontend-007): The period of 「預計付款」 (期間, month, year) stays while the user is in the flow of the page 「週期紀錄」: a switch between the two views, and the rule form or the card page that the view opened and the return from it, keep it. It goes back to the default (每月, the current month) only when the user goes back to the home page and opens 「週期紀錄」 again.
- D-184 (assumed; qa-007): A failed load of 「預計付款」 has two cases. When a load of the view has succeeded since the page 「週期紀錄」 was opened (also before a switch to 「規則」 and back), 期間, month, and year go back to the values of the last load that succeeded, and the content of that load stays. Only when no load has succeeded since the page was opened, the view shows no data, the controls show the default (每月, the current month), and the message shows; this also applies to a switch that fails before any load succeeded.
- D-185 (assumed; frontend-008): After the first load of the account page fails, the button 「編輯」 is hidden until a load succeeds. A month switch that fails before any load succeeded sets the month back to the current month.
- D-186 (assumed; qa-008): In the reconciled-month reminder dialog, each reconciled month of an object is one line 「名稱：yyyy/MM」; the lines sort by name ascending, then by month ascending.
- D-187 (assumed): The rule "a generated period sets a reconciled month back to 未對帳 with no reminder" applies to the periods that the catch-up generates, at the start of the app and when the app comes back to the foreground.
