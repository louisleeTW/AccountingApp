package com.accountingapp.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Spinners and loading cards of the stage 2 frames (QA round 4, part C).

/**
 * The spinner kinds of the frames. Each frame draws a ring (an `arcData` ellipse) of [ringWidth] = (1 - inner radius) x
 * [box] / 2 inside a [box] x [box] frame; [hasTrack] says whether the frame has a track node (a full ring in `border`
 * under the arc).
 *
 * - [K1]: box 32, ring 3.2, track (frames 24:220, 24:499, 24:823, 24:1053, 62:45, 29:326, 31:578, 31:1505, 32:711, 64:151, 44:93).
 * - [K2]: box 32, ring 2.56, track (frames 19:109, 19:115, 19:703).
 * - [K3]: box 24, ring 2.64, no track (frames 36:227, 36:233, 36:565, 59:75).
 * - [K4]: box 24, ring 2.4, no track (frames 40:14, 49:766, 49:884, 49:1841, 49:2122).
 * - [K5]: box 20, ring 2.0, no track (frames 49:1485, 49:1486).
 * - [K6]: box 13.7143, ring 1.3714, track, centred in a 24 x 24 container ([container]; frame nodes 202:238, 202:262 of the card form).
 */
enum class SpinnerKind(val box: Dp, val ringWidth: Dp, val hasTrack: Boolean, val container: Dp = box) {
    K1(32.dp, 3.2.dp, true),
    K2(32.dp, 2.56.dp, true),
    K3(24.dp, 2.64.dp, false),
    K4(24.dp, 2.4.dp, false),
    K5(20.dp, 2.0.dp, false),
    K6(13.7143.dp, 1.3714.dp, true, container = 24.dp),
}

/** The arc of every spinner: the `accent` token (#00796b in every frame). */
fun tealFinanceSpinnerArcColor(scheme: ColorScheme): Color = scheme.primary

/** The track of a spinner whose frame has a track node: the `border` token (#d5e3df light), else none. */
fun tealFinanceSpinnerTrackColor(scheme: ColorScheme, kind: SpinnerKind): Color =
    if (kind.hasTrack) scheme.outlineVariant else Color.Transparent

/** Everything that [TealFinanceSpinner] passes to the indicator: the one source of the draw values of a spinner. */
class SpinnerSpec(val box: Dp, val ringWidth: Dp, val arc: Color, val track: Color, val cap: StrokeCap, val gap: Dp)

/** The draw values of a spinner of [kind]: its box and ring width, the arc, the track (kinds with a track node), flat ends, no gap. */
fun tealFinanceSpinnerSpec(scheme: ColorScheme, kind: SpinnerKind) = SpinnerSpec(
    box = kind.box,
    ringWidth = kind.ringWidth,
    arc = tealFinanceSpinnerArcColor(scheme),
    track = tealFinanceSpinnerTrackColor(scheme, kind),
    cap = TEAL_FINANCE_SPINNER_CAP,
    gap = TEAL_FINANCE_SPINNER_GAP,
)

/** Flat ends of the arc on every spinner (a filled `arcData` ellipse has no cap). */
val TEAL_FINANCE_SPINNER_CAP: StrokeCap = StrokeCap.Butt

/** No gap between the arc and the track: the track is a full ring under the arc. */
val TEAL_FINANCE_SPINNER_GAP: Dp = 0.dp

/** Spinner in the white circle of the saving mask of the account form (frame node 24:1053). */
val TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER = SpinnerKind.K1

/** Spinner in the white circle of the saving mask of the record form (frame node 36:565). */
val TEAL_FINANCE_RECORD_BUSY_SPINNER = SpinnerKind.K3

/** Spinner of the account list loading layer (frame node 24:499): in a white circle. */
val TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER = SpinnerKind.K1

/** Spinner of the saving layer of the delete record dialog (frame node 59:75): in a white circle. */
val TEAL_FINANCE_RECORD_DELETE_DIALOG_SPINNER = SpinnerKind.K3

/** Trailing spinner of a pick field that loads its options on the record form (frame nodes 36:227, 36:233). */
val TealFinanceRecordPickSpinner = SpinnerKind.K3

/** Trailing spinner of a pick field that loads its options on the recurring rule form (frame nodes 49:1485, 49:1486). */
val TealFinanceRecurringPickSpinner = SpinnerKind.K5

/** The forms with a pick field that loads its options. */
enum class PickForm { Record, Recurring }

