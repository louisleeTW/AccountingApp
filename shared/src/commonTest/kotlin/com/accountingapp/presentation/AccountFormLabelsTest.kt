package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The label of each field of the account form, in the order of the stage-3 frames (71:2, 71:323, 117:2) and of the field
 * table of 帳戶管理-新增編輯.md. A required field (是否必填: 是) carries the marker ` *`; an optional field has none.
 */
class AccountFormLabelsTest {
    @Test
    fun theRateFieldOfAFixedDepositIsLabelledWithTheWordOfTheSpecificationOnly() {
        assertEquals("利率", AccountFormLabels.InterestRate)
        assertFalse(AccountFormLabels.InterestRate.contains("%"))
    }

    @Test
    fun theLabelsOfTheRequiredFieldsCarryTheMarker() {
        assertEquals("名稱 *", AccountFormLabels.Name)
        assertEquals("類型 *", AccountFormLabels.Type)
        assertEquals("幣別 *", AccountFormLabels.Currency)
        assertEquals("初始餘額 *", AccountFormLabels.Balance)
        assertEquals("初始匯率 *", AccountFormLabels.InitialRate)
    }

    @Test
    fun theLabelsOfTheOptionalFieldsCarryNoMarker() {
        assertEquals("到期日", AccountFormLabels.MaturityDate)
        assertEquals("利率", AccountFormLabels.InterestRate)
        assertEquals("存款下限", AccountFormLabels.MinimumBalance)
    }

    @Test
    fun theFieldsFollowTheOrderOfTheFrames() {
        assertEquals(
            listOf("名稱 *", "類型 *", "幣別 *", "初始餘額 *", "初始匯率 *", "到期日", "利率", "存款下限"),
            AccountFormLabels.inOrder,
        )
    }
}
