package com.nexa.finance

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import android.icu.util.EthiopicCalendar
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.math.BigDecimal

internal val NexaBg = Color(0xFF050014)
internal val NexaSurface = Color(0xFF0F0A29)
internal val NexaSurface2 = Color(0xFF1A153A)
internal val NexaPrimary = Color(0xFF7C3AED)
internal val NexaAccent = Color(0xFFA78BFA)
internal val NexaInk = Color(0xFFF1F5F9)
internal val NexaMuted = Color(0xFF94A3B8)
private val green = Color(0xFF34D399)
private val dark = NexaInk
private val bg = NexaBg
private val ink = NexaInk
private val muted = NexaMuted
private val mint = Color(0xFF123B37)
private val peach = Color(0xFF401D37)
private val sand = Color(0xFF3A2B25)
private val lilac = Color(0xFF2D245B)
private val palette = listOf(green, Color(0xFFF59E0B), NexaAccent, Color(0xFFF472B6), Color(0xFF22D3EE), Color(0xFFFACC15))
private val months = listOf("Meskerem","Tikimt","Hidar","Tahsas","Tir","Yekatit","Megabit","Miyazia","Ginbot","Sene","Hamle","Nehase","Pagume")
private fun eth(ms: Long) = EthiopicCalendar().apply { timeInMillis = ms }
private fun dual(ms: Long): String {
    val e = eth(ms)
    val g = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH))
    return "${e.get(5)} ${months[e.get(2)]} ${e.get(1)} · $g"
}
private fun etb(n: Long, hide: Boolean = false) = if (hide) "ETB • • • •" else "ETB " + String.format(Locale.US, "%,.2f", BigDecimal.valueOf(n,2))
private fun parseMoney(s: String): Long? = runCatching { BigDecimal(s.replace(",", "")).movePointRight(2).longValueExact() }.getOrNull()?.takeIf { it >= 0 }
private fun startToday() = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
private fun recent(rows: List<Record>) = rows.filter { it.date >= System.currentTimeMillis() - 30L*86400000 }
private fun periodRows(rows: List<Record>, period: String): List<Record> {
    val now = System.currentTimeMillis()
    val e = eth(now)
    return when(period) {
        "Today" -> rows.filter { it.date >= startToday() }
        "Last 30 days" -> recent(rows)
        "This Ethiopian month" -> rows.filter { val r = eth(it.date); r.get(1)==e.get(1) && r.get(2)==e.get(2) }
        "Previous month" -> { e.add(2,-1); rows.filter { val r=eth(it.date); r.get(1)==e.get(1) && r.get(2)==e.get(2) } }
        "3 months", "6 months" -> { e.set(5,1); e.add(2, if(period=="3 months") -2 else -5); rows.filter { it.date >= e.timeInMillis - 86400000 } }
        else -> rows
    }
}
class MainActivity : ComponentActivity() {
    private var showFinance by mutableStateOf(false)
    private var addRequested by mutableStateOf(false)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Financial views never appear in screenshots or the recent-apps preview.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        showFinance = savedInstanceState?.getBoolean("showFinance") ?: isFinanceLaunch(intent)
        addRequested = savedInstanceState?.getBoolean("addRequested") ?: isFinanceAddLaunch(intent)
        val autoLaunch = savedInstanceState == null && !showFinance
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary=NexaAccent, onPrimary=NexaBg, primaryContainer=NexaPrimary, onPrimaryContainer=Color.White,
                secondary=NexaAccent, background=bg, onBackground=ink, surface=NexaSurface, onSurface=ink,
                surfaceVariant=NexaSurface2, onSurfaceVariant=muted, outline=Color(0xFF43376C))) {
                fun returnWorkspace() { showFinance=false; openWorkspace(this@MainActivity) }
                LaunchedEffect(Unit) { if(autoLaunch) openWorkspace(this@MainActivity) }
                BackHandler(enabled=showFinance) { returnWorkspace() }
                if(showFinance) FinanceApp(addRequested=addRequested, onAddConsumed={addRequested=false},onWorkspace={returnWorkspace()})
                else NexaLauncher(onFinance={showFinance=true})
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if(isFinanceLaunch(intent)) { addRequested=isFinanceAddLaunch(intent); showFinance=true }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("showFinance",showFinance)
        outState.putBoolean("addRequested",addRequested)
        super.onSaveInstanceState(outState)
    }
}

