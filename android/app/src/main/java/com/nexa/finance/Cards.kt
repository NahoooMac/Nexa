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
import androidx.compose.material.icons.filled.NorthEast
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.SouthWest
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
                    Text(tr("Balance"), color = text.copy(alpha = .75f), fontSize = 11.sp)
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
    val who = r.counterparty?.substringBefore(" · ")
    val title = when { r.kind == "REVIEW" -> tr("Needs review"); r.kind == "TRANSFER" -> tr("Own transfer")
        who != null -> (if (incoming) tr("From %s") else tr("To %s")).format(who)
        r.category != "Other" -> tr(r.category); incoming -> tr("Money received"); else -> tr("Money sent") }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(CircleShape).background(Color(0xFFF2F2F2)), contentAlignment = Alignment.Center) { Avatar(r.account, palette[0], 30) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = dark, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text("${r.account.substringBefore(" (")} • ${gFmt(localDate(r.date), "MMM d")}", color = Color(0xFF8A8A8A), fontSize = 12.sp, maxLines = 1)
        }
        if (r.kind == "REVIEW") Text(tr("Review"), color = Color(0xFFB7791F), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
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
                Text(tr(l), Modifier.weight(1f).clickable { onSelect(i) }, color = if (i == selected) limeText else muted, fontSize = 12.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

/** A ticket outline: rounded corners plus a half-circle notch on each side at [notchY]. */
internal class TicketShape(private val notchY: androidx.compose.ui.unit.Dp, private val notch: androidx.compose.ui.unit.Dp = 14.dp, private val corner: androidx.compose.ui.unit.Dp = 26.dp) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline {
        val r = with(density) { notch.toPx() }; val y = with(density) { notchY.toPx() }; val c = with(density) { corner.toPx() }
        val base = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(c))) }
        val holes = Path().apply {
            addOval(androidx.compose.ui.geometry.Rect(Offset(0f, y), r)); addOval(androidx.compose.ui.geometry.Rect(Offset(size.width, y), r))
        }
        return androidx.compose.ui.graphics.Outline.Generic(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, base, holes))
    }
}

private data class TicketText(val headline: String, val sub: String, val status: String, val ok: Boolean, val who: String? = null)
private fun ticketText(r: Record, hidden: Boolean): TicketText {
    val amt = etb(r.amount, hidden); val acc = r.account.substringBefore(" (")
    val who = r.counterparty?.substringBefore(" · ")
    return when (r.kind) {
        // Sentences are templates (%s = amount, account or person) so they can be shown in Amharic too.
        "INCOME" -> TicketText(tr("You received %s").format(amt), tr("Money in to your %s account").format(acc), tr("Received"), true, who?.let { tr("from %s").format(it) })
        "EXPENSE" -> if (r.category == "Cash withdrawal") TicketText(tr("You withdrew %s in cash").format(amt), tr("Cash out from your %s account (ATM or branch)").format(acc), tr("Withdrawn"), true)
            else TicketText(tr("You sent %s").format(amt), tr("Money out from your %s account").format(acc) + if (r.category != "Other") " · ${tr(r.category)}" else "", tr("Sent"), true, who?.let { tr("to %s").format(it) })
        "TRANSFER" -> if (r.transferDirection == "IN") TicketText(tr("You moved in %s").format(amt), tr("From your other account to %s").format(acc), tr("Own transfer"), true)
                      else TicketText(tr("You moved out %s").format(amt), tr("From %s to your other account").format(acc), tr("Own transfer"), true)
        "LOAN" -> TicketText(tr("Loan received: %s").format(amt), tr("Paid into your %s account").format(acc), tr("Loan"), true)
        "REPAYMENT" -> TicketText(tr("You repaid %s").format(amt), tr("Loan repayment from %s").format(acc), tr("Repayment"), true)
        else -> TicketText(tr("Bank message to check"), tr("NEXA couldn't read the amount. Open the original SMS from %s and fill in the details.").format(acc), tr("Needs review"), false)
    }
}

@Composable private fun TicketRow(label: String, value: String, strong: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(tr(label), color = muted, fontSize = 13.sp, modifier = Modifier.weight(0.42f))
        Text(value, color = ink, fontSize = if (strong) 15.sp else 13.sp, fontWeight = if (strong) FontWeight.Bold else FontWeight.Medium,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.58f))
    }
}

