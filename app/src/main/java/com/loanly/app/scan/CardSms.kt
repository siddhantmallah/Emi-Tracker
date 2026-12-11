package com.loanly.app.scan

import com.loanly.app.data.CardNetwork
import java.time.LocalDate

/** Card details a bank message gives away: which card, its limits, and what the statement says. */
data class CardFacts(
    val last4: String?,
    /** True when the message is plainly about a credit card (not a debit card). */
    val credit: Boolean,
    val network: CardNetwork?,
    /** A card name from [CardCatalog], like "Regalia" or "Amazon Pay". */
    val cardName: String?,
    val availableLimit: Double?,
    val creditLimit: Double?,
    val totalDue: Double?,
    val minDue: Double?,
    val statementDate: LocalDate?,
)

/**
 * Reads card details from the text of a bank message. Separate from [MessageParser] so messages
 * stored before cards existed can be read again without being stored again.
 */
object CardSms {
    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)

    private const val AMT = """(?:rs\.?|inr|₹)\s*:?\s*(\d[\d,]*(?:\.\d{1,2})?)"""
    private val CARD_WORD = rx("""\bcard\b""")
    /** "ending 4821", "XX4821", "no. xx4821", "4xxx xxxx xxxx 1093", "Card 4821". */
    private val TAIL_MARKED = rx("""(?:ending(?: with)?|no\.?|number|a/c|account|[x*•]{2,})\s*[:\-]?\s*(?:[x*•\d]{4}[\s-]?){0,3}?[x*•]*\s*(\d{4})\b(?![/:-]\d)""")
    private val TAIL_PLAIN = rx("""^\s*(\d{4})\b(?![/:.,-]\d)""")
    private val DEBIT_CARD = rx("""debit ?card|\batm card\b""")
    private val CREDIT_HINT = rx("""credit ?card|avl\.? ?(?:lmt|limit)|available (?:credit )?limit|credit limit|\bstatement\b|min(?:imum)?\.? (?:amount |amt\.? )?due""")
    private val AVAILABLE = rx("""(?:avl|available|avail)\.?\s*(?:credit\s*)?(?:lmt|limit|cr\.? ?lmt)\.?\s*(?:is|of|:)?\s*$AMT""")
    private val LIMIT = rx("""(?:total |your )?credit limit\s*(?:is|of|:)?\s*$AMT""")
    private val TOTAL_DUE = rx("""(?:total|tot\.?)\s*(?:amount |amt\.? )?(?:due|outstanding|payable)\s*(?:is|of|:)?\s*$AMT""")
    private val MIN_DUE = rx("""min(?:imum)?\.?\s*(?:amount |amt\.? )?(?:due|payable)\s*(?:is|of|:)?\s*$AMT""")
    private val STATEMENT_DATE = rx("""statement (?:date|dated|generated on|for|as on|of)\s*:?\s*""")

    private val NETWORKS = listOf(
        CardNetwork.AMEX to rx("""\bamex\b|american express"""),
        CardNetwork.RUPAY to rx("""\brupay\b"""),
        CardNetwork.DINERS to rx("""\bdiners\b"""),
        CardNetwork.MASTERCARD to rx("""master ?card"""),
        CardNetwork.VISA to rx("""\bvisa\b"""),
    )

    fun read(body: String, received: LocalDate): CardFacts {
        val text = body.replace(Regex("""\s+"""), " ")
        val tail = tail(text)
        return CardFacts(
            last4 = tail,
            credit = !DEBIT_CARD.containsMatchIn(text) && CREDIT_HINT.containsMatchIn(text),
            network = NETWORKS.firstOrNull { it.second.containsMatchIn(text) }?.first,
            cardName = CardCatalog.nameIn(text),
            availableLimit = amount(AVAILABLE, text),
            creditLimit = amount(LIMIT, text),
            totalDue = amount(TOTAL_DUE, text),
            minDue = minDue(text),
            statementDate = STATEMENT_DATE.find(text)?.let { m ->
                MessageParser.dates(text.substring(m.range.last + 1).take(24), received).firstOrNull()
            },
        )
    }

    fun minDue(text: String): Double? = amount(MIN_DUE, text)

    /** The last four digits of the card, looked for just after the word "card". */
    fun tail(text: String): String? {
        for (m in CARD_WORD.findAll(text)) {
            val window = text.substring(m.range.last + 1).take(48)
            TAIL_MARKED.find(window)?.let { return it.groupValues[1] }
            TAIL_PLAIN.find(window)?.let { return it.groupValues[1] }
        }
        // "A/c XX4821" in a card issuer's message, with the word "card" elsewhere.
        return if (CARD_WORD.containsMatchIn(text)) rx("""\b[x*•]{2,}\s*(\d{4})\b""").find(text)?.groupValues?.get(1) else null
    }

    private fun amount(r: Regex, text: String): Double? =
        r.find(text)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.takeIf { it > 0 }
}

/** A well-known card, so detected and entered cards get their usual look. */
data class CardModel(
    val issuer: String,
    val name: String,
    /** Words that give the card away in an SMS or a typed name. */
    val aliases: List<String>,
    val design: String,
    val network: CardNetwork? = null,
)

