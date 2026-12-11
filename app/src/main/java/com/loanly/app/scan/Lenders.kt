package com.loanly.app.scan

import com.loanly.app.data.ExpenseCategory

/** Indian banks and NBFCs, recognised from DLT sender IDs (AD-HDFCBK) and message text. */
object Lenders {
    private class Lender(val name: String, val keywords: List<String>) {
        val senderKeys = keywords.map { it.replace(" ", "").lowercase() }
        val wordRegex = Regex(keywords.joinToString("|", prefix = """\b(?:""", postfix = """)\b""") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    }

    private val ALL = listOf(
        Lender("HDFC", listOf("hdfc", "hdfcbk", "hdfcln")),
        Lender("ICICI", listOf("icici", "icicib", "icicit")),
        Lender("SBI", listOf("sbi", "state bank", "sbiinb", "sbicrd", "sbmsms", "sbipsg")),
        Lender("Axis", listOf("axis", "axisbk")),
        Lender("Kotak", listOf("kotak", "kotakb")),
        Lender("Bajaj Finance", listOf("bajaj finance", "bajaj finserv", "bajaj", "bajajf", "bajfin", "bflnxt")),
        Lender("SMFG India Credit", listOf("smfg", "sumitomo", "fullerton", "smicop", "smicor", "smico")),
        Lender("MoneyTap", listOf("moneytap", "mnytap", "freo", "freoin")),
        Lender("InCred", listOf("incred")),
        Lender("Tata Capital", listOf("tata capital", "tatacp", "tataca")),
        Lender("IDFC First", listOf("idfc", "idfcfb")),
        Lender("Yes Bank", listOf("yes bank", "yesbnk", "yesbk")),
        Lender("IndusInd", listOf("indusind", "indusb")),
        Lender("PNB", listOf("pnb", "punjab national", "pnbsms")),
        Lender("Bank of Baroda", listOf("bank of baroda", "bobtxn", "bobsms", "barodm")),
        Lender("Canara", listOf("canara", "canbnk")),
        Lender("Union Bank", listOf("union bank", "unionb", "ubiotp")),
        Lender("Bank of India", listOf("bank of india", "boiind")),
        Lender("LIC Housing", listOf("lic housing", "lichfl")),
        Lender("Home Credit", listOf("home credit", "homecr")),
        Lender("Mahindra Finance", listOf("mahindra finance", "mmfsl", "mahfin")),
        Lender("Aditya Birla", listOf("aditya birla", "abfl", "abcapl")),
        Lender("L&T Finance", listOf("l&t finance", "ltfs", "ltfin")),
        Lender("Muthoot", listOf("muthoot", "mutfin")),
        Lender("Manappuram", listOf("manappuram", "manapm")),
        Lender("Hero FinCorp", listOf("hero fincorp", "herofc", "herofn")),
        Lender("Cholamandalam", listOf("cholamandalam", "chola", "cholam")),
        Lender("Shriram", listOf("shriram", "srtrns")),
        Lender("Piramal", listOf("piramal", "pirfin")),
        Lender("Poonawalla", listOf("poonawalla", "poonaw")),
        Lender("IIFL", listOf("iifl", "iiflfn")),
        Lender("Navi", listOf("navi", "naviln")),
        Lender("KreditBee", listOf("kreditbee", "krbee")),
        Lender("MoneyView", listOf("moneyview", "mnyviw")),
        Lender("Fibe", listOf("fibe", "earlysalary")),
        Lender("RBL", listOf("rbl", "rblbnk")),
        Lender("AU Bank", listOf("au bank", "au small", "aubank")),
        Lender("Federal Bank", listOf("federal bank", "fedbnk")),
        Lender("HSBC", listOf("hsbc", "hsbcin")),
        Lender("Citi", listOf("citi", "citibank")),
        Lender("Standard Chartered", listOf("standard chartered", "scbank", "stanc")),
        Lender("American Express", listOf("amex", "american express")),
        Lender("OneCard", listOf("onecard", "onecrd")),
        Lender("DMI Finance", listOf("dmi finance", "dmifin")),
    )
    private val BY_NAME = ALL.associateBy { it.name }