@Composable private fun FinanceApp(addRequested:Boolean,onAddConsumed:()->Unit,onWorkspace:()->Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("privacy", Context.MODE_PRIVATE) }
    val store = remember { Store(context) }
    val rows by store.dao.records().collectAsState(initial=emptyList())
    val accounts by store.dao.accounts().collectAsState(initial=emptyList())
    val scope = rememberCoroutineScope()
    var hidden by remember { mutableStateOf(prefs.getBoolean("hidden",true)) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("smsEnabled",false)) }
    var tab by remember { mutableStateOf("Home") }
    var filter by remember { mutableStateOf("All") }
    var period by remember { mutableStateOf("Today") }
    var query by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Record?>(null) }
    var manual by remember { mutableStateOf(false) }
    var accountDialog by remember { mutableStateOf(false) }
    var confirmExport by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(addRequested) { if(addRequested) { editing=null;manual=true;tab="Transactions";onAddConsumed() } }
    val perms = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
    fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun toggle() { hidden = !hidden; prefs.edit().putBoolean("hidden", hidden).apply() }
    fun importHistory() { scope.launch { busy=true; try { notice = "Imported ${store.importSms()} new records." } catch (e: Exception) { notice = "Import unavailable. Check SMS permission and device settings." } finally { busy=false } } }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enabled = has(Manifest.permission.RECEIVE_SMS) || has(Manifest.permission.READ_SMS)
        prefs.edit().putBoolean("smsEnabled",enabled).apply()
        if (has(Manifest.permission.READ_SMS)) importHistory() else notice="SMS history permission was not granted."
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv(rows)) } ?: error("No output") }; notice="CSV saved." }
            catch (e: Exception) { notice="Export failed." }
        }
    }
    val nav = listOf("Home","Transactions","Analytics","Accounts")
    val icons = listOf(Icons.Default.Home,Icons.Default.ReceiptLong,Icons.Default.BarChart,Icons.Default.AccountBalanceWallet)
    Scaffold(containerColor=bg, topBar={
        Surface(color=NexaSurface, shadowElevation=1.dp) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=16.dp, vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick=onWorkspace){Icon(Icons.Default.ArrowBack,"Back to NEXA workspace",tint=NexaAccent)}
                Image(painterResource(R.drawable.nexa_mark),"NEXA",Modifier.size(35.dp).clip(RoundedCornerShape(8.dp)),contentScale=ContentScale.Fit)
                Column(Modifier.padding(start=8.dp).weight(1f)) { Text("Budget",fontWeight=FontWeight.Black,fontSize=21.sp); Text("PRIVATE FINANCE",fontSize=9.sp,color=NexaAccent,fontWeight=FontWeight.Bold) }
                IconButton(onClick={tab="Transactions"; period="All time"; filter="Review"}) { Icon(Icons.Default.Notifications, "Review messages",tint=muted) }
                IconButton(onClick={settings=true}) { Icon(Icons.Default.Settings,"Settings",tint=muted) }
            }
        }
    }, bottomBar={
        NavigationBar(containerColor=NexaSurface) { nav.forEachIndexed { i,n -> NavigationBarItem(selected=tab==n,onClick={tab=n},icon={Icon(icons[i],n)},label={Text(n,fontSize=11.sp)},colors=NavigationBarItemDefaults.colors(indicatorColor=lilac,selectedIconColor=NexaAccent,selectedTextColor=NexaAccent,unselectedIconColor=muted,unselectedTextColor=muted)) } }
    }, floatingActionButton={FloatingActionButton(onClick={editing=null;manual=true},containerColor=NexaPrimary,contentColor=Color.White,shape=CircleShape) { Icon(Icons.Default.Add,"Add transaction",Modifier.size(30.dp)) }}) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            when(tab) {
                "Home" -> {
                    Hero("Total balance",etb(accounts.sumOf { balance(it,rows) },hidden),dual(System.currentTimeMillis()),"${accounts.size} accounts",toggle={toggle()})
                    Row(verticalAlignment=Alignment.CenterVertically) { Title("Accounts",Modifier.weight(1f)); TextButton(onClick={tab="Accounts"}) { Text("See all") } }
                    if(accounts.isEmpty()) Panel { Text("No accounts yet"); Text("Import SMS or add an account to get started.",color=muted); Button(onClick={settings=true}) { Text("Set up SMS") } }
                    else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement=Arrangement.spacedBy(10.dp)) { accounts.forEach { a -> Panel(Modifier.width(180.dp)) { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) { BankLogo(a.name,35.dp); Text(a.name,fontWeight=FontWeight.Bold,fontSize=14.sp,modifier=Modifier.weight(1f)) }; Text(etb(balance(a,rows),hidden),fontSize=20.sp,fontWeight=FontWeight.Bold); Text("Local balance",color=muted,fontSize=12.sp) } } }
                    rows.filter { it.kind=="LOAN" && it.due!=null }.minByOrNull { it.due!! }?.let { r -> Panel { Text("Loan · ${r.account}",fontWeight=FontWeight.Bold); Text("Due ${dual(r.due!!)}"); Text(etb(r.amount,hidden)) } }
                    val s=summary(recent(rows))
                    TilePair("Money in",etb(s.income,hidden),mint,"Money out",etb(s.spending,hidden),peach)
                    val all=summary(rows)
                    TilePair("Fees & VAT",etb(s.fees,hidden),sand,"To repay",etb((all.borrowed-all.repaid).coerceAtLeast(0),hidden),lilac)
                    Text("Last 30 days · loan balance is all time",color=muted,fontSize=12.sp)
                    Title("Recent transactions")
                    Panel { if(rows.isEmpty()) Text("No transactions yet",color=muted) else rows.take(5).forEach { TxRow(it,hidden){editing=it;manual=true} } }
                }
                "Transactions" -> {
                    Title("Transactions")
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Choice(period,listOf("Today","Last 30 days","This Ethiopian month","All time")) { period=it }
                        Spacer(Modifier.weight(1f)); IconButton(onClick={confirmExport=true}) { Icon(Icons.Default.FileDownload,"Export CSV") }
                    }
                    OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),label={Text("Search account, category or note")},singleLine=true,leadingIcon={Icon(Icons.Default.Search,null)})
                    val selected=periodRows(rows,period); val s=summary(selected)
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) { Mini("IN",etb(s.income,hidden),green); Mini("OUT",etb(s.spending,hidden),ink); Mini("FEES",etb(s.fees,hidden),ink) }
                    Chips(listOf("All","Income","Expense","Fees","Transfer","Loans","Review"),filter){filter=it}
                    val visible=selected.filter { r ->
                        (when(filter) {"All"->true;"Fees"->r.fee+r.vat>0;"Loans"->r.kind=="LOAN"||r.kind=="REPAYMENT";else->r.kind.equals(filter,true)}) &&
                            (query.isBlank() || listOf(r.account,r.category,r.note,r.kind).any { it.contains(query,true) })
                    }
                    Panel { if(visible.isEmpty()) Text("No matching transactions.",color=muted)
                        visible.groupBy { dual(it.date) }.forEach { (date, records) -> Text(date.uppercase(),fontSize=11.sp,color=muted,fontWeight=FontWeight.Bold); records.forEach { TxRow(it,hidden){editing=it;manual=true} } } }
                    val pairs=transferPairs(rows.map { TransferCandidate(it.id,it.account,Kind.valueOf(it.kind),it.amount,it.date) })
                    if(pairs.isNotEmpty()) { Title("Possible own-account transfers"); Panel { pairs.forEach { (a,b)-> val x=rows.first { it.id==a }; val y=rows.first { it.id==b }; Text("${x.account} → ${y.account} · ${etb(x.amount,hidden)}"); TextButton(onClick={scope.launch { store.pair(a,b) }}) { Text("Confirm own transfer") } } } }
                }
                "Analytics" -> Analytics(rows,hidden) { filter=it; period="All time"; tab="Transactions" }
                "Accounts" -> {
                    Title("Accounts")
                    val total=accounts.sumOf { balance(it,rows) }
                    Hero("All accounts",etb(total,hidden),"${accounts.size} accounts · local data","",toggle={toggle()})
                    Row(verticalAlignment=Alignment.CenterVertically) { Title("Your accounts",Modifier.weight(1f)); TextButton(onClick={accountDialog=true}) { Text("+ Add bank") } }
                    Text("All 32 Ethiopian banks · wallets · custom banks",color=muted,fontSize=12.sp)
                    if(accounts.isEmpty()) Panel {
                        Text("Your accounts will appear here automatically after a recognized transaction.")
                        TextButton(onClick={accountDialog=true}) { Text("Choose a bank or add a new one") }
                    }
                    accounts.forEachIndexed { i,a ->
                        val b=balance(a,rows);val ar=rows.filter { it.account==a.name }; val s=summary(recent(ar))
                        Panel {
                            Box(Modifier.fillMaxWidth().height(4.dp).background(palette[i%palette.size]))
                            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) { BankLogo(a.name,52.dp); Column(Modifier.weight(1f)) { Text(a.name,fontWeight=FontWeight.Bold,fontSize=19.sp); Text(if(ar.any { it.balance!=null }) "● Latest SMS balance + later movements" else if(ar.none { it.kind!="REVIEW" }&&a.opened==0L) "No balance confirmed · review SMS" else "Estimated from records",color=muted,fontSize=12.sp) } }
                            Text(etb(b,hidden),fontWeight=FontWeight.Bold,fontSize=27.sp)
                            if(!hidden && total>0) LinearProgressIndicator(progress={ (b.toFloat()/total).coerceIn(0f,1f) },Modifier.fillMaxWidth(),color=palette[i%palette.size],trackColor=mint)
                            TilePair("In",etb(s.income,hidden),mint,"Out",etb(s.spending,hidden),peach)
                            val loan=summary(ar);TilePair("Fees",etb(s.fees,hidden),sand,"Owed",etb((loan.borrowed-loan.repaid).coerceAtLeast(0),hidden),lilac)
                        }
                    }
                }
            }
            Spacer(Modifier.height(76.dp))
        }
    }
    if(settings) AlertDialog(onDismissRequest={settings=false},title={Text("Privacy & SMS")},text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Text("NEXA reads SMS only with your permission. Transaction fields stay in local storage. OTPs and message bodies are not saved. No internet permission.")
            TextButton(onClick={settings=false;tab="Accounts";accountDialog=true}) {Text("Manage banks / register a sender")}
            Row(verticalAlignment=Alignment.CenterVertically){Text("Hide amounts",Modifier.weight(1f));Switch(hidden,{toggle()})}
            Text("SMS capture: ${if(enabled && has(Manifest.permission.RECEIVE_SMS)) "enabled" else "off"}")
            Button(onClick={permissions.launch(perms)}) { Text("Allow SMS & import history") }
            OutlinedButton(onClick={if(has(Manifest.permission.READ_SMS)) importHistory() else permissions.launch(perms)}) { Text("Import history again") }
            TextButton(onClick={enabled=false;prefs.edit().putBoolean("smsEnabled",false).apply();notice="Incoming capture disabled. Revoke SMS permissions in Android Settings if desired."}) {Text("Disable incoming capture")}
        }
    },confirmButton={TextButton(onClick={settings=false}){Text("Done")}})
    if(manual) EditDialog(editing,accounts,onClose={manual=false},onSave={r->scope.launch { if(r.kind!="REVIEW")store.dao.add(Account(r.account)); store.dao.save(r);manual=false }},
        onUnpair={r->scope.launch{store.unpair(r);manual=false}},onDelete={r->scope.launch{if(r.pairedId!=null)store.unpair(r);store.dao.remove(r.id);manual=false}})
    if(accountDialog) AddAccountDialog(store.customBankNames(),{accountDialog=false}) { a,bank,sender ->
        if(!store.registerBank(bank,sender)) false else {
            scope.launch { store.dao.add(a);accountDialog=false
                notice=if(sender.isNotBlank()) "Bank and SMS sender registered. Import history again to review previously unrecognized messages." else "Account added."
            }; true
        }
    }
    if(confirmExport) AlertDialog(onDismissRequest={confirmExport=false},title={Text("Export all transactions?")},text={Text("CSV contains unmasked financial values. Choose a device location you trust; NEXA does not upload it.")},confirmButton={Button(onClick={confirmExport=false;export.launch("nexa-transactions.csv")}) {Text("Export")}},dismissButton={TextButton(onClick={confirmExport=false}){Text("Cancel")}})
    if(notice.isNotEmpty()) AlertDialog(onDismissRequest={notice=""},title={Text("NEXA")},text={Text(notice)},confirmButton={TextButton(onClick={notice=""}){Text("OK")}})
}

