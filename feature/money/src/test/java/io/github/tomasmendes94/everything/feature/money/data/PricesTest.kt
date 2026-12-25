package io.github.tomasmendes94.everything.feature.money.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PricesTest {
    @Test fun `only the security that was asked for`() {
        val answer = """[{"isin":"IE00TEST0028","instrumentId":1},{"isin":"IE00TEST0010","instrumentId":44}]"""
        assertEquals(44L, instrumentId(answer, "IE00TEST0010"))
        assertNull(instrumentId("[]", "IE00TEST0010"))
    }

    @Test fun `the last price, in cents`() {
        val answer = """{"series":{"history":{"data":[[1797984000000,131.845],[1798063199000,132.1475]]}}}"""
        val price = lastPrice(answer, "IE00TEST0010")!!
        assertEquals(0, "13214.75".toBigDecimal().compareTo(price.cents))
        assertEquals(LocalDate.of(2026, 12, 23), price.date)
        assertNull(lastPrice("""{"series":{"history":{"data":[]}}}""", "IE00TEST0010"))
    }
}
