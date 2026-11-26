package dev.jmakovicka.fintozzi.data.setup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SetupBootstrapTest {

    @Test
    fun `empty database requires currencies first across all requirements`() {
        val snapshot = SetupBootstrapSnapshot.EMPTY

        assertEquals(SetupStep.CURRENCIES, snapshot.nextMissingStep(SetupRequirement.CURRENCIES))
        assertEquals(SetupStep.CURRENCIES, snapshot.nextMissingStep(SetupRequirement.ACCOUNTS))
        assertEquals(SetupStep.CURRENCIES, snapshot.nextMissingStep(SetupRequirement.TRANSACTIONS))

        assertFalse(snapshot.isSatisfied(SetupRequirement.CURRENCIES))
        assertFalse(snapshot.isSatisfied(SetupRequirement.ACCOUNTS))
        assertFalse(snapshot.isSatisfied(SetupRequirement.TRANSACTIONS))
    }

    @Test
    fun `currencies satisfy currency requirement and advance higher requirements to accounts`() {
        val snapshot = SetupBootstrapSnapshot(
            hasCurrencies = true,
            hasAccounts = false,
            hasTransactions = false,
        )

        assertNull(snapshot.nextMissingStep(SetupRequirement.CURRENCIES))
        assertTrue(snapshot.isSatisfied(SetupRequirement.CURRENCIES))

        assertEquals(SetupStep.ACCOUNTS, snapshot.nextMissingStep(SetupRequirement.ACCOUNTS))
        assertEquals(SetupStep.ACCOUNTS, snapshot.nextMissingStep(SetupRequirement.TRANSACTIONS))

        val accountSteps = snapshot.stepsFor(SetupRequirement.ACCOUNTS)
        assertEquals(
            listOf(
                SetupStepStatus(SetupStep.CURRENCIES, isCompleted = true, isCurrent = false),
                SetupStepStatus(SetupStep.ACCOUNTS, isCompleted = false, isCurrent = true),
            ),
            accountSteps,
        )
    }

    @Test
    fun `currencies and accounts satisfy account requirement and advance reports to transactions`() {
        val snapshot = SetupBootstrapSnapshot(
            hasCurrencies = true,
            hasAccounts = true,
            hasTransactions = false,
        )

        assertTrue(snapshot.isSatisfied(SetupRequirement.CURRENCIES))
        assertTrue(snapshot.isSatisfied(SetupRequirement.ACCOUNTS))
        assertEquals(SetupStep.TRANSACTIONS, snapshot.nextMissingStep(SetupRequirement.TRANSACTIONS))

        val reportSteps = snapshot.stepsFor(SetupRequirement.TRANSACTIONS)
        assertEquals(
            listOf(
                SetupStepStatus(SetupStep.CURRENCIES, isCompleted = true, isCurrent = false),
                SetupStepStatus(SetupStep.ACCOUNTS, isCompleted = true, isCurrent = false),
                SetupStepStatus(SetupStep.TRANSACTIONS, isCompleted = false, isCurrent = true),
            ),
            reportSteps,
        )
    }

    @Test
    fun `all prerequisites satisfied clears missing steps for all requirements`() {
        val snapshot = SetupBootstrapSnapshot.ALL_READY

        assertNull(snapshot.nextMissingStep(SetupRequirement.CURRENCIES))
        assertNull(snapshot.nextMissingStep(SetupRequirement.ACCOUNTS))
        assertNull(snapshot.nextMissingStep(SetupRequirement.TRANSACTIONS))
        assertTrue(snapshot.isSatisfied(SetupRequirement.TRANSACTIONS))
    }

    @Test
    fun `checklist for currency requirement previews currencies then accounts`() {
        val steps = SetupBootstrapSnapshot.EMPTY.stepsFor(SetupRequirement.CURRENCIES)
        assertEquals(
            listOf(
                SetupStepStatus(SetupStep.CURRENCIES, isCompleted = false, isCurrent = true),
                SetupStepStatus(SetupStep.ACCOUNTS, isCompleted = false, isCurrent = false),
            ),
            steps,
        )
    }
}