@Composable private fun Title(s:String, modifier:Modifier=Modifier) = Text(s,modifier,fontSize=25.sp,fontWeight=FontWeight.Bold)
@Composable private fun Panel(modifier:Modifier=Modifier, content:@Composable ColumnScope.()->Unit) {
    Surface(modifier=modifier.fillMaxWidth(),shape=RoundedCornerShape(25.dp),color=NexaSurface,border=BorderStroke(1.dp,Color.White.copy(alpha=.075f))) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
    }
}
@Composable private fun Hero(label:String,amount:String,sub:String,footer:String,toggle:(()->Unit)?=null) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(27.dp)).background(Brush.linearGradient(listOf(Color(0xFF27205B),Color(0xFF5B218F))))) {
        Box(Modifier.align(Alignment.TopEnd).offset(30.dp,(-35).dp).size(165.dp).clip(CircleShape).background(Color.White.copy(alpha=.09f)))
        Column(Modifier.padding(23.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
            Text(sub,Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha=.14f)).padding(10.dp),color=Color.White,fontSize=13.sp)
            Row(verticalAlignment=Alignment.CenterVertically){Text(label,color=Color.White.copy(alpha=.9f));if(toggle!=null)IconButton(onClick=toggle){Icon(Icons.Default.Visibility,"Toggle privacy",tint=Color.White)}}
            Text(amount,fontSize=32.sp,fontWeight=FontWeight.ExtraBold,color=Color.White)
            if(footer.isNotBlank())Text(footer,color=Color.White.copy(alpha=.85f))
        }
    }
}
@Composable private fun Mini(label:String,value:String,color:Color) { Column { Text(label,fontSize=11.sp,color=muted,fontWeight=FontWeight.Bold);Text(value,fontSize=15.sp,fontWeight=FontWeight.Bold,color=color) } }
@Composable private fun TilePair(a:String,av:String,ac:Color,b:String,bv:String,bc:Color) {
    Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){ Tile(a,av,ac,Modifier.weight(1f));Tile(b,bv,bc,Modifier.weight(1f)) }
}
@Composable private fun Tile(label:String,value:String,color:Color,modifier:Modifier) {
    Column(modifier.clip(RoundedCornerShape(23.dp)).background(color).padding(15.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text(label,fontWeight=FontWeight.SemiBold,color=dark,fontSize=13.sp);Text(value,fontSize=17.sp,fontWeight=FontWeight.Bold)
    }
}
@Composable private fun Chips(items:List<String>,selected:String,choose:(String)->Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){items.forEach{FilterChip(selected==it,{choose(it)},{Text(it)})}}
}
@Composable private fun Choice(selected:String,items:List<String>,choose:(String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Box { TextButton(onClick={open=true}) {Text(selected);Icon(Icons.Default.ArrowDropDown,null)};DropdownMenu(open,{open=false}){items.forEach { DropdownMenuItem(text={Text(it)},onClick={choose(it);open=false}) } } }
}
@Composable private fun TxRow(r:Record,hidden:Boolean,edit:()->Unit){
    val label=when(r.kind){"INCOME"->"Money received";"EXPENSE"->"Money sent";"LOAN"->"Loan received";"REPAYMENT"->"Loan repayment";"TRANSFER"->"Own-account transfer";else->"Needs review"}
    val sign=when(r.kind){"INCOME","LOAN"->"+";"EXPENSE","REPAYMENT"->"−";else->""}
    Row(Modifier.fillMaxWidth().clickable(onClick=edit).padding(vertical=10.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        BankLogo(r.account,36.dp); Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)){Text(label,fontWeight=FontWeight.Medium);Text("${r.account} · ${Instant.ofEpochMilli(r.date).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a"))}",color=muted,fontSize=12.sp);if(r.note.isNotBlank())Text(r.note,color=muted,fontSize=11.sp)}
        Column(horizontalAlignment=Alignment.End){if(r.kind!="REVIEW")Text(sign+etb(r.amount,hidden),fontWeight=FontWeight.Bold,color=if(r.kind=="INCOME")green else ink);if(r.fee+r.vat>0)Text("Fee ${etb(r.fee,hidden)} · VAT ${etb(r.vat,hidden)}",fontSize=10.sp,color=muted)}
    };HorizontalDivider(color=Color.White.copy(alpha=.07f))
}