/** Transaction details as a ticket: the movement written like a message on top, details below the perforation. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable internal fun TicketSheet(r: Record, hidden: Boolean, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, containerColor = bg, dragHandle = null) {
        Column(Modifier.padding(horizontal = 18.dp).padding(top = 14.dp, bottom = 26.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).width(44.dp).height(4.dp).clip(CircleShape).background(muted.copy(alpha = .4f)))
            Spacer(Modifier.height(14.dp))
            TicketBody(r, hidden)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = { confirm = true }, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp)) { Text(tr("Delete"), color = coral) }
                androidx.compose.material3.Button(onClick = onEdit, Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(16.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) { Text(if (r.kind == "REVIEW") "Fill in details" else "Edit", fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (confirm) androidx.compose.material3.AlertDialog(onDismissRequest = { confirm = false }, containerColor = raised,
        title = { Text(tr("Delete this record?")) }, text = { Text(tr("It's removed from NEXA (and from Nexa web if synced), not from your SMS inbox.")) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { confirm = false; onDelete() }) { Text(tr("Delete"), color = coral) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { confirm = false }) { Text(tr("Cancel")) } })
}

/** The ticket itself (message on top, details under the perforation). */
@Composable internal fun TicketBody(r: Record, hidden: Boolean) {
    val t = ticketText(r, hidden)
    val incoming = r.kind == "INCOME" || r.kind == "LOAN" || (r.kind == "TRANSFER" && r.transferDirection == "IN")
    val accent = when { !t.ok -> Color(0xFFFBBF24); incoming -> lime; else -> lavender }  // solid fills, readable in both modes
    val at = java.time.Instant.ofEpochMilli(r.date).atZone(java.time.ZoneId.systemDefault())
    Column {
            val notchAt = if (t.who != null) 240.dp else 214.dp
            Column(Modifier.fillMaxWidth().clip(TicketShape(notchAt)).background(card)) {
                // top: the message
                Column(Modifier.fillMaxWidth().height(notchAt).padding(horizontal = 22.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Avatar(r.account, palette[0], 54)
                        Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(24.dp).clip(CircleShape).background(card).padding(3.dp).clip(CircleShape).background(accent),
                            contentAlignment = Alignment.Center) {
                            Icon(if (!t.ok) Icons.Default.QuestionMark else if (incoming) Icons.Default.SouthWest
                                 else Icons.Default.NorthEast, null, tint = onLime, modifier = Modifier.size(13.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(t.headline, color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    t.who?.let { Text(it, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp)) }
                    Text(t.sub, maxLines = 2, color = muted, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.weight(1f))
                    Text(t.status, color = if (t.ok) onLime else onLime, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(accent).padding(horizontal = 12.dp, vertical = 5.dp))
                }
                // perforation
                Canvas(Modifier.fillMaxWidth().height(2.dp).padding(horizontal = 22.dp)) {
                    val dash = 8.dp.toPx(); var x = 0f
                    while (x < size.width) { drawLine(muted.copy(alpha = .45f), Offset(x, 0f), Offset(minOf(x + dash, size.width), 0f), 1.5.dp.toPx()); x += dash * 1.8f }
                }
                // bottom: details
                Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp)) {
                    r.counterparty?.let { c ->
                        if (incoming) { TicketRow("From", c.replace(" · ", "\n")); TicketRow("To", "You · " + r.account) }
                        else { TicketRow("From", "You · " + r.account); TicketRow("To", c.replace(" · ", "\n")) }
                    } ?: TicketRow("Account", r.account)
                    if (r.kind != "REVIEW") {
                        TicketRow("Amount", etb(r.amount, hidden), strong = true)
                        if (r.fee > 0) TicketRow("Service fee", etb(r.fee, hidden))
                        if (r.vat > 0) TicketRow("VAT", etb(r.vat, hidden))
                        if (r.fee + r.vat > 0 && !incoming) TicketRow("Total paid", etb(r.amount + r.fee + r.vat, hidden), strong = true)
                        TicketRow("Category", r.category)
                    }
                    TicketRow("Date", at.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d, yyyy · h:mm a", Locale.ENGLISH)))
                    TicketRow("Ethiopian date", ethText(localDate(r.date)))
                    r.balance?.let { TicketRow("Balance after", etb(it, hidden)) }
                    r.reference?.let { TicketRow("Reference", it) }
                    r.due?.let { TicketRow("Due", dual(it)) }
                    TicketRow("Source", if (r.source == "SMS") "Bank SMS" else "Added by you")
                    if (r.note.isNotBlank() && r.kind != "REVIEW") TicketRow("Note", r.note)
                }
            }
    }
}
