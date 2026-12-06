package com.nexa.finance

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Offline bank brand assets. Never download bank logos from the device at runtime.
internal val bankLogoKeys = mapOf(
    "CBE" to "cbe", "Development Bank of Ethiopia" to "development_bank",
    "Awash Bank" to "awash", "Dashen Bank" to "dashen", "Wegagen Bank" to "wegagen",
    "Hibret Bank" to "hibret", "Nib International Bank" to "nib",
    "Bank of Abyssinia" to "abyssinia", "Zemen Bank" to "zemen", "Anbesa Bank" to "anbesa",
    "Cooperative Bank of Oromia" to "cooperative", "Oromia Bank" to "oromia",
    "Bunna Bank" to "bunna", "Berhan Bank" to "berhan", "Abay Bank" to "abay",
    "Addis Bank" to "addis", "Enat Bank" to "enat", "Global Bank Ethiopia" to "global",
    "ZamZam Bank" to "zamzam", "Shabelle Bank" to "shabelle", "Goh Betoch Bank" to "goh",
    "Hijra Bank" to "hijra", "Ahadu Bank" to "ahadu", "Siinqee Bank" to "siinqee",
    "Tsedey Bank" to "tsedey", "Tsehay Bank" to "tsehay", "Amhara Bank" to "amhara",
    "Gadaa Bank" to "gadaa", "Omo Bank" to "omo", "Sidama Bank" to "sidama",
    "Rammis Bank" to "rammis", "Siket Bank" to "siket",
    "telebirr" to "telebirr", "CBE Birr" to "cbe_birr", "Amole" to "amole",
    "M-PESA" to "mpesa", "HelloCash" to "hellocash", "Michu" to "michu", "E-Birr" to "ebirr"
)

internal fun bankLogoKey(account: String): String? {
    val base = account.substringBefore(" (").trim()
    return bankLogoKeys[BankDirectory.find(base)?.name ?: base]
}

@Composable internal fun BankLogo(account: String, size: Dp = 44.dp) {
    val context = LocalContext.current
    val base = account.substringBefore(" (").trim()
    val key = bankLogoKey(base)
    val id = remember(key, context) {
        if(key == null) 0 else context.resources.getIdentifier("bank_$key", "drawable", context.packageName)
    }
    val initials = base.split(Regex("\\s+")).filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "?" }
    Box(Modifier.size(size).clip(RoundedCornerShape(size*0.24f))
        .background(if(id!=0) Color.White else NexaSurface2),contentAlignment=Alignment.Center) {
        if(id!=0) Image(painterResource(id), "$base brand", Modifier.size(size).padding(size*0.10f),contentScale=ContentScale.Fit)
        else Text(initials,color=NexaAccent,fontSize=(size.value*0.30f).sp,fontWeight=FontWeight.Bold)
    }
}