    /** SMS sender ID ("VM-HDFCBK-S") or email display name ("Bajaj Finance Ltd") → lender. */
    fun fromSender(sender: String): String? {
        val trimmed = sender.trim()
        // Display names ("Airtel Xstream Fiber") are matched as words, never as substrings.
        if (trimmed.contains(' ')) return fromText(trimmed)
        val code = trimmed.lowercase()
            .replace(Regex("""^[a-z0-9]{2}-"""), "")
            .replace(Regex("""-[a-z]$"""), "")
        if (code.isEmpty() || code.count { it.isDigit() } > 4) return null
        return ALL.firstOrNull { l -> l.senderKeys.any { code.startsWith(it) } }?.name ?: fromText(trimmed)
    }

    fun fromText(text: String): String? = ALL.firstOrNull { it.wordRegex.containsMatchIn(text) }?.name

    private val FULL = mapOf(
        "HDFC" to "HDFC Bank", "ICICI" to "ICICI Bank", "SBI" to "SBI Card", "Axis" to "Axis Bank", "Kotak" to "Kotak Bank",
        "IDFC First" to "IDFC First Bank", "IndusInd" to "IndusInd Bank", "RBL" to "RBL Bank", "Canara" to "Canara Bank",
        "Citi" to "Citibank",
    )

    /** The bank's usual name for a short lender name or sender: "HDFC" → "HDFC Bank". */
    fun displayName(name: String): String {
        val key = (if (name.contains(' ')) fromText(name) else fromSender(name)) ?: return name
        return if (name.contains(" ") && name.length > key.length && name.contains(key, ignoreCase = true)) name else FULL[key] ?: key
    }

    /** Does a loan's lender / name text refer to [lender]? */
    fun matches(lender: String, loanText: String): Boolean {
        val l = BY_NAME[lender] ?: return loanText.contains(lender, ignoreCase = true)
        return loanText.contains(l.name, ignoreCase = true) || l.wordRegex.containsMatchIn(loanText)
    }
}

/** Pulls the payee out of a debit message and maps it to a spending category. */
object Merchants {
    private fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    private const val STOP = """(?=\s+(?:on|via|ref|upi|txn|avl|using|for|from|is|has|dated|bal|with|in|a/c|thru|through)\b|[,;:(]|\.\s|\.?$)"""

    private val PATTERNS = listOf(
        // "UPI/123/Netflix", "UPI/P2M/123/Netflix" and AU Bank's "UPI/DR/123/Netflix/YESB".
        rx("""(?:upi|imps|neft)/(?:(?:dr|cr|p2[am])/)*\d*/([a-z][a-z0-9 .&'-]{1,30}?)(?:/|$STOP)"""),
        rx("""\b(?:at|@)\s+([a-z0-9][a-z0-9 .&'*_-]{1,40}?)$STOP"""),
        rx("""\b(?:paid to|trf to|sent to|transferred to|towards|to)\s+(?:vpa\s+)?([a-z0-9][a-z0-9 .&'*@_-]{1,40}?)$STOP"""),
        rx("""\binfo[:\s]+([a-z0-9][a-z0-9 .&*_/-]{2,40}?)$STOP"""),
    )
    private val GENERIC = setOf(
        "your", "you", "the", "a", "an", "a/c", "ac", "account", "acct", "mobile", "beneficiary", "self", "card", "bank", "vpa",
        "report", "avoid", "pay", "us", "know",
    )
    private val REF = rx("""\.?\s*ref\b.*$""")
    private val NOISE = rx("""\b(?:pvt|private|ltd|limited|india|llp|inc)\b\.?""")

    fun extract(text: String): String? {
        for (p in PATTERNS) {
            for (m in p.findAll(text)) {
                val name = clean(m.groupValues[1]) ?: continue
                return name
            }
        }
        return null
    }

    private fun clean(raw: String): String? {
        var s = raw.substringBefore('@').replace(REF, "").replace('*', ' ').replace('_', ' ')
        s = s.replace(NOISE, " ").replace(Regex("""\d{4,}"""), " ").replace(Regex("""\s+"""), " ").trim(' ', '.', '-', '/')
        if (s.length < 2 || s.lowercase() in GENERIC || s.lowercase().split(' ').first() in GENERIC || s.count { it.isLetter() } < 2) return null
        return s.split(' ').joinToString(" ") { w -> w.lowercase().replaceFirstChar { it.uppercase() } }.take(32)
    }

