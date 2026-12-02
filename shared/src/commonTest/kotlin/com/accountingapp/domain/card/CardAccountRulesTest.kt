package com.accountingapp.domain.card

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 綁定帳戶與回饋帳戶 (信用卡.md): which account can be the bound account and which can be the reward account. */
class CardAccountRulesTest {
    private val world = CardWorld()

    @Test
    fun anActiveTwdCurrentAccountCanBeBound() {
        assertTrue(CardAccountRules.canBind(world.current()))
    }

    @Test
    fun anArchivedAccountCannotBeBound() {
        val account = world.current()
        world.archiveAccount(account)

        assertFalse(CardAccountRules.canBind(world.accountRepository.get(account.id)!!))
    }

    @Test
    fun aForeignCurrentAccountCannotBeBound() {
        assertFalse(CardAccountRules.canBind(world.usdCurrent()))
    }

    @Test
    fun aFixedDepositACashAccountAndAPointsAccountCannotBeBound() {
        assertFalse(CardAccountRules.canBind(world.fixedDeposit()))
        assertFalse(CardAccountRules.canBind(world.cash()))
        assertFalse(CardAccountRules.canBind(world.points()))
    }

    @Test
    fun anActiveTwdAccountOfEveryTypeThatIsNotPointsCanBeACashRewardAccount() {
        assertTrue(CardAccountRules.canReceiveCashReward(world.current()))
        assertTrue(CardAccountRules.canReceiveCashReward(world.fixedDeposit()))
        assertTrue(CardAccountRules.canReceiveCashReward(world.cash()))
    }

    @Test
    fun aPointsAccountAForeignAccountAndAnArchivedAccountCannotBeACashRewardAccount() {
        val archived = world.cash("封存現金")
        world.archiveAccount(archived)

        assertFalse(CardAccountRules.canReceiveCashReward(world.points()))
        assertFalse(CardAccountRules.canReceiveCashReward(world.usdCurrent()))
        assertFalse(CardAccountRules.canReceiveCashReward(world.accountRepository.get(archived.id)!!))
    }

    @Test
    fun onlyAnActivePointsAccountCanBeAPointsRewardAccount() {
        val archived = world.points("封存點數")
        world.archiveAccount(archived)

        assertTrue(CardAccountRules.canReceivePointsReward(world.points()))
        assertFalse(CardAccountRules.canReceivePointsReward(world.accountRepository.get(archived.id)!!))
        assertFalse(CardAccountRules.canReceivePointsReward(world.current()))
        assertFalse(CardAccountRules.canReceivePointsReward(world.cash()))
    }

    @Test
    fun aRewardAccountIsACashRewardAccountOrAPointsRewardAccount() {
        assertTrue(CardAccountRules.canReceiveReward(world.current()))
        assertTrue(CardAccountRules.canReceiveReward(world.points()))
        assertFalse(CardAccountRules.canReceiveReward(world.usdCurrent()))
    }
}
