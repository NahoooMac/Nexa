package com.nexa.finance

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** "dark", "light" or "system"; chosen in Settings → Appearance. */
internal var themeMode by mutableStateOf("dark")
/** Resolved each frame from [themeMode] and the phone's setting. */
internal var isDark by mutableStateOf(true)

private fun pick(dark: Long, light: Long) = Color(if (isDark) dark else light)

// ---------- Design tokens: black/white + lime + lavender ----------
internal val lime = Color(0xFFC5F26B)                     // primary accent (fills)
internal val lavender = Color(0xFFB8B4FA)                 // secondary accent
internal val onLime = Color(0xFF111111)                   // text/icons on lime
internal val limeText get() = pick(0xFFC5F26B, 0xFF4D7C0F) // accent used as text on the page background
internal val violet get() = lime
internal val green get() = limeText                        // money in / positive
internal val deep get() = lime
internal val bg get() = pick(0xFF0A0A0A, 0xFFF4F4F1)
internal val card get() = pick(0xFF161616, 0xFFFFFFFF)
internal val raised get() = pick(0xFF222222, 0xFFECECE8)
internal val ink get() = pick(0xFFFFFFFF, 0xFF111111)
internal val muted get() = pick(0xFF8E8E93, 0xFF6B6B6B)
internal val line get() = pick(0x14FFFFFF, 0x14000000)
internal val mint = Color(0x26C5F26B)
internal val peach = Color(0x26F87171)
internal val sand = Color(0x26FBBF24)
internal val lilac = Color(0x26B8B4FA)
internal val coral get() = pick(0xFFF87171, 0xFFDC2626)
internal val indigo get() = pick(0xFFB8B4FA, 0xFF5B55B0)
internal val amber get() = pick(0xFFFBBF24, 0xFFB45309)
internal val palette get() = listOf(lime, lavender, Color(0xFFFBBF24), Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFF34D399))

// Names used by BankLogo.kt
internal val NexaSurface get() = card
internal val NexaSurface2 get() = raised
internal val NexaAccent get() = limeText
