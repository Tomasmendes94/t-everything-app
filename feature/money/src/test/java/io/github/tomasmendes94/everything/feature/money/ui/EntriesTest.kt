package io.github.tomasmendes94.everything.feature.money.ui

import io.github.tomasmendes94.everything.feature.money.domain.Account
import io.github.tomasmendes94.everything.feature.money.domain.Category
import io.github.tomasmendes94.everything.feature.money.domain.Entry
import io.github.tomasmendes94.everything.feature.money.domain.Every
import io.github.tomasmendes94.everything.feature.money.domain.Movement
import io.github.tomasmendes94.everything.feature.money.domain.Source
import io.github.tomasmendes94.everything.feature.money.domain.merchantKey
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EntriesTest {
    private val purchase = Entry(
        Movement("1", Account.CAIXA, LocalDate.of(2026, 3, 10), -1234, "COMPRA SAMPLE STORE", Source.FILE),
        "Sample store", Category.OTHER, unsure = true,
    )

    @Test fun purchasesDefaultToAlwaysButUnclearTransfersDoNot() {
        assertTrue(purchase.forMerchant())
        assertFalse(purchase.copy(movement = purchase.movement.copy(text = "TRANSFERENCIA")).forMerchant())
        assertFalse(purchase.copy(category = Category.TRANSFER, unsure = false).forMerchant())
        assertFalse(purchase.copy(movement = purchase.movement.copy(cents = 1234)).forMerchant())
        assertFalse(purchase.copy(merchant = "").forMerchant())
        assertFalse(purchase.copy(movement = purchase.movement.copy(hint = Category.INVESTMENT)).canRemember())
        assertTrue(purchase.copy(movement = purchase.movement.copy(text = "Sample store", hint = Category.OTHER)).forMerchant())
    }

    @Test fun searchIncludesBankTextAndRespectsCategory() {
        assertTrue(purchase.matches("compra", Category.OTHER))
        assertTrue(purchase.matches("CAIXA", null))
        assertFalse(purchase.matches("Sample", Category.HEALTH))
        assertFalse(purchase.matches("unknown", null))
    }

    @Test fun pendingChoiceDoesNotOverwriteManualChoicesOrTransfers() {
        val another = purchase.copy(movement = purchase.movement.copy(id = "2"))
        val chosen = another.copy(movement = another.movement.copy(chosen = Category.HEALTH), category = Category.HEALTH, unsure = false)
        val transfer = another.copy(category = Category.TRANSFER, unsure = false)
        val once = Choice(purchase, Category.GROCERIES, always = false)
        assertFalse(once.preview(purchase).unsure)
        assertEquals(another, once.preview(another))
        val always = Choice(purchase, Category.GROCERIES, always = true)
        assertEquals(Category.GROCERIES, always.preview(another).category)
        assertEquals(chosen, always.preview(chosen))
        assertEquals(transfer, always.preview(transfer))
        assertTrue(purchase.unsure)
    }

    @Test fun newBillKeepsAccountDateAndMerchant() {
        val bill = purchase.toBill()
        assertEquals(1234L, bill.cents)
        assertEquals(purchase.movement.account, bill.account)
        assertEquals(purchase.movement.date, bill.anchor)
        assertEquals(merchantKey(purchase.movement.text), bill.merchantKey)
        assertEquals(Category.BILLS, bill.category)
        assertEquals(Every.MONTH, bill.every)
        assertEquals(Category.INVESTMENT, purchase.copy(category = Category.INVESTMENT).toBill().category)
    }
}