/** The spinner of the pick fields of [form]: K3 on the record form, K5 on the recurring rule form. */
fun pickFieldSpinner(form: PickForm): SpinnerKind = when (form) {
    PickForm.Record -> TealFinanceRecordPickSpinner
    PickForm.Recurring -> TealFinanceRecurringPickSpinner
}

/** Spinner of the loading card of the record edit form: no frame draws this card, so it takes the kind of the record form (frames 36:565, 36:227). */
val TEAL_FINANCE_RECORD_LOADING_CARD_SPINNER = SpinnerKind.K3

/** Gap between the spinner and the text 載入中 of a loading card (frame nodes 62:44, 40:13). */
val TEAL_FINANCE_LOADING_CARD_GAP: Dp = 8.dp

/**
 * A loading card (spinner above 載入中, centred in a card of a fixed [height] with inner [padding]).
 * [textLineHeight] is 21 in every frame but the home page (frame node 44:96: automatic, 17 high).
 */
class LoadingCardStyle(val height: Dp, val padding: Dp, val spinner: SpinnerKind, val textLineHeight: TextUnit) {
    /** Top of the spinner inside the card: the spinner, the gap and the text are centred as one block. */
    fun spinnerTop(): Dp = (height - (spinner.box + TEAL_FINANCE_LOADING_CARD_GAP + textLineHeight.value.dp)) / 2
}

/** Account list and account form (frame nodes 24:219, 62:44): 128 high, padding 16, spinner K1. */
val TealFinanceLoadingCardStandard = LoadingCardStyle(128.dp, 16.dp, SpinnerKind.K1, 21.sp)

/** Home page (frame node 44:92): as the standard card; the text has the automatic line height 17 (node 44:96). */
val TealFinanceHomeLoadingCard = LoadingCardStyle(128.dp, 16.dp, SpinnerKind.K1, 17.sp)

/** Budget page, the two cards (frame nodes 19:108, 19:114): 128 high, padding 16, spinner K2. */
val TealFinanceBudgetLoadingCard = LoadingCardStyle(128.dp, 16.dp, SpinnerKind.K2, 21.sp)

/** Category list (frame node 29:325): 128 high, padding 16, spinner K1. */
val TealFinanceCategoryLoadingCard = LoadingCardStyle(128.dp, 16.dp, SpinnerKind.K1, 21.sp)

/** Recurring rule list (frame node 40:13): 103 high, padding 24, spinner K4. */
val TealFinanceRecurringListLoadingCard = LoadingCardStyle(103.dp, 24.dp, SpinnerKind.K4, 21.sp)

/** Recurring rule form while the rule loads (frame node 49:2121): 103 high, padding 24, spinner K4. */
val TealFinanceRecurringFormLoadingCard = LoadingCardStyle(103.dp, 24.dp, SpinnerKind.K4, 21.sp)

/** The screens that draw a loading card. */
enum class LoadingSite { AccountList, AccountForm, Home, Budget, CategoryList, RecurringList, RecurringForm }

/** The loading card of [site]: the style of its frame. */
fun loadingCardStyle(site: LoadingSite): LoadingCardStyle = when (site) {
    LoadingSite.AccountList, LoadingSite.AccountForm -> TealFinanceLoadingCardStandard
    LoadingSite.Home -> TealFinanceHomeLoadingCard
    LoadingSite.Budget -> TealFinanceBudgetLoadingCard
    LoadingSite.CategoryList -> TealFinanceCategoryLoadingCard
    LoadingSite.RecurringList -> TealFinanceRecurringListLoadingCard
    LoadingSite.RecurringForm -> TealFinanceRecurringFormLoadingCard
}

/** The text 載入中 of a loading card: 14 Regular, `muted`; the line height is that of [style]. */
fun tealFinanceLoadingCardTextStyle(typography: Typography, style: LoadingCardStyle): TextStyle =
    typography.bodyMedium.copy(lineHeight = style.textLineHeight)

/** Spinner in the 取得匯率 button while the rate loads: a 20 box, as the frame `stage-3 新增紀錄 外幣支出 取得匯率中` draws it (node 76:330). */
val TEAL_FINANCE_FETCH_RATE_SPINNER = SpinnerKind.K5

/** Spinner in the white circle of the record edit form while its record loads (frame `stage-3 編輯紀錄 載入中`, node 124:492). */
val TEAL_FINANCE_RECORD_LOADING_SPINNER = SpinnerKind.K3

/** The white circle of the loading state of the record edit form: 56 across, as the circle of the saving mask (frame node 124:492). */
val TEAL_FINANCE_RECORD_LOADING_CIRCLE: Dp = 56.dp
