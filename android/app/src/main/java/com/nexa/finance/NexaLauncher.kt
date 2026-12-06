package com.nexa.finance

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// The deployment linked on NahoooMac/Nexa's GitHub repository. Never accept a URL from
// an external intent. Browser and finance use separate app sandboxes and no JS bridge.
internal const val WORKSPACE_URL = "https://nexa-mauve-pi.vercel.app/"
internal fun isFinanceLaunch(intent: Intent?): Boolean {
    if(intent == null || intent.action != Intent.ACTION_VIEW) return false
    val uri = intent.data ?: return false
    return uri.scheme == "nexa-finance" && uri.host == "open" &&
        (uri.path.isNullOrEmpty() || uri.path == "/") && uri.query == null && uri.fragment == null
}

private fun openWorkspace(context: Context): Boolean {
    val uri = Uri.parse(WORKSPACE_URL)
    return try {
        CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(context, uri)
        true
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
            true
        } catch (_: ActivityNotFoundException) { false }
    }
}

@Composable internal fun NexaLauncher(onFinance: () -> Unit) {
    val context = LocalContext.current
    var browserMissing by remember { mutableStateOf(false) }
    val navy = Color(0xFF10162B)
    val violet = Color(0xFF7770F4)
    val emerald = Color(0xFF26765E)
    Surface(color=Color(0xFFF5F7F6),modifier=Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(22.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
            Spacer(Modifier.height(12.dp))
            Text("NEXA",fontSize=34.sp,fontWeight=FontWeight.Black,color=navy)
            Text("Your life, organized.",fontSize=17.sp,color=Color(0xFF64748B))
            Card(shape=RoundedCornerShape(26.dp),colors=CardDefaults.cardColors(containerColor=navy)) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(navy,Color(0xFF2E2459)))).padding(24.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Default.CheckCircle,null,tint=violet,modifier=Modifier.size(36.dp))
                    Text("Workspace",color=Color.White,fontSize=26.sp,fontWeight=FontWeight.Bold)
                    Text("Goals, tasks, learning, workouts, reminders, focus, and AI insights. Sign in with your existing NEXA account.",color=Color(0xFFE0E5FA))
                    Button(onClick={browserMissing=!openWorkspace(context)},colors=ButtonDefaults.buttonColors(containerColor=violet),modifier=Modifier.fillMaxWidth()) {
                        Text("Open workspace");Spacer(Modifier.width(8.dp));Icon(Icons.Default.ArrowForward,null)
                    }
                    Text("Online · existing Firebase account and synchronization",color=Color(0xFFB7B9CD),fontSize=12.sp)
                }
            }
            Card(shape=RoundedCornerShape(26.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFE5F2EC))) {
                Column(Modifier.fillMaxWidth().padding(24.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Default.AccountBalanceWallet,null,tint=emerald,modifier=Modifier.size(36.dp))
                    Text("Private finance",color=navy,fontSize=26.sp,fontWeight=FontWeight.Bold)
                    Text("Ethiopian bank SMS, transactions, accounts, loans and spending analytics on your phone.",color=Color(0xFF40574E))
                    Button(onClick=onFinance,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=emerald)) {
                        Text("Open finance");Spacer(Modifier.width(8.dp));Icon(Icons.Default.ArrowForward,null)
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock,null,tint=emerald,modifier=Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp));Text("Offline · no Firebase access or data sharing",fontSize=12.sp,color=emerald)
                    }
                }
            }
            Text("Your existing online budget is separate from private bank records. The workspace opens in your browser securely and cannot access finance data.",fontSize=13.sp,color=Color(0xFF64748B))
        }
    }
    if(browserMissing) AlertDialog(onDismissRequest={browserMissing=false},title={Text("Browser unavailable")},
        text={Text("Install or enable a browser to open the online NEXA workspace. Private finance still works offline.")},
        confirmButton={TextButton(onClick={browserMissing=false}){Text("OK")}})
}
