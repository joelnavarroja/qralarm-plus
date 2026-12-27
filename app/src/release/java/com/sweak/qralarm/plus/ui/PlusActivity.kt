package com.sweak.qralarm.plus.ui

import android.graphics.Color as AndroidColor
import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sweak.qralarm.plus.PlusPrefs
import kotlinx.coroutines.launch
import com.sweak.qralarm.plus.plan.DayPlans
import com.sweak.qralarm.plus.focus.Pomodoro
import com.sweak.qralarm.plus.guard.GuardService
import com.sweak.qralarm.plus.sleep.Bedtime
import com.sweak.qralarm.plus.stats.WakeLog
import com.sweak.qralarm.plus.update.UpdateScheduler
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/**
 * Despertar's home: the launcher opens it. It shows the next alarm and the state of every module;
 * "Alarmas" opens QRAlarm's own screens, and "back" from there returns here.
 */
class PlusActivity : ComponentActivity() {

    private val refresh: MutableIntState = mutableIntStateOf(0)
    /** A module to open, asked by a notification (e.g. the pomodoro's). */
    private val openRequest = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The real recordings, on Wi-Fi, so meditations and pomodoros sound right offline too.
        runCatching { com.sweak.qralarm.plus.mind.Soundscape.prefetch(this) }
        PlusPrefs(this).let { p -> if (!p.glassAdded) { p.missionExtras = p.missionExtras + "glass"; p.glassAdded = true } }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        UpdateScheduler.ensureScheduled(this)
        com.sweak.qralarm.plus.stats.WeekSummary.schedule(this)
        com.sweak.qralarm.plus.stats.Rewards.schedule(this)
        if (PlusPrefs(this).restorePending) {
            val app = applicationContext
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { com.sweak.qralarm.plus.backup.Backup.afterRestore(app) }
            android.widget.Toast.makeText(this, "Copia recuperada", android.widget.Toast.LENGTH_LONG).show()
        }
        openRequest.value = intent?.getStringExtra(EXTRA_OPEN)
        setContent {
            PlusTheme {
                PlusApp(refreshKey = refresh.intValue, openRequest = openRequest.value) { openRequest.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { openRequest.value = it }
    }

    override fun onResume() {
        super.onResume()
        Pomodoro.checkDue(this) // its time may be up while the app was away
        refresh.intValue++ // permissions or the next alarm may have changed meanwhile
    }

    companion object {
        const val EXTRA_OPEN = "open"
    }
}

@Composable
private fun PlusApp(refreshKey: Int, openRequest: String?, onOpened: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { PlusPrefs(context) }
    var tick by remember { mutableIntStateOf(0) }
    val version = refreshKey + tick
    val locked = remember(version) { prefs.isLocked() }
    val alarmLocked = remember(version) { prefs.isAlarmLocked() }
    var current by rememberSaveable { mutableStateOf<String?>(null) }

    val scope = ModuleScope(
        context = context,
        prefs = prefs,
        locked = locked,
        alarmLocked = alarmLocked,
        version = version,
        refresh = { tick++ },
        back = { current = null },
        open = { current = it }
    )

    BackHandler(enabled = current != null) { current = null }

    LaunchedEffect(openRequest) {
        if (openRequest != null) {
            if (openRequest == DayPlans.PLAN_TOMORROW) PlanNav.openTomorrow = true
            current = if (openRequest == DayPlans.PLAN_TOMORROW) "plan" else openRequest
            tick++
            onOpened()
        }
    }

    // The protection service may switch on or off while this screen is open (and the lock may end):
    LaunchedEffect(Unit) {
        var lastGuard = GuardService.isRunning()
        var lastLocked = prefs.isLocked() to prefs.isAlarmLocked()
        while (true) {
            delay(2_000)
            val guard = GuardService.isRunning()
            val isLocked = prefs.isLocked() to prefs.isAlarmLocked()
            if (guard != lastGuard || isLocked != lastLocked) {
                lastGuard = guard
                lastLocked = isLocked
                tick++
            }
        }
    }

    AnimatedContent(
        targetState = current,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            }
        },
        label = "screen"
    ) { key ->
        val module = key?.let { k -> plusModules.firstOrNull { it.key == k } }
        if (module == null) HomeScreen(scope) else module.screen(scope)
    }
}