@Composable private fun Analytics(all:List<Record>,hidden:Boolean,go:(String)->Unit) {
    var period by remember { mutableStateOf("This Ethiopian month") }
    Title("Analytics")
    Chips(listOf("This Ethiopian month","Previous month","3 months","6 months","All time"),period){period=it}
    val rows=periodRows(all,period);val s=summary(rows)
    Hero("Net · $period",etb(s.income-s.spending,hidden),if(s.income>=s.spending)"Positive cash flow" else "Spent more than received","In ${etb(s.income,hidden)}  ·  Out ${etb(s.spending,hidden)}")
    val days=when(period){"This Ethiopian month"->eth(System.currentTimeMillis()).get(5);"Previous month"->30;"3 months"->90;"6 months"->180;else->if(rows.isEmpty())1 else ((System.currentTimeMillis()-rows.minOf{it.date})/86400000+1).toInt().coerceAtLeast(1)}
    TilePair("Per day",etb(s.spending/days,hidden),peach,"Fees & VAT",etb(s.fees,hidden),sand)
    TilePair("Records",rows.size.toString(),mint,"Borrowed",etb(s.borrowed,hidden),lilac)
    Panel { Text("Month by month",fontWeight=FontWeight.Bold,fontSize=19.sp)
        val buckets=(5 downTo 0).map { back -> val e=eth(System.currentTimeMillis());e.add(2,-back);months[e.get(2)] to summary(all.filter { val d=eth(it.date);d.get(1)==e.get(1)&&d.get(2)==e.get(2) }) }
        Text("● In     ● Out",color=muted)
        if(hidden) Text("Chart hidden for privacy",color=muted) else {
            val max=buckets.maxOf { maxOf(it.second.income,it.second.spending) }.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.Bottom){
                buckets.forEach{ (m,b)->Column(horizontalAlignment=Alignment.CenterHorizontally){Row(Modifier.height(110.dp),verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(3.dp)){
                    Box(Modifier.width(12.dp).height((b.income.toFloat()/max*105).dp).clip(RoundedCornerShape(4.dp)).background(green))
                    Box(Modifier.width(12.dp).height((b.spending.toFloat()/max*105).dp).clip(RoundedCornerShape(4.dp)).background(palette[1]))
                };Text(m.take(3),fontSize=11.sp,color=muted)}}
            }
        }
    }
    CategoryPanel("Where your money goes",rows.filter{it.kind=="EXPENSE"},hidden,true)
    CategoryPanel("Where your money comes from",rows.filter{it.kind=="INCOME"},hidden,false)
    Panel { Text("Biggest expenses",fontWeight=FontWeight.Bold,fontSize=19.sp)
        val biggest=rows.filter { it.kind=="EXPENSE" }.sortedByDescending{it.amount}.take(5)
        if(biggest.isEmpty())Text("No expenses yet",color=muted)
        biggest.forEach{TxRow(it,hidden){go("Expense")}}
    }
    Title("More")
    Panel {
        listOf("Fees & VAT" to "Fees","Loans" to "Loans","Own-account transfers" to "Transfer").forEach { (label,f) ->
            Row(Modifier.fillMaxWidth().clickable { go(f) }.padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){Text(label,Modifier.weight(1f));Icon(Icons.Default.ChevronRight,null,tint=muted)}
        }
    }
}
@Composable private fun CategoryPanel(title:String,rows:List<Record>,hidden:Boolean,donut:Boolean) {
    val data=rows.groupBy{it.category}.mapValues{it.value.sumOf{r->r.amount}}.entries.sortedByDescending{it.value}
    val total=data.sumOf{it.value}.coerceAtLeast(1)
    Panel {
        Text(title,fontSize=19.sp,fontWeight=FontWeight.Bold)
        if(data.isEmpty())Text("No records yet",color=muted)
        else {
            if(donut&&!hidden) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(130.dp),contentAlignment=Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                        var angle=-90f
                        data.forEachIndexed{i,d->val sweep=d.value.toFloat()/total*360;drawArc(palette[i%palette.size],angle,sweep,false,style=Stroke(width=22.dp.toPx()));angle+=sweep}
                    }
                    Text("Spent",fontSize=12.sp,color=muted)
                }
                Column { data.take(6).forEachIndexed{i,d->Text("● ${d.key}  ${d.value*100/total}%",fontSize=12.sp,color=palette[i%palette.size])} }
            }
            data.forEachIndexed { i,d ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(d.key);Text(etb(d.value,hidden),fontWeight=FontWeight.SemiBold)}
                if(!hidden) LinearProgressIndicator(progress={d.value.toFloat()/total},modifier=Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),color=palette[i%palette.size],trackColor=bg)
            }
        }
    }
}
@Composable private fun EditDialog(old:Record?,accounts:List<Account>,onClose:()->Unit,onSave:(Record)->Unit,onUnpair:(Record)->Unit,onDelete:(Record)->Unit) {
    var account by remember { mutableStateOf(old?.account ?: accounts.firstOrNull()?.name.orEmpty()) }
    var kind by remember { mutableStateOf(old?.kind?.takeUnless{it=="REVIEW"} ?: "EXPENSE") }
    var amount by remember { mutableStateOf(old?.amount?.let{BigDecimal.valueOf(it,2).toPlainString()}.orEmpty()) }
    var fee by remember { mutableStateOf(old?.fee?.let{BigDecimal.valueOf(it,2).toPlainString()} ?: "0") }
    var vat by remember { mutableStateOf(old?.vat?.let{BigDecimal.valueOf(it,2).toPlainString()} ?: "0") }
    var category by remember { mutableStateOf(old?.category ?: "Other") }
    var note by remember { mutableStateOf(old?.note.orEmpty()) }
    val zone=ZoneId.systemDefault()
    var date by remember { mutableStateOf(Instant.ofEpochMilli(old?.date ?: System.currentTimeMillis()).atZone(zone).toLocalDate().toString()) }
    var due by remember { mutableStateOf(old?.due?.let{Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString()}.orEmpty()) }
    var error by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest=onClose,title={Text(if(old==null)"Add transaction" else "Edit transaction")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)){
            if(old?.pairedId!=null){
                Text("This entry belongs to a confirmed own-account transfer. Undo the pairing before editing.")
                TextButton(onClick={onUnpair(old)}){Text("Undo transfer")}
            } else {
                if(accounts.isNotEmpty())Choice(account.ifBlank{"Choose account"},accounts.map{it.name}){account=it}
                OutlinedTextField(account,{account=it},label={Text("Account")},singleLine=true)
                Choice(kind,listOf("INCOME","EXPENSE","LOAN","REPAYMENT","REVIEW")){kind=it}
                OutlinedTextField(amount,{amount=it},label={Text("Amount (ETB)")},singleLine=true)
                OutlinedTextField(fee,{fee=it},label={Text("Fee (ETB)")},singleLine=true)
                OutlinedTextField(vat,{vat=it},label={Text("VAT (ETB)")},singleLine=true)
                Choice(category,listOf("People","Food & drink","Cash withdrawal","Shopping","Transfer","Airtime & data","Utilities","Loans","Other")){category=it}
                OutlinedTextField(note,{note=it},label={Text("Note")})
                OutlinedTextField(date,{date=it},label={Text("Gregorian date YYYY-MM-DD")},singleLine=true)
                if(kind=="LOAN")OutlinedTextField(due,{due=it},label={Text("Due date YYYY-MM-DD (optional)")},singleLine=true)
            }
            if(error.isNotEmpty())Text(error,color=MaterialTheme.colorScheme.error)
            if(old!=null)TextButton(onClick={deleting=true}){Text("Delete record",color=MaterialTheme.colorScheme.error)}
        }
    },confirmButton={
        if(old?.pairedId==null)Button(onClick={
            val a=parseMoney(amount);val f=parseMoney(fee);val v=parseMoney(vat)
            val d=runCatching{LocalDate.parse(date)}.getOrNull()
            val dd=runCatching{LocalDate.parse(due).atStartOfDay(zone).toInstant().toEpochMilli()}.getOrNull()
            if(account.isBlank() || a==null || f==null || v==null || (a==0L&&kind!="REVIEW") || d==null || (kind=="LOAN" && due.isNotBlank() && dd==null))error="Check account, positive amount, fees and dates."
            else {
                val base=old ?: Record(account=account,kind=kind,amount=a)
                val timestamp=if(d==Instant.ofEpochMilli(base.date).atZone(zone).toLocalDate())base.date else d.atStartOfDay(zone).toInstant().toEpochMilli()
                onSave(base.copy(account=account.trim(),kind=kind,amount=a,fee=f,vat=v,category=category,note=note,date=timestamp,due=if(kind=="LOAN")dd else null,balance=if(old!=null&&old.account==account&&old.date==timestamp)old.balance else null))
            }
        }){Text("Save")}
    },dismissButton={TextButton(onClick=onClose){Text("Cancel")}})
    if(deleting&&old!=null)AlertDialog(onDismissRequest={deleting=false},title={Text("Delete this record?")},text={Text("This removes it from NEXA, not from your SMS inbox.")},confirmButton={TextButton(onClick={onDelete(old)}){Text("Delete")}},dismissButton={TextButton(onClick={deleting=false}){Text("Cancel")}})
}
@Composable private fun AddAccountDialog(custom:Set<String>,close:()->Unit,save:(Account,String,String)->Boolean) {
    val choices = remember(custom) { (BankDirectory.all.map { it.name } + custom).distinct().sorted() }
    var name by remember{mutableStateOf("")};var opening by remember{mutableStateOf("")}
    var suffix by remember{mutableStateOf("")};var sender by remember{mutableStateOf("")}
    var search by remember{mutableStateOf("")};var customMode by remember{mutableStateOf(false)}
    var error by remember{mutableStateOf("")}
    AlertDialog(onDismissRequest=close,title={Text("Add bank or wallet")},text={Column(
        Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Chips(listOf("Bank directory","New custom bank"),if(customMode)"New custom bank" else "Bank directory"){
            customMode=it=="New custom bank";name="";error=""
        }
        if(customMode) OutlinedTextField(name,{name=it},label={Text("New institution name")},singleLine=true)
        else {
            OutlinedTextField(search,{search=it},label={Text("Search 32 banks and wallets")},singleLine=true)
            Text(if(name.isBlank())"Choose an institution" else "Selected: $name",fontWeight=FontWeight.SemiBold,color=green)
            val found=choices.filter { it.contains(search,true) || BankDirectory.find(search)?.name==it }
            if(found.isEmpty()) Text("No matching bank. Select New custom bank to register it.",color=muted)
            Column(Modifier.heightIn(max=160.dp).verticalScroll(rememberScrollState())) {
                found.forEach { bank -> Row(Modifier.fillMaxWidth().clickable { name=bank }.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected=name==bank,onClick={name=bank});BankLogo(bank,35.dp);Spacer(Modifier.width(9.dp));Text(bank,modifier=Modifier.weight(1f))
                } }
            }
        }
        OutlinedTextField(suffix,{suffix=it.take(4)},label={Text("Account last 3–4 digits (optional)")},singleLine=true)
        OutlinedTextField(sender,{sender=it},label={Text("Exact SMS sender ID (optional)")},singleLine=true)
        Text("Use sender ID only if verified from a genuine bank SMS. Future messages from that sender will be parsed locally.",color=muted,fontSize=12.sp)
        OutlinedTextField(opening,{opening=it},label={Text("Opening balance ETB (optional)")},singleLine=true)
        Text("Leave balance blank to calculate from history.",color=muted,fontSize=12.sp)
        if(error.isNotEmpty()) Text(error,color=MaterialTheme.colorScheme.error)
    }},confirmButton={Button(enabled=name.isNotBlank() && (opening.isBlank()||parseMoney(opening)!=null) &&
            (suffix.isBlank()||(suffix.length in 3..4&&suffix.all{it.isDigit()})),onClick={
        val bank=BankDirectory.find(name)?.name ?: choices.firstOrNull { it.equals(name.trim(),true) } ?: name.trim()
        val account=bank+if(suffix.isBlank())"" else " ($suffix)"
        if(!save(Account(account,parseMoney(opening)?:0,if(opening.isBlank())0 else System.currentTimeMillis()),bank,sender.trim()))
            error="This sender ID is invalid or already assigned to another institution."
    }){Text("Add / register")}},dismissButton={TextButton(onClick=close){Text("Cancel")}})
}