    private val RULES: List<Pair<ExpenseCategory, Regex>> = listOf(
        ExpenseCategory.SUBSCRIPTIONS to "netflix|prime video|amazon prime|hotstar|disney|spotify|youtube premium|google one|google play|google (?:india )?di|google digital|icloud|apple\\.com|apple services|sonyliv|zee5|jiocinema|jiohotstar|audible|linkedin|chatgpt|openai|microsoft|adobe|canva|wynk|gaana",
        ExpenseCategory.INVESTMENT to "\\bsip\\b|mutual fund|zerodha|groww|upstox|kuvera|\\bnps\\b|\\bppf\\b|bse star|indian clearing|iccl|\\bcams\\b|kfintech|smallcase|recurring deposit",
        ExpenseCategory.INSURANCE to "insurance|policybazaar|\\blic\\b|hdfc life|icici pru|sbi life|max life|star health|care health|niva bupa|\\backo\\b|go digit|tata aig|bajaj allianz|premium",
        ExpenseCategory.MOBILE_INTERNET to "airtel|\\bjio\\b|vodafone|\\bvi\\b|bsnl|act fibernet|hathway|broadband|recharge|postpaid|prepaid|tata play|\\bdth\\b|excitel|fibernet",
        ExpenseCategory.UTILITIES to "electricity|bescom|msedcl|tneb|tata power|adani|bses|torrent power|water bill|\\bgas\\b|indane|hp gas|bharat gas|mahanagar gas|\\bigl\\b|bbps|power",
        ExpenseCategory.RENT to "\\brent\\b|nobroker|housing\\.com|society|maintenance|apartment|\\bpg\\b",
        ExpenseCategory.EDUCATION to "school|college|university|tuition|byju|unacademy|coursera|udemy|\\bfees?\\b|vedantu|physicswallah",
        ExpenseCategory.HEALTH to "pharmeasy|\\b1mg\\b|netmeds|apollo|medplus|hospital|clinic|diagnostic|\\blab\\b|practo|pharmacy|chemist|medical",
        ExpenseCategory.DINING to "swiggy|zomato|domino|mcdonald|\\bkfc\\b|pizza|cafe|restaurant|starbucks|eatsure|burger|haldiram|chaayos|food|biryani|bakery|kitchen|dhaba|\\bbar\\b|bistro|canteen|hotel",
        ExpenseCategory.GROCERIES to "bigbasket|blinkit|zepto|instamart|dmart|grofers|jiomart|more retail|reliance fresh|nature'?s basket|dunzo|spencer|grocery|kirana|supermarket|mart\\b",
        ExpenseCategory.TRAVEL to "irctc|makemytrip|goibibo|cleartrip|indigo|air india|vistara|akasa|spicejet|redbus|yatra|\\boyo\\b|airbnb|booking\\.com|agoda|ixigo",
        ExpenseCategory.TRANSPORT to "\\buber\\b|\\bola\\b|rapido|petrol|fuel|hpcl|bpcl|iocl|indian oil|\\bshell\\b|fastag|metro|parking|namma yatri",
        ExpenseCategory.ENTERTAINMENT to "bookmyshow|\\bpvr\\b|inox|cinepolis|district|insider|steam|playstation|xbox",
        ExpenseCategory.PERSONAL_CARE to "cult\\.?fit|\\bgym\\b|salon|urban company|nykaa|\\bspa\\b|lakme|fitness",
        ExpenseCategory.SHOPPING to "amazon|flipkart|myntra|ajio|meesho|tata cliq|croma|reliance digital|decathlon|ikea|lifestyle|shoppers stop|h&m|zara|westside|pantaloons|snapdeal|fashion|retail|apparel|footwear",
    ).map { (category, pattern) -> category to Regex(pattern, RegexOption.IGNORE_CASE) }

    fun categorize(merchant: String?, text: String): ExpenseCategory {
        merchant?.let { m -> RULES.firstOrNull { it.second.containsMatchIn(m) }?.let { return it.first } }
        return RULES.firstOrNull { it.second.containsMatchIn(text) }?.first ?: ExpenseCategory.OTHER
    }
}
