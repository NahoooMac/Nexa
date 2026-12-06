package com.nexa.finance

import java.util.Locale

data class Bank(val name: String, val aliases: Set<String>)

// National Bank of Ethiopia's public directory, all 32 listed institutions (2026-12-04).
// Aliases are provisional display-name variants, not verified SMS sender IDs.
object BankDirectory {
    fun normalize(sender: String): String = sender.trim().lowercase(Locale.ROOT)
        .filter { it.isLetterOrDigit() || it == '+' }
    private fun bank(name: String, vararg aliases: String) = Bank(name, (aliases.toSet() + name).map(::normalize).toSet())
    val banks = listOf(
        bank("CBE", "Commercial Bank of Ethiopia", "Commercial Bank Ethiopia", "ComBankEth"),
        bank("Development Bank of Ethiopia", "DBE", "Development Bank"),
        bank("Awash Bank", "Awash", "Awash International Bank"),
        bank("Dashen Bank", "Dashen"),
        bank("Wegagen Bank", "Wegagen"),
        bank("Hibret Bank", "Hibret", "United Bank"),
        bank("Nib International Bank", "Nib Bank", "NIB", "Nib Int Bank"),
        bank("Bank of Abyssinia", "Abyssinia Bank", "BOA", "Abyssinia"),
        bank("Zemen Bank", "Zemen"),
        bank("Anbesa Bank", "Lion International Bank", "Lion Bank", "Anbesa"),
        bank("Cooperative Bank of Oromia", "Coopbank", "Coop Bank", "CBO"),
        bank("Oromia Bank", "Oromia International Bank", "OIB"),
        bank("Bunna Bank", "Bunna"),
        bank("Berhan Bank", "Berhan"),
        bank("Abay Bank", "Abay"),
        bank("Addis Bank", "Addis International Bank", "AdIB"),
        bank("Enat Bank", "Enat"),
        bank("Global Bank Ethiopia", "Global Bank", "Debub Global Bank"),
        bank("ZamZam Bank", "ZamZam"),
        bank("Shabelle Bank", "Shabelle"),
        bank("Goh Betoch Bank", "Goh Betoch", "Goh Bank"),
        bank("Hijra Bank", "Hijra"),
        bank("Ahadu Bank", "Ahadu"),
        bank("Siinqee Bank", "Siinqee", "Sinqee Bank", "Sinqee"),
        bank("Tsedey Bank", "Tsedey"),
        bank("Tsehay Bank", "Tsehay"),
        bank("Amhara Bank", "Amhara"),
        bank("Gadaa Bank", "Gadaa"),
        bank("Omo Bank", "Omo"),
        bank("Sidama Bank", "Sidama"),
        bank("Rammis Bank", "Rammis"),
        bank("Siket Bank", "Siket")
    )
    val wallets = listOf(
        bank("telebirr", "telebirr127", "127"),
        bank("CBE Birr", "CBEBirr"),
        bank("Amole", "Dashen Amole"),
        bank("M-PESA", "MPESA", "M PESA"),
        bank("HelloCash", "Hello Cash"),
        bank("Michu", "Coop Michu"),
        bank("E-Birr", "EBirr", "E Birr")
    )
    val all = banks + wallets
    fun find(sender: String): Bank? {
        val key = normalize(sender)
        return all.singleOrNull { key in it.aliases }
    }
}
