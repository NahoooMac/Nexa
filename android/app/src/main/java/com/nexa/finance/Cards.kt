package com.nexa.finance

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.util.Locale

private val WALLETS = setOf("telebirr", "cbe_birr", "amole", "mpesa", "hellocash", "michu", "ebirr")
private fun lerp(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t, 1f)

/** "ETB 367,289" with ".00" smaller and dimmer, like the reference design. */
@Composable internal fun MoneyText(centimes: Long, size: TextUnit, color: Color, hidden: Boolean, weight: FontWeight = FontWeight.Bold, prefix: String = "ETB ") {
    if (hidden) { Text("${prefix}••••", fontSize = size, color = color, fontWeight = weight); return }
    val v = BigDecimal.valueOf(kotlin.math.abs(centimes), 2)
    val whole = String.format(Locale.US, "%,d", v.toBigInteger())
    val dec = String.format(Locale.US, "%.2f", v).substringAfter('.')
    Text(buildAnnotatedString {
        if (centimes < 0) append("−")
        withStyle(SpanStyle(fontSize = size * 0.55f, color = color.copy(alpha = .75f))) { append(prefix) }
        append(whole)
        withStyle(SpanStyle(fontSize = size * 0.62f, color = color.copy(alpha = .45f), fontWeight = FontWeight.Medium)) { append(".$dec") }
    }, fontSize = size, color = color, fontWeight = weight, maxLines = 1)
}

/** A bank account shown as a payment card in the bank's own colour, with its logo. */
@Composable internal fun BankCard(account: Account, balance: Long, lastActivity: Long?, hidden: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    val context = LocalContext.current
    val brand = remember(account.name) { BankColors.forAccount(account.name) }
    val key = remember(account.name) { bankLogoKey(account.name) }
    val logo = remember(key) { if (key == null) 0 else context.resources.getIdentifier("bank_$key", "drawable", context.packageName) }
    val text = if (brand.luminance() > 0.38f) Color(0xFF111111) else Color.White
    val digits = Regex("\\((\\d{3,4})\\)").find(account.name)?.groupValues?.get(1)
    val name = account.name.substringBefore(" (").trim()
    Box(modifier.width(300.dp).height(182.dp).clip(RoundedCornerShape(26.dp))
        .background(Brush.linearGradient(listOf(lerp(brand, Color.White, .12f), brand, lerp(brand, Color.Black, .28f))))
        .clickable(onClick = onClick)) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(Color.White.copy(alpha = .10f), radius = size.height * 0.9f, center = Offset(size.width * 1.05f, size.height * 1.15f))
            drawCircle(Color.White.copy(alpha = .07f), radius = size.height * 0.62f, center = Offset(size.width * 0.98f, size.height * 1.12f), style = Stroke(2.dp.toPx()))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(Color.White), contentAlignment = Alignment.Center) {
                    if (logo != 0) Image(painterResource(logo), name, Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
                    else Text(initials(name), color = brand, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
                Text("  $name", color = text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Icon(Icons.Default.Contactless, null, tint = text.copy(alpha = .8f), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // EMV-style chip
                Canvas(Modifier.size(width = 34.dp, height = 26.dp)) {
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xFFF3D27A), Color(0xFFC9A23F))), cornerRadius = CornerRadius(5.dp.toPx()))
                    val s = Stroke(1.dp.toPx()); val c = Color(0x66000000)
                    drawLine(c, Offset(0f, size.height / 3), Offset(size.width, size.height / 3), 1.dp.toPx())
                    drawLine(c, Offset(0f, size.height * 2 / 3), Offset(size.width, size.height * 2 / 3), 1.dp.toPx())
                    drawRoundRect(c, Offset(size.width * .32f, size.height * .2f), Size(size.width * .36f, size.height * .6f), CornerRadius(3.dp.toPx()), style = s)
                }
                Text(if (digits != null) "   ****  ****  ****  $digits" else "   " + if (key in WALLETS) "Mobile wallet" else "Account",
                    color = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Balance", color = text.copy(alpha = .75f), fontSize = 11.sp)
                    MoneyText(balance, 22.sp, text, hidden)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (key in WALLETS) "WALLET" else "DEBIT", color = text.copy(alpha = .75f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                    Text(lastActivity?.let { gFmt(localDate(it), "MM/yy") } ?: "--/--", color = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** The white rounded sheet that holds "Latest transactions" on Home. */
@Composable internal fun LightSheet(title: String, action: String?, onAction: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 22.dp, bottomEnd = 22.dp)).background(Color.White).padding(horizontal = 18.dp, vertical = 10.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(4.dp).clip(CircleShape).background(Color(0xFFDADADA)))
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color(0xFF111111), modifier = Modifier.weight(1f))
            if (action != null) Text(action, color = Color(0xFF6B6B6B), fontSize = 13.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(6.dp))
        }
        content()
    }
}

