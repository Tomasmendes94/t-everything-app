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

    private fun found(search: String, vararg cents: Long) = cents.filter { purchase.copy(movement = purchase.movement.copy(cents = it)).matches(search, null) }

    @Test fun searchFindsAmounts() {
        val some = longArrayOf(-600000, 600000, -600050, -6000, -600, -60000)
        for (euros in listOf("6.000", "6000", "6.000 €")) assertEquals(euros, listOf(-600000L, 600000L, -600050L), found(euros, *some))
        for (exact in listOf("6.000,00", "6000,00", "6000.00", "6.000.00")) assertEquals(exact, listOf(-600000L, 600000L), found(exact, *some))
        for (exact in listOf("45,67", "45.67", " 45,67€")) assertEquals(exact, listOf(-4567L, 4567L), found(exact, -4567, 4567, -4500, -456700))
        assertEquals("45,5 is 45,50", listOf(-4550L), found("45,5", -4550, -4505, -4500))
        assertEquals("a comma that waits for the cents", listOf(-4567L), found("45,", -4567, -112))
        for (out in listOf("-45,67", "−45,67", "- 45.67")) assertEquals(out, listOf(-4567L), found(out, -4567, 4567))
        assertEquals(listOf(4567L), found("+45,67", -4567, 4567))
        for (none in listOf("6.00.0", "1,234", "45,67,", "99999999999999999999", "-", "€")) assertEquals(none, emptyList<Long>(), found(none, -4567, -123400, -600000))
    }

    @Test fun aNumberCanAlsoBeInTheText() {
        val shop = purchase.copy(movement = purchase.movement.copy(text = "COMPRA LOJA 24"))
        assertTrue(shop.matches("24", null))
        assertFalse(shop.matches("24", Category.HEALTH))
        assertFalse(shop.matches("25", null))
    }

    @Test fun onlySpendingHasAPageForItsShop() {
        assertTrue(purchase.hasShop())
        assertTrue("a refund", purchase.copy(movement = purchase.movement.copy(cents = 500)).hasShop())
        for (category in listOf(Category.TRANSFER, Category.INVESTMENT, Category.INCOME)) assertFalse(purchase.copy(category = category).hasShop())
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
