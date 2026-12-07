package com.nexa.finance

import androidx.compose.ui.graphics.Color

// ---------- Design tokens: black + lime + lavender ----------
internal val lime = Color(0xFFC5F26B)        // primary accent
internal val lavender = Color(0xFFB8B4FA)    // secondary accent (money out line, banners)
internal val onLime = Color(0xFF111111)      // text/icons on lime
internal val violet = lime                    // legacy name for the primary accent
internal val green = lime                     // money in / positive on dark backgrounds
internal val deep = lime                      // primary actions, selected states
internal val bg = Color(0xFF0A0A0A)
internal val card = Color(0xFF161616)
internal val raised = Color(0xFF222222)
internal val ink = Color(0xFFFFFFFF)
internal val muted = Color(0xFF8E8E93)
internal val line = Color(0x14FFFFFF)
internal val mint = Color(0x26C5F26B)
internal val peach = Color(0x26F87171)
internal val sand = Color(0x26FBBF24)
internal val lilac = Color(0x26B8B4FA)
internal val coral = Color(0xFFF87171)        // warnings, overdue
internal val indigo = lavender
internal val amber = Color(0xFFFBBF24)
internal val palette = listOf(lime, lavender, amber, Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFF34D399))

// Names used by BankLogo.kt
internal val NexaSurface = card
internal val NexaSurface2 = raised
internal val NexaAccent = lime
