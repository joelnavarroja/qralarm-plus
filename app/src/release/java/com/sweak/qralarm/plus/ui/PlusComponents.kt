package com.sweak.qralarm.plus.ui

import androidx.compose.runtime.remember
import com.sweak.qralarm.plus.focus.AppBlocker
import com.sweak.qralarm.plus.PlusPrefs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * Building blocks shared by every Plus screen, so all modules look and behave the same:
 * a screen with a top bar, cards of settings separated by thin lines, and short notes.
 */

internal val Ok = Color(0xFF5BD08A)

/** Something to do (not an error): pending setup steps. */
internal val Warn = Color(0xFF8A5A12)

/** Error text that stays readable on the dark purple gradient. */
internal val ErrorText = Color(0xFFFF8A80)

/** Dates always in Spanish, like the rest of the app. */
internal val Spanish: java.util.Locale = java.util.Locale.forLanguageTag("es-ES")

/** Secondary text: the current content colour, a bit dimmer. */
@Composable
internal fun muted(): Color = LocalContentColor.current.copy(alpha = 0.72f)

/** A module screen: back arrow, title and a scrolling list of cards. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlusScreenScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: LazyListScope.() -> Unit
) {
    // Inside a tabbed screen (Progreso, Control de apps): its title, and the tabs on top.
    val tabbed = LocalTabbedScreen.current
    val shownTitle = tabbed?.first ?: title
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(shownTitle, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Atrás")
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = plusTopBarColor(),
                    scrolledContainerColor = plusTopBarColor()
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 4.dp,
                bottom = padding.calculateBottomPadding() + 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            tabbed?.let { (_, tabs) -> item(key = "tabs") { tabs() } }
            content()
        }
    }
}

/** Set by a tabbed screen: its title and its tab row, shown by the screen inside. */
internal val LocalTabbedScreen =
    androidx.compose.runtime.staticCompositionLocalOf<Pair<String, @Composable () -> Unit>?> { null }

/** One screen made of several, chosen with tabs on top (they keep their own content). */
@Composable
internal fun TabbedScreen(title: String, tabs: List<String>, initial: Int, page: @Composable (Int) -> Unit) {
    val tabState = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initial) }
    val tab = tabState.intValue
    val row: @Composable () -> Unit = {
        Row(
            Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { i, label ->
                androidx.compose.material3.FilterChip(
                    selected = tab == i,
                    onClick = { tabState.intValue = i },
                    label = { Text(label) }
                )
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalTabbedScreen provides (title to row)) {
        // A new key per tab so each page starts clean (its own state, scroll at the top).
        androidx.compose.runtime.key(tab) { page(tab) }
    }
}

/** A titled card holding setting rows; put [RowDivider] between rows. */
@Composable
internal fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = muted(),
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
        }
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = plusCardColor(), contentColor = LocalContentColor.current)
        ) {
            Column(content = content)
        }
    }
}

@Composable
internal fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = LocalContentColor.current.copy(alpha = 0.12f)
    )
}

@Composable
private fun TitleAndDescription(title: String, description: String?, enabled: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) LocalContentColor.current else muted().copy(alpha = 0.5f)
        )
        if (description != null) {
            Text(description, style = MaterialTheme.typography.bodySmall, color = muted())
        }
    }
}

@Composable
internal fun SwitchSetting(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    description: String? = null,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TitleAndDescription(title, description, enabled, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, colors = plusSwitchColors())
    }
}

/**
 * The fine-tuning of a group, folded away: the screen shows what matters and nothing is lost.
 * Remembered per [key] while the app runs.
 */
@Composable
internal fun ColumnScope.MoreOptions(
    key: String,
    label: String = "Más opciones",
    divider: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(key) { androidx.compose.runtime.mutableStateOf(false) }
    if (divider) RowDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { open = !open }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            if (open) "Ocultar" else label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        Icon(
            if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
    }
    if (open) {
        RowDivider()
        content()
    }
}

/** Switches that stay readable while locked: one that is on still looks on, only dimmer. */
@Composable
internal fun plusSwitchColors(): SwitchColors {
    val base = SwitchDefaults.colors()
    return SwitchDefaults.colors(
        disabledCheckedTrackColor = base.checkedTrackColor.copy(alpha = 0.45f),
        disabledCheckedThumbColor = base.checkedThumbColor.copy(alpha = 0.8f),
        disabledCheckedBorderColor = Color.Transparent
    )
}

/** A value changed with − and +, so any value fits (not only a few fixed ones). */
@Composable
internal fun StepperSetting(
    title: String,
    value: String,
    enabled: Boolean = true,
    description: String? = null,
    canDecrease: Boolean = true,
    canIncrease: Boolean = true,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TitleAndDescription(title, description, enabled, Modifier.weight(1f))
        IconButton(onClick = onDecrease, enabled = enabled && canDecrease) {
            Icon(Icons.Rounded.Remove, contentDescription = "Menos")
        }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = if (enabled) LocalContentColor.current else muted(),
            modifier = Modifier.widthIn(min = 64.dp)
        )
        IconButton(onClick = onIncrease, enabled = enabled && canIncrease) {
            Icon(Icons.Rounded.Add, contentDescription = "Más")
        }
    }
}