@Composable
private fun HomeScreen(scope: ModuleScope) {
    val context = scope.context
    val prefs = scope.prefs
    val guardOn = remember(scope.version) { GuardService.isRunning() }
    val pending = remember(scope.version) { pendingSetup(context, prefs) }
    // Read here, not inside the list items, so every row refreshes when something changes:
    val states = remember(scope.version) {
        plusModules.associate { it.key to (it.summary(context, prefs) to it.isActive(context, prefs)) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(Modifier.padding(start = 4.dp)) {
                Text("Despertar", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                val greeting = remember(scope.version) { greetingLine() }
                Text(greeting, style = MaterialTheme.typography.bodyMedium, color = muted())
                if (!guardOn) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp).clickable { scope.open("setup") }
                    ) {
                        Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text("Falta activar el servicio: toca aquí", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        if (pending > 0) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Warn, contentColor = Color.White),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { scope.open("setup") }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (pending == 1) "Falta 1 paso de configuración" else "Faltan $pending pasos de configuración",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text("Hazlo y la alarma no te fallará nunca.", style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
        }

        item(key = "wins") { WinsCard(scope) }

        if (!scope.prefs.madeItYours) item(key = "yours") { MakeItYoursCard(scope) }

        item(key = "now") { NowCard(scope) }

        // What matters at this hour goes first: the day by day, the alarm at night.
        if (dayPart() == DayPart.NIGHT) {
            item { NextAlarmCard(scope) }
            item { TodayCard(scope) }
        } else {
            item { TodayCard(scope) }
            item { NextAlarmCard(scope) }
        }

        ModuleGroup.entries.forEach { group ->
            val modules = plusModules.filter { it.group == group }
            if (modules.isEmpty()) return@forEach
            item(key = group.name) {
                if (group == ModuleGroup.APP) {
                    SettingsGroup(group.title) {
                        modules.forEachIndexed { index, module ->
                            if (index > 0) RowDivider()
                            val (summary, active) = states.getValue(module.key)
                            ModuleRow(module.icon, module.title, summary, active) { scope.open(module.key) }
                        }
                    }
                } else {
                    ModuleGrid(group.title, modules, states, scope.open)
                }
            }
        }

        item {
            Text(
                "Despertar · basado en QRAlarm de sweakpl (GPL-3.0)",
                style = MaterialTheme.typography.labelSmall,
                color = muted(),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun NextAlarmCard(scope: ModuleScope) {
    val prefs = scope.prefs
    val next = prefs.nextAlarmMillis
    SettingsGroup {
        Column(Modifier.padding(20.dp)) {
            Text("Próxima alarma", style = MaterialTheme.typography.labelLarge, color = muted())
            if (next > 0) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(Bedtime.timeLabel(next), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        dayLabel(next),
                        style = MaterialTheme.typography.titleMedium,
                        color = muted(),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                val bedtime = if (prefs.bedtimeEnabled) Bedtime.summary(prefs, next) else null
                if (bedtime != null) InfoLine(Icons.Rounded.Bedtime, bedtime)
                if (prefs.protectApp && prefs.protectHoursBefore > 0) {
                    InfoLine(
                        Icons.Rounded.Shield,
                        "Protegida desde las ${Bedtime.timeLabel(next - prefs.protectHoursBefore * 3_600_000L)}"
                    )
                }
            } else {
                Text("Sin alarmas activas", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Crea una en «Alarmas», con tu QR o un código de barras.", style = MaterialTheme.typography.bodyMedium, color = muted())
            }
            Spacer(Modifier.height(16.dp))
            val (accent, onAccent) = plusAccent()
            Button(
                onClick = { openAlarms(scope.context) },
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                modifier = Modifier.fillMaxWidth().height(52.dp)
            ) {
                Icon(Icons.Rounded.Alarm, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Alarmas", style = MaterialTheme.typography.titleMedium)
            }
            androidx.compose.material3.TextButton(
                onClick = { scope.open("sound") }, modifier = Modifier.fillMaxWidth()
            ) { Text("Códigos y modo viaje") }
        }
    }
}

@Composable
private fun InfoLine(icon: ImageVector, text: String) {
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = muted(), modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = muted())
    }
}

/** "hoy", "mañana" or the weekday and date. */
private fun dayLabel(millis: Long): String {
    val day = Calendar.getInstance().apply { timeInMillis = millis }
    val today = Calendar.getInstance()
    val tomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    fun same(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        same(day, today) -> "hoy"
        same(day, tomorrow) -> "mañana"
        else -> SimpleDateFormat("EEE d", Spanish).format(Date(millis))
    }
}