/** Popular Indian credit cards by issuer. The designs are Budgee's own, coloured after each card. */
object CardCatalog {
    val models: List<CardModel> = listOf(
        CardModel("HDFC Bank", "Infinia", listOf("infinia"), "obsidian"),
        CardModel("HDFC Bank", "Diners Club Black", listOf("diners club black", "dcb metal"), "obsidian", CardNetwork.DINERS),
        CardModel("HDFC Bank", "Regalia Gold", listOf("regalia gold"), "champagne"),
        CardModel("HDFC Bank", "Regalia", listOf("regalia"), "graphite"),
        CardModel("HDFC Bank", "Millennia", listOf("millennia", "millenia"), "aurora"),
        CardModel("HDFC Bank", "MoneyBack+", listOf("moneyback"), "hdfc"),
        CardModel("HDFC Bank", "Swiggy", listOf("swiggy hdfc", "hdfc swiggy", "swiggy credit card"), "tangerine"),
        CardModel("HDFC Bank", "Tata Neu", listOf("tata neu", "neu card"), "violet"),
        CardModel("HDFC Bank", "IndianOil", listOf("indianoil hdfc", "indian oil hdfc"), "hdfc"),
        CardModel("ICICI Bank", "Amazon Pay", listOf("amazon pay icici", "amazon pay credit card", "amazonpay"), "obsidian"),
        CardModel("ICICI Bank", "Sapphiro", listOf("sapphiro"), "sapphire"),
        CardModel("ICICI Bank", "Rubyx", listOf("rubyx"), "ruby"),
        CardModel("ICICI Bank", "Coral", listOf("coral"), "coral"),
        CardModel("ICICI Bank", "Emeralde", listOf("emeralde"), "emerald"),
        CardModel("ICICI Bank", "MakeMyTrip", listOf("makemytrip icici", "mmt icici"), "ocean"),
        CardModel("Axis Bank", "Flipkart", listOf("flipkart axis", "axis flipkart", "flipkart credit card"), "ocean"),
        CardModel("Axis Bank", "Magnus", listOf("magnus"), "burgundy"),
        CardModel("Axis Bank", "Atlas", listOf("atlas"), "midnight"),
        CardModel("Axis Bank", "Ace", listOf("axis ace", "ace credit card"), "graphite"),
        CardModel("Axis Bank", "Neo", listOf("axis neo", "neo credit card"), "axis"),
        CardModel("Axis Bank", "Airtel", listOf("airtel axis", "axis airtel"), "ruby"),
        CardModel("State Bank of India", "SimplyCLICK", listOf("simplyclick", "simply click"), "ocean"),
        CardModel("State Bank of India", "SimplySAVE", listOf("simplysave", "simply save"), "sbi"),
        CardModel("State Bank of India", "Cashback", listOf("sbi cashback", "cashback sbi card"), "midnight"),
        CardModel("State Bank of India", "ELITE", listOf("sbi card elite", "elite credit card"), "champagne"),
        CardModel("State Bank of India", "PRIME", listOf("sbi card prime", "prime credit card"), "graphite"),
        CardModel("State Bank of India", "BPCL", listOf("bpcl"), "sbi"),
        CardModel("State Bank of India", "IRCTC", listOf("irctc sbi", "irctc credit card"), "ocean"),
        CardModel("Kotak Mahindra Bank", "811 Dream Different", listOf("dream different", "811 credit card"), "kotak"),
        CardModel("Kotak Mahindra Bank", "Zen Signature", listOf("zen signature"), "obsidian"),
        CardModel("IDFC First Bank", "Wealth", listOf("first wealth", "idfc wealth"), "obsidian"),
        CardModel("IDFC First Bank", "Select", listOf("first select", "idfc select"), "burgundy"),
        CardModel("IDFC First Bank", "Millennia", listOf("first millennia", "idfc millennia"), "idfc"),
        CardModel("AU Small Finance Bank", "LIT", listOf("au lit", "lit credit card"), "violet"),
        CardModel("AU Small Finance Bank", "Zenith", listOf("zenith"), "obsidian"),
        CardModel("IndusInd Bank", "Legend", listOf("legend credit card", "indusind legend"), "champagne"),
        CardModel("Standard Chartered", "Smart", listOf("smart credit card"), "emerald"),
        CardModel("American Express", "Platinum Travel", listOf("platinum travel"), "platinum"),
        CardModel("American Express", "MRCC", listOf("membership rewards"), "amex"),
        CardModel("American Express", "SmartEarn", listOf("smartearn", "smart earn"), "amex"),
        CardModel("Federal Bank", "Scapia", listOf("scapia"), "aurora"),
        CardModel("RBL Bank", "Shoprite", listOf("shoprite"), "rbl"),
        CardModel("Yes Bank", "Kiwi", listOf("kiwi"), "lime"),
        CardModel("Yes Bank", "Marquee", listOf("marquee"), "obsidian"),
        CardModel("OneCard", "OneCard", listOf("onecard", "one card"), "obsidian"),
    )

    private val byAlias = models.flatMap { m -> m.aliases.map { it to m } }.sortedByDescending { it.first.length }

    fun find(text: String): CardModel? {
        val t = text.lowercase()
        return byAlias.firstOrNull { (alias, _) -> Regex("""\b${Regex.escape(alias)}\b""").containsMatchIn(t) }?.second
    }

    fun nameIn(text: String): String? = find(text)?.name

    /** Card names to suggest for an issuer while the user types. */
    fun namesFor(issuer: String): List<String> =
        models.filter { it.issuer.equals(issuer, true) || issuer.contains(it.issuer.substringBefore(' '), true) }.map { it.name }
}