/** A setting with a few fixed values, shown as chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChoiceSetting(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    enabled: Boolean = true,
    description: String? = null,
    onSelect: (T) -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        TitleAndDescription(title, description, enabled, Modifier)
        FlowRow(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) },
                    enabled = enabled,
                    leadingIcon = if (isSelected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                    } else null
                )
            }
        }
    }
}

/** A setting whose value opens a picker: title on the left, value and arrow on the right. */
@Composable
internal fun ValueSetting(
    title: String,
    value: String,
    enabled: Boolean = true,
    description: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TitleAndDescription(title, description, enabled, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
    }
}

/** A checklist item: done or pending, what it is for, and a button to fix it. */
@Composable
internal fun ActionSetting(
    title: String,
    description: String,
    action: String,
    ok: Boolean?,
    enabled: Boolean = true,
    /** The quiet button's label once done ("Revisar", "Cambiar"…). */
    doneAction: String = "Revisar",
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (ok != null) {
            Icon(
                if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = if (ok) "Hecho" else "Pendiente",
                tint = if (ok) Ok else ErrorText,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        TitleAndDescription(title, description, true, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        if (ok == true) {
            // Already done: a quiet button, so the pending ones stand out.
            OutlinedButton(onClick = onAction, enabled = enabled) { Text(doneAction) }
        } else {
            val (container, content) = plusAccent()
            Button(
                onClick = onAction,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content)
            ) { Text(action) }
        }
    }
}

/** A short explanation under a card. */
@Composable
internal fun Note(text: String) {
    Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Rounded.Info,
            contentDescription = null,
            tint = muted(),
            modifier = Modifier.size(16.dp).padding(top = 2.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = muted())
    }
}

/** Shown while settings that could be used to escape the alarm are locked. */
@Composable
internal fun LockedBanner(alarm: Boolean = false) {
    val context = LocalContext.current
    val reason = remember { PlusPrefs(context).let { if (alarm) alarmLockReason(it) else lockReason(it) } }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Lock, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Ajustes protegidos", style = MaterialTheme.typography.titleSmall)
                Text(reason, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Why the settings are locked now, and until when. */
internal fun lockReason(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): String = when {
    prefs.ringingSince > 0 && now - prefs.ringingSince < 3 * 3_600_000L ->
        "La alarma está sonando o acaba de sonar. Se desbloquean al terminar."
    prefs.isWakeCheckPending(now) -> "Falta responder a «¿Sigues despierto?»."
    prefs.isRoutineLockActive(now) -> "Hay una rutina en marcha. Se desbloquean al acabarla."
    com.sweak.qralarm.plus.focus.Pomodoro.isFocus(prefs, now) && prefs.activeBlocks(now).all { it.schedule.trigger == com.sweak.qralarm.plus.focus.Pomodoro.TRIGGER } ->
        "Hay un pomodoro en marcha: se desbloquean al acabarlo, " +
            "a las ${com.sweak.qralarm.plus.sleep.Bedtime.timeLabel(prefs.focusPhaseEndsAt - prefs.clockOffset)}."
    prefs.isInBlockWindow(now) -> {
        val names = prefs.activeBlocks(now).joinToString(", ") { "«${it.schedule.name}»" }
        val end = AppBlocker.blockEnd(prefs, now)?.asReason()?.let { " Se desbloquean $it." }.orEmpty()
        "Hay un bloqueo de apps en marcha ($names).$end"
    }
    prefs.upcomingBlock(now) != null -> {
        val (schedule, at) = prefs.upcomingBlock(now)!!
        "El bloqueo «${schedule.name}» empieza a las ${com.sweak.qralarm.plus.sleep.Bedtime.timeLabel(at - prefs.clockOffset)}. " +
            "Los ajustes se bloquean un poco antes, para que no puedas quitarlo en el último momento."
    }
    else -> "Se acerca la alarma: así no puedes desactivarla medio dormido. Se desbloquean cuando la apagues."
}

/** Why the alarm's own settings are locked now (a block of apps does not lock them). */
internal fun alarmLockReason(prefs: PlusPrefs, now: Long = System.currentTimeMillis()): String = when {
    prefs.ringingSince > 0 && now - prefs.ringingSince < 3 * 3_600_000L ->
        "La alarma está sonando o acaba de sonar. Se desbloquean al terminar."
    prefs.isWakeCheckPending(now) -> "Falta responder a «¿Sigues despierto?»."
    prefs.isRoutineLockActive(now) -> "Hay una rutina en marcha. Se desbloquean al acabarla."
    else -> "Se acerca la alarma: puedes hacerla más fuerte, no más floja. Se desbloquean cuando la apagues."
}

/** An icon in a soft circle, for module rows. */
@Composable
internal fun IconBadge(icon: ImageVector, active: Boolean = true, size: Int = 40) {
    val content = LocalContentColor.current
    Box(
        modifier = Modifier
            .size(size.dp)
            .background(content.copy(alpha = if (active) 0.16f else 0.06f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) content else content.copy(alpha = 0.45f),
            modifier = Modifier.size((size * 0.55f).dp)
        )
    }
}

/** A module on the home screen: icon, name, current state and an arrow. */
@Composable
internal fun ModuleRow(icon: ImageVector, title: String, summary: String, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconBadge(icon, active)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = muted(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = muted())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initialMinute: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val state = rememberTimePickerState(
        initialHour = initialMinute / 60,
        initialMinute = initialMinute % 60,
        is24Hour = true
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(colors = dialogButtonColors(), onClick = { onSave(state.hour * 60 + state.minute) }) { Text("Guardar") } },
        dismissButton = { TextButton(colors = dialogButtonColors(), onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
internal fun VerticalSpace(height: Int) = Spacer(Modifier.height(height.dp))
