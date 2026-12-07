package com.nexa.finance

import androidx.compose.ui.graphics.Color

/** Card colours per institution, taken from each bank's logo (see BRAND-ASSETS.md for logo sources). */
internal object BankColors {
    private val byKey: Map<String, Long> = mapOf(
        "abay" to 0xFF0C3C6C,
        "abyssinia" to 0xFFFCB40C,
        "addis" to 0xFF0C84E4,
        "ahadu" to 0xFFB40C3C,
        "amhara" to 0xFF0C549C,
        "amole" to 0xFF0C549C,
        "anbesa" to 0xFF2B2B2B,
        "awash" to 0xFFFC9C3C,
        "berhan" to 0xFFE4B40C,
        "bunna" to 0xFF540C24,
        "cbe" to 0xFF6B2C91,
        "cbe_birr" to 0xFF842484,
        "cooperative" to 0xFF0C9CE4,
        "dashen" to 0xFF243C6C,
        "development_bank" to 0xFF0C9C3C,
        "ebirr" to 0xFF249C54,
        "enat" to 0xFFC8102E,
        "gadaa" to 0xFFCC2424,
        "global" to 0xFFE4B424,
        "goh" to 0xFF3C3C9C,
        "hellocash" to 0xFFFC8424,
        "hibret" to 0xFF0CB4B4,
        "hijra" to 0xFF0C6CFC,
        "michu" to 0xFF0CB4FC,
        "mpesa" to 0xFF24B454,
        "nib" to 0xFFFCB40C,
        "omo" to 0xFF0CB4E4,
        "oromia" to 0xFF9CCC0C,
        "rammis" to 0xFF0C3C84,
        "shabelle" to 0xFF246C9C,
        "sidama" to 0xFF249C24,
        "siinqee" to 0xFFFC9C24,
        "siket" to 0xFFB4CC3C,
        "telebirr" to 0xFF0C6CB4,
        "tsedey" to 0xFF24B4B4,
        "tsehay" to 0xFFFCCC0C,
        "wegagen" to 0xFFFC6C24,
        "zamzam" to 0xFF0C8484,
        "zemen" to 0xFFFC0C0C
    )
    private val fallback = listOf(0xFF7C6CF2, 0xFF2F9E8F, 0xFFE07A3F, 0xFF3D7BD9)

    fun forAccount(account: String): Color {
        val key = bankLogoKey(account)
        return Color(key?.let { byKey[it] } ?: fallback[Math.floorMod(account.hashCode(), fallback.size)])
    }
}
