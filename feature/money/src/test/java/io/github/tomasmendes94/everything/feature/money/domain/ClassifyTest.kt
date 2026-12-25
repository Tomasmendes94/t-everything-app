package io.github.tomasmendes94.everything.feature.money.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ClassifyTest {
    private fun of(vararg movements: Movement, rules: Map<String, Category> = emptyMap()): List<Pair<Category, Boolean>> {
        val entries = entries(movements.toList(), rules::get).associateBy { it.movement.id }
        return movements.map { entries.getValue(it.id).run { category to unsure } }
    }

    private fun caixaIs(text: String, cents: Long = -1000) = of(caixa(day(5), cents, text)).single()

    @Test fun `the merchant without what the bank adds`() {
        mapOf(
            "COMPRA 1234 CONTINENTE ODIVELAS" to "CONTINENTE",
            "COMPRAS C.DEB CONTINENTE 05/08" to "CONTINENTE",
            "COMPRAS C.DEB PINGO DOCE LISBOA PT" to "PINGO DOCE",
            "Pingo Doce" to "PINGO DOCE",
            "DEVOLUÇÃO COMPRA 1234 CONTINENTE" to "CONTINENTE",
            "DD EDP COMERCIAL 123456789" to "EDP COMERCIAL",
            "TRF MBWAY JOSÉ MAIA" to "JOSE MAIA",
            "PAYPAL *NETFLIX" to "NETFLIX",
            "AMZN MKTP PT*2K4AB1" to "AMZN MKTP",
            "H3 COLOMBO" to "H3 COLOMBO",
            "LEVANTAMENTO ALMADA 1234" to "LEVANTAMENTO",
            "COMPRA CAFE PORTO" to "CAFE PORTO",
            "PORTO" to "PORTO",
            "COMPRA 1234" to "COMPRA",
            "ATM Rua Exemplo 5" to "ATM RUA EXEMPLO",
            "ATM Lounge" to "ATM LOUNGE",
            "Trf Mbway 912XXX345" to "912XXX345",
            "TRF MBWAY 912345678" to "912345678",
            "TRF MBWAY 912345678 JOSE" to "JOSE",
            "COMPRA 912345678" to "COMPRA",
            "12345" to "12345",
        ).forEach { (text, key) -> assertEquals(text, key, merchantKey(text)) }
        assertEquals("Pastelaria São João de Cima", merchantName("COMPRA 1234 PASTELARIA SÃO JOÃO DE CIMA LISBOA"))
        assertEquals("McDonald's", merchantName("McDonald's"))
        assertEquals("EDP Comercial", merchantName("DD EDP COMERCIAL 123"))
        assertEquals("MB WAY 912XXX345", merchantName("Trf Mbway 912XXX345"))
        assertEquals("", merchantKey(""))
    }

    @Test fun `well-known names and phrases`() {
        mapOf(
            "COMPRA CONTINENTE ODIVELAS" to Category.GROCERIES,
            "COMPRA UBER EATS" to Category.EATING_OUT,
            "COMPRA UBER TRIP" to Category.TRANSPORT,
            "COMPRA GALP LOURES" to Category.TRANSPORT,
            "COMPRA CINEMAS NOS" to Category.LEISURE,
            "DD NOS COMUNICACOES" to Category.BILLS,
            "DD EDP COMERCIAL 1234" to Category.BILLS,
            "NETFLIX.COM" to Category.SUBSCRIPTIONS,
            "LEVANTAMENTO ALMADA" to Category.CASH,
            "COMISSÃO CONTA PACOTE" to Category.BILLS,
        ).forEach { (text, category) -> assertEquals(text, category to false, caixaIs(text)) }
        assertEquals(Category.INCOME to false, caixaIs("TFI SALARIO EMPRESA", 100000))
        assertEquals(Category.OTHER to true, caixaIs("COMPRA LOJA QUALQUER"))
        assertEquals(Category.INCOME to true, caixaIs("TRF DE JOSE", 1000))
        assertEquals("a person with the name of a shop", Category.OTHER to true, caixaIs("TRF P/ ANA LIDL"))
        assertEquals("a part of a word", Category.OTHER to true, caixaIs("COMPRA ALDINA"))
    }

    @Test fun `more well-known names`() {
        mapOf(
            "COMPRA EL CORTE INGLES" to Category.SHOPPING,
            "COMPRA MC DONALDS" to Category.EATING_OUT,
            "BAKERY CENTRAL" to Category.EATING_OUT,
            "Google*Google One" to Category.SUBSCRIPTIONS,
            "GOOGLE *Google Play" to Category.LEISURE,
            "COMPRA GOOGLE STORE" to Category.SHOPPING,
            "GOLD ENERGY" to Category.BILLS,
            "RENT A CAR EXEMPLO" to Category.TRAVEL,
            "COMPRA PARKING CENTRO" to Category.TRANSPORT,
            "COMPRA BARBEARIA EXEMPLO" to Category.HEALTH,
            "COMPRA PULL&BEAR" to Category.OTHER,
            "COMPRA PULL & BEAR" to Category.SHOPPING,
            "ATM Rua Exemplo" to Category.CASH,
        ).forEach { (text, category) -> assertEquals(text, category to (category == Category.OTHER), caixaIs(text)) }
        assertEquals("a bar in Trade Republic's list", Category.OTHER to true, of(trade(day(5), -500, "ATM Lounge", Category.OTHER)).single())
        assertEquals("a shop paid with MB WAY", Category.LEISURE to false, caixaIs("MBWAY - CINEMAS"))
        assertEquals("a person", Category.OTHER to true, caixaIs("TRF MBWAY ANA CINEMAS"))
    }

    @Test fun `a name that Caixa cut off`() {
        assertEquals(Category.BILLS to false, caixaIs("SERVICOS MUNICIPALIZA"))
        assertEquals(Category.GROCERIES to false, caixaIs("COMPRA SA SUPERMERCAD"))
        assertEquals("not cut off", Category.OTHER to true, caixaIs("SUPERMERCAD"))
        assertEquals("one common word says nothing", Category.OTHER to true, caixaIs("COMPRA LOJA  SERVICOS"))
    }

    @Test fun `a rule for one MB WAY number is not for everybody`() {
        val rules = mapOf("912XXX345" to Category.EATING_OUT)
        val entries = of(caixa(day(5), -500, "Trf Mbway 912XXX345"), caixa(day(5), -500, "Trf Mbway 934XXX678"), rules = rules)
        assertEquals(listOf(Category.EATING_OUT to false, Category.OTHER to true), entries)
    }

    @Test fun `you, a rule, the bank and T, in that order`() {
        val lunch = trade(day(5), -1200, "Continente", Category.EATING_OUT)
        val rules = mapOf("CONTINENTE" to Category.HEALTH)
        assertEquals(Category.EATING_OUT to false, of(lunch).single())
        assertEquals(Category.HEALTH to false, of(lunch, rules = rules).single())
        assertEquals(Category.TRAVEL to false, of(lunch.copy(chosen = Category.TRAVEL), rules = rules).single())
        assertEquals("the bank does not know the shop", Category.GROCERIES to false, of(lunch.copy(hint = Category.OTHER)).single())
        assertEquals(Category.OTHER to true, of(trade(day(5), -1200, "Loja", Category.OTHER)).single())
    }

    @Test fun `a rule for a shop does not make spending of its shares`() {
        val share = trade(day(5), -5000, "Amazon.com", Category.INVESTMENT, Trade("US0000000001", "Amazon.com", "1".toBigDecimal()))
        assertEquals(Category.INVESTMENT to false, of(share, rules = mapOf("AMAZON" to Category.SHOPPING)).single())
    }

    @Test fun `money back is of the same category`() {
        val purchase = caixa(day(5), -5000, "COMPRA 1234 LOJA QUALQUER")
        val back = caixa(day(9), 2000, "DEVOLUCAO LOJA QUALQUER")
        assertEquals(listOf(Category.OTHER to true, Category.OTHER to true), of(purchase, back))
        assertEquals(List(2) { Category.HEALTH to false }, of(purchase.copy(chosen = Category.HEALTH), back))
        assertEquals("without the purchase", Category.OTHER to true, of(back).single())
        assertEquals("Trade Republic gives no shop", Category.OTHER to true, of(trade(day(5), 300, "Loja", Category.OTHER)).single())
        val salary = caixa(day(9), 200000, "TFI SALARIO LOJA QUALQUER")
        assertEquals(Category.INCOME to false, of(purchase, salary)[1])
    }

    @Test fun `between own accounts`() {
        val transfer = Category.TRANSFER to false
        val out = caixa(day(5), -50000, "TRF P/ CLIENTE FICTICIO")
        val into = trade(day(7), 50000, "Incoming transfer")
        assertEquals(listOf(transfer, transfer), of(out, into))
        assertEquals("the other way", listOf(transfer, transfer), of(caixa(day(7), 9900, "TRF DE EU"), trade(day(5), -9900, "Eu")))
        assertEquals("Caixa names it", transfer, caixaIs("TRF IMED P/ TRADE REPUBLIC"))
        assertEquals("a top-up by card", listOf(transfer, transfer), of(caixa(day(5), -50000, "COMPRA TRADE REPUBLIC"), into))
        assertEquals("too long ago", Category.INCOME to true, of(out, into.copy(date = day(11)))[1])
        assertEquals("from somebody else", Category.INCOME to true, of(into).single())
        assertEquals("twice", List(4) { transfer }, of(out, into, out.copy(id = "o", date = day(6)), into.copy(id = "i", date = day(8))))
        assertEquals(
            "one of them went to somebody else", listOf(Category.OTHER to true, Category.OTHER to true, Category.INCOME to true),
            of(out, out.copy(id = "o", text = "TRF P/ JOSE"), into),
        )
        assertEquals(
            "but not when Caixa says which", listOf(transfer, Category.OTHER to true, transfer),
            of(out.copy(text = "TRF TRADE REPUBLIC"), out.copy(id = "o", text = "TRF P/ JOSE"), into),
        )
    }

    @Test fun `between own accounts, by your name`() {
        val transfer = Category.TRANSFER to false
        val income = Category.INCOME to true
        val out = trade(day(21), -80000, "JOAO EXEMPLO COSTA SILVA")
        val into = caixa(day(21), 80000, "TFI Jo o Exemplo Da")
        val unknown = caixa(day(22), 80000, "TRANSFERENCIA")
        assertEquals("the same amount from somewhere else", listOf(transfer, transfer, income), of(out, into, unknown))
        assertEquals("a day later", listOf(transfer, transfer, income), of(out, into.copy(date = day(22)), unknown.copy(date = day(21))))
        assertEquals("the last name", listOf(transfer, transfer, income), of(out, into.copy(text = "TRF Joao Silva"), unknown))
        assertEquals("only a first name", listOf(Category.OTHER to true, income, income), of(out, into.copy(text = "TRF Joao Lopes"), unknown))
        assertEquals("without names it is not clear", listOf(Category.OTHER to true, income, income), of(out, into.copy(text = "TRF"), unknown))
    }

    @Test fun `a lunch that a friend paid back is not a transfer`() {
        val lunch = trade(day(5), -1200, "Tasca", Category.OTHER)
        assertEquals(listOf(Category.EATING_OUT to false, Category.INCOME to true), of(lunch, caixa(day(6), 1200, "TRF MBWAY JOSE")))
        val shopping = caixa(day(5), -5000, "COMPRA CONTINENTE")
        assertEquals(Category.GROCERIES to false, of(shopping, trade(day(5), 5000, "Incoming transfer"))[0])
    }
}
