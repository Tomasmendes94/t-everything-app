package io.github.tomasmendes94.everything.feature.money.domain

import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.abs

/**
 * What each movement is. The first that knows it decides: you, a transfer between your accounts, your rule for the
 * merchant, the bank, and then well-known names. [rule] gets a [merchantKey].
 */
internal fun entries(movements: List<Movement>, rule: (String) -> Category?): List<Entry> {
    val transfers = ownTransfers(movements)
    fun ruled(movement: Movement) = if (movement.isInvestment) null else rule(merchantKey(movement.text))
    val (refunds, others) = movements.partition { it.chosen == null && it.id !in transfers && ruled(it) == null && it.mayBeRefund() }
    val known = others.map { movement ->
        val category = movement.chosen
            ?: Category.TRANSFER.takeIf { movement.id in transfers }
            ?: ruled(movement)
            ?: movement.hint.takeIf { it != Category.OTHER }
            ?: wellKnown(movement)
        movement.entry(category, if (movement.cents < 0) Category.OTHER else Category.INCOME)
    }
    // Money back is not income: it lowers what you spent on the same thing.
    val purchases = known.filter { it.movement.cents < 0 && it.category.group in SPENDING && !it.movement.isInvestment }
        .groupBy { merchantKey(it.movement.text) }
    return known + refunds.map { refund ->
        val same = purchases[merchantKey(refund.text)].orEmpty()
        val purchase = same.filter { it.movement.date <= refund.date }.maxByOrNull { it.movement.date } ?: same.minByOrNull { it.movement.date }
        if (purchase != null) {
            Entry(refund, merchantName(refund.text), purchase.category, purchase.unsure)
        } else {
            val category = refund.hint.takeIf { it != Category.OTHER } ?: wellKnown(refund)
            refund.entry(category, if (refund.hint != null || isPurchase(refund.text) || isRefund(refund.text)) Category.OTHER else Category.INCOME)
        }
    }
}

private fun Movement.entry(category: Category?, otherwise: Category) =
    Entry(this, merchantName(text), category ?: otherwise, unsure = category == null && cents != 0L)

/** It touches investments. A rule for the shop Amazon says nothing about the share Amazon. */
internal val Movement.isInvestment get() = trade != null || hint == Category.INVESTMENT || hint == Category.RETURNS

private val SPENDING = setOf(Group.FLEXIBLE, Group.FIXED)

/** Money that came in other than by a transfer, so probably from a shop. */
private fun Movement.mayBeRefund() = cents > 0 && !isInvestment &&
    if (account == Account.TRADE_REPUBLIC) hint?.group in SPENDING else hint == null && !isTransfer(text)

/** The IDs of what went from one of your accounts to the other. */
internal fun ownTransfers(movements: List<Movement>): Set<String> {
    val candidates = movements.filter { it.cents != 0L && (it.chosen == null || it.chosen == Category.TRANSFER) }
    val found = candidates.filterTo(ArrayList()) { it.hint == Category.TRANSFER }
    val broker = candidates.filterTo(ArrayList()) { it.account == Account.TRADE_REPUBLIC && it.trade == null && (it.hint == null || it.hint == Category.TRANSFER) }
    val (named, others) = candidates.filter { it.account == Account.CAIXA }.partition { TRADE_REPUBLIC in plain(it.text).replace(" ", "") }
    fun opposite(one: Movement, other: Movement) = one.cents == -other.cents && abs(DAYS.between(one.date, other.date)) <= TRANSFER_DAYS

    // Caixa names Trade Republic: certain, also while the other side is not in T yet.
    named.sortedBy { it.date }.forEach { bank ->
        found += bank
        broker.filter { opposite(bank, it) }.minByOrNull { abs(DAYS.between(bank.date, it.date)) }?.let {
            found += it
            broker -= it
        }
    }
    val left = others.filterTo(ArrayList()) { it.hint == null && !isPurchase(it.text) && !isRefund(it.text) && wellKnown(it) == null }
    // Both sides name the same person, which is you: also when somebody else sent the same amount that week.
    left.flatMap { bank -> broker.filter { opposite(bank, it) && samePerson(bank.text, it.text) }.map { bank to it } }
        .sortedBy { (bank, other) -> abs(DAYS.between(bank.date, other.date)) }
        .forEach { (bank, other) ->
            if (bank in left && other in broker) {
                found += listOf(bank, other)
                left -= bank
                broker -= other
            }
        }
    // Otherwise the amounts have to agree, and there may not be more on one side than on the other: then one of them went elsewhere.
    while (left.isNotEmpty()) {
        val here = hashSetOf(left.removeAt(0))
        val there = HashSet<Movement>()
        do {
            val before = here.size + there.size
            there += broker.filter { b -> here.any { opposite(it, b) } }
            here += left.filter { l -> there.any { opposite(it, l) } }
        } while (here.size + there.size > before)
        left -= here
        if (here.size == there.size) found += here + there
    }
    return found.mapTo(HashSet()) { it.id }
}

/**
 * Whether [short], as Caixa writes it, can be the person with the full name [full]. Caixa cuts a name off, leaves out
 * names in the middle, and makes a space of a letter with an accent: "Jo o Exemplo Da" for "JOAO EXEMPLO SILVA".
 */