/** A transaction row for the white sheet: logo tile, title, "Category • Date", signed amount. */
@Composable internal fun LightTxRow(r: Record, hidden: Boolean, onClick: () -> Unit) {
    val dark = Color(0xFF111111)
    val incoming = r.kind == "INCOME" || r.kind == "LOAN"
    val title = when { r.kind == "REVIEW" -> "Needs review"; r.kind == "TRANSFER" -> "Own transfer"; r.category != "Other" -> r.category; incoming -> "Money received"; else -> "Money sent" }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFFF2F2F2)), contentAlignment = Alignment.Center) { Avatar(r.account, palette[0], 30) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = dark, maxLines = 1)
            Text("${r.account.substringBefore(" (")} • ${gFmt(localDate(r.date), "MMM d")}", color = Color(0xFF8A8A8A), fontSize = 12.sp, maxLines = 1)
        }
        if (r.kind == "REVIEW") Text("Review", color = Color(0xFFB7791F), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        else Text((if (incoming) "+ " else if (r.kind == "TRANSFER") "" else "− ") + etb(r.amount, hidden), fontWeight = FontWeight.Bold, fontSize = 14.sp,
            color = if (incoming) Color(0xFF1E9E55) else dark)
    }
}

/** Two smooth lines (money in / money out) per month; tap a month to select it. */
@Composable internal fun MonthLines(labels: List<String>, income: List<Long>, outcome: List<Long>, selected: Int, hidden: Boolean, onSelect: (Int) -> Unit) {
    val maxV = (income + outcome).maxOrNull()?.coerceAtLeast(1) ?: 1
    Column {
        Box(Modifier.fillMaxWidth().height(190.dp)) {
            Canvas(Modifier.fillMaxSize().pointerInput(labels.size) {
                detectTapGestures { p -> onSelect(((p.x / size.width) * labels.size).toInt().coerceIn(0, labels.size - 1)) }
            }) {
                val n = labels.size
                val step = size.width / n
                fun x(i: Int) = step * (i + 0.5f)
                fun y(v: Long) = size.height * 0.90f - (v.toFloat() / maxV) * size.height * 0.62f
                // selected month band
                drawRoundRect(Brush.verticalGradient(listOf(lime.copy(alpha = .0f), lime.copy(alpha = .22f))), Offset(x(selected) - step * 0.32f, 0f),
                    Size(step * 0.64f, size.height), CornerRadius(14.dp.toPx()))
                fun path(vals: List<Long>): Path = Path().apply {
                    moveTo(0f, y(vals.first()))
                    lineTo(x(0), y(vals[0]))
                    for (i in 1 until n) {
                        val cx = (x(i - 1) + x(i)) / 2
                        cubicTo(cx, y(vals[i - 1]), cx, y(vals[i]), x(i), y(vals[i]))
                    }
                    lineTo(size.width, y(vals.last()))
                }
                listOf(outcome to lavender, income to lime).forEach { (vals, c) ->
                    val p = path(vals)
                    val fill = Path().apply { addPath(p); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                    drawPath(fill, Brush.verticalGradient(listOf(c.copy(alpha = .18f), Color.Transparent)))
                    drawPath(p, c, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                }
                drawCircle(Color.White, 7.dp.toPx(), Offset(x(selected), y(income[selected])))
                drawCircle(lime, 4.dp.toPx(), Offset(x(selected), y(income[selected])))
            }
            // value bubble above the selected point
            val frac = (selected + 0.5f) / labels.size
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val bw = 112.dp
                    Box(Modifier.offset(x = (maxWidth * frac - bw / 2).coerceIn(0.dp, maxWidth - bw)).width(bw).clip(RoundedCornerShape(12.dp)).background(lime).padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center) {
                        Text(if (hidden) "ETB ••••" else etb(income[selected]).substringBefore('.'), color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, l ->
                Text(l, Modifier.weight(1f).clickable { onSelect(i) }, color = if (i == selected) lime else muted, fontSize = 12.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}
