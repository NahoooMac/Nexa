package com.nexa.finance

import androidx.compose.ui.graphics.Color

// ---------- Design tokens (Nexa web palette) ----------
internal val violet = Color(0xFF7C3AED)
internal val green = Color(0xFF10B981)   // money in / positive
internal val deep = violet               // primary actions, selected states
internal val bg = Color(0xFF050014)
internal val card = Color(0xFF0F0A29)
internal val raised = Color(0xFF1A153A)
internal val ink = Color(0xFFF1F5F9)
internal val muted = Color(0xFF94A3B8)
internal val line = Color(0x14FFFFFF)
internal val mint = Color(0x2610B981)
internal val peach = Color(0x26F43F5E)
internal val sand = Color(0x26F59E0B)
internal val lilac = Color(0x266366F1)
internal val coral = Color(0xFFF43F5E)   // money out
internal val indigo = Color(0xFF818CF8)
internal val amber = Color(0xFFF59E0B)
internal val palette = listOf(Color(0xFF8B5CF6), amber, Color(0xFF6366F1), Color(0xFFEC4899), Color(0xFF22D3EE), green)

// Names used by BankLogo.kt
internal val NexaSurface = card
internal val NexaSurface2 = raised
internal val NexaAccent = Color(0xFFA78BFA)