private fun samePerson(short: String, full: String): Boolean {
    val names = merchantKey(full).split(' ')
    val parts = merchantKey(short).split(' ')
    fun fits(part: String, name: String) = part.length >= 2 && name.startsWith(part)
    return fits(parts.first(), names.first()) && parts.drop(1).any { part -> part.length >= 3 && names.drop(1).any { fits(part, it) } }
}

private const val TRADE_REPUBLIC = "TRADEREPUBLIC"
private const val TRANSFER_DAYS = 5L

/** From the names of big Portuguese merchants and Caixa's own phrases. Null when T does not recognise it. */
private fun wellKnown(movement: Movement): Category? {
    val text = " ${plain(movement.text)} "
    fun has(names: List<String>) = names.any { " $it " in text }
    if (movement.cents > 0) {
        if (has(PAY)) return Category.INCOME
        if (has(listOf("JUROS"))) return Category.RETURNS
    }
    // A person can have the name of a shop.
    if (isTransfer(movement.text)) return null
    return WELL_KNOWN.firstOrNull { (_, names) -> has(names) }?.first
}

private fun list(names: String) = names.split(", ")

private val PAY = list("SALARIO, SALARIOS, VENCIMENTO, VENC, ORDENADO, REMUNERACAO, PENSAO, SUBSIDIO")

/** The first one that fits counts, so "UBER EATS" comes before "UBER". */
private val WELL_KNOWN = listOf(
    Category.CASH to list("LEVANTAMENTO, LEVANTAMENTOS"),
    Category.EATING_OUT to list(
        "UBER EATS, BOLT FOOD, GLOVO, MCDONALDS, BURGER KING, KFC, TELEPIZZA, STARBUCKS, H3, RESTAURANTE, PASTELARIA, PADARIA, CAFE, " +
            "CAFETARIA, SNACK BAR, PIZZARIA, CERVEJARIA, CHURRASQUEIRA, TASCA",
    ),
    Category.SUBSCRIPTIONS to list(
        "NETFLIX, SPOTIFY, DISNEY PLUS, DISNEYPLUS, HBO, HBO MAX, AMAZON PRIME, AMZN PRIME, PRIME VIDEO, YOUTUBE, YOUTUBEPREMIUM, GOOGLE ONE, " +
            "ICLOUD, APPLE COM BILL, OPENAI, CHATGPT, ANTHROPIC, CLAUDE AI, DAZN, SPORT TV, PATREON, AUDIBLE",
    ),
    Category.LEISURE to list("CINEMA, CINEMAS, TICKETLINE, BLUETICKET, STEAM, STEAMGAMES, PLAYSTATION, NINTENDO, GINASIO, FITNESS, HOLMES PLACE, SOLINCA, TEATRO, MUSEU"),
    Category.GROCERIES to list(
        "CONTINENTE, PINGO DOCE, LIDL, ALDI, AUCHAN, MERCADONA, INTERMARCHE, MINIPRECO, MEU SUPER, AMANHECER, COVIRAN, SPAR, FROIZ, CELEIRO, " +
            "SUPERMERCADO, SUPERMERCADOS, MINIMERCADO, TALHO",
    ),
    Category.BILLS to list(
        "EDP, ENDESA, IBERDROLA, GOLDENERGY, GALP POWER, MEO, NOS, VODAFONE, NOWO, DIGI, EPAL, SMAS, SIMAS, INDAQUA, AGUAS DE, CONDOMINIO, RENDA, " +
            "SEGURO, SEGUROS, FIDELIDADE, TRANQUILIDADE, AGEAS, ALLIANZ, COMISSAO, COMISSOES, IMPOSTO DO SELO, IMPOSTO SELO, IMP SELO, " +
            "MANUTENCAO DE CONTA, CONTA PACOTE, CONTA CAIXA, ANUIDADE, PRESTACAO, CREDITO HABITACAO, JUROS",
    ),
    Category.TRANSPORT to list(
        "GALP, REPSOL, BP, PRIO, CEPSA, MOEVE, UBER, BOLT, CP, COMBOIOS, METROPOLITANO, METRO, CARRIS, NAVEGANTE, FERTAGUS, TRANSTEJO, VIA VERDE, " +
            "BRISA, EMEL, TELPARK, TAXI",
    ),
    Category.HEALTH to list("FARMACIA, WELLS, HOSPITAL, CUF, LUSIADAS, CLINICA, DENTISTA, MULTIOPTICAS, GERMANO DE SOUSA, JOAQUIM CHAVES"),
    Category.TRAVEL to list("RYANAIR, TAP AIR, EASYJET, BOOKING, BOOKING COM, AIRBNB, HOTEL, HOSTEL, FLIXBUS, REDE EXPRESSOS"),
    Category.SHOPPING to list(
        "WORTEN, FNAC, IKEA, LEROY MERLIN, AMAZON, AMZN, ZARA, PRIMARK, DECATHLON, H&M, C&A, EL CORTE INGLES, RADIO POPULAR, MEDIA MARKT, " +
            "ALIEXPRESS, TEMU, SHEIN, VINTED, BERTRAND",
    ),
)
