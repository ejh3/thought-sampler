package dev.thoughtsampler

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dev.thoughtsampler.core.Csv
import dev.thoughtsampler.core.Hours
import dev.thoughtsampler.core.Results
import dev.thoughtsampler.core.Rules
import dev.thoughtsampler.core.Status
import dev.thoughtsampler.core.Study
import dev.thoughtsampler.ui.Choice
import dev.thoughtsampler.ui.Choices
import dev.thoughtsampler.ui.Guide
import dev.thoughtsampler.ui.Note
import dev.thoughtsampler.ui.ResultsView
import dev.thoughtsampler.ui.Screen
import dev.thoughtsampler.ui.Section
import dev.thoughtsampler.ui.Title
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun LocalDate.text() =
    format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")))

/** The shortest active hours that can be picked, in minutes. */
private const val MIN_HOURS = 2 * 60

class MainActivity : ComponentActivity() {
    /** Compose can't see changes in [Sampler], so whatever shows its state reads this to be redrawn. */
    private var version by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var guide by rememberSaveable { mutableStateOf(false) }
            if (guide) Guide { guide = false } else Home { guide = true }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
        waiting = lifecycleScope.launch { openWaitingPrompt() }
    }

    override fun onPause() {
        waiting?.cancel()
        super.onPause()
    }

    private var waiting: Job? = null

    /**
     * Someone opening the app with a prompt waiting most likely came to answer it. This screen can also
     * resume by itself when a prompt in front of it is put off, even under the lock screen.
     */
    private suspend fun openWaitingPrompt() {
        val app = application as App
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (app.justPutOff && !keyguard.isKeyguardLocked) return
        // When the phone is unlocked, this screen resumes slightly before the lock screen counts as gone.
        while (keyguard.isKeyguardLocked) delay(200)
        if (app.justPutOff) return
        sampler.openPrompt()?.takeIf { it.id != app.handled }?.let {
            app.handled = it.id
            startActivity(Sampler.surveyIntent(this, it.id))
        }
    }

    private fun refresh() {
        sampler.tick()
        version++
    }

    @Composable
    private fun Home(openGuide: () -> Unit) {
        // Keeps the screen honest while it stays open, for example when a prompt arrives.
        LaunchedEffect(Unit) { while (true) { delay(5_000); refresh() } }
        version
        val study = sampler.store.study
        Screen {
            Title(getString(R.string.app_name))
            sampler.openPrompt()?.let { p ->
                Button(
                    onClick = { startActivity(Sampler.surveyIntent(this@MainActivity, p.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(getString(R.string.answer_open, clockTime(Rules.deadline(p)))) }
            }
            when {
                study == null -> Setup(openGuide)
                sampler.finished -> Finished()
                else -> Running(study, openGuide)
            }
        }
    }

    @Composable
    private fun Setup(openGuide: () -> Unit) {
        var startDay by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
        var days by rememberSaveable { mutableIntStateOf(21) }
        var blockMinutes by rememberSaveable { mutableIntStateOf(60) }
        var week by rememberSaveable { mutableStateOf(Hours.encode(List(7) { Hours() })) }
        var confirm by rememberSaveable { mutableStateOf(false) }
        val date = LocalDate.parse(startDay)
        val study = Study(date, days, Hours.decode(week), blockMinutes)

        Permissions(showDone = true)
        Section("2. " + getString(R.string.setup_questions)) {
            Note(getString(R.string.setup_questions_note))
            OutlinedButton(onClick = openGuide) { Text(getString(R.string.how_to)) }
        }
        Section("3. " + getString(R.string.setup_try)) {
            Note(getString(R.string.setup_try_note))
            SoundSwitch()
            OutlinedButton(enabled = sampler.canNotify(), onClick = {
                sampler.practice()
                Toast.makeText(this@MainActivity, R.string.practice_coming, Toast.LENGTH_SHORT).show()
            }) { Text(getString(R.string.practice_send)) }
        }
        Section("4. " + getString(R.string.hours_title)) {
            Note(getString(R.string.hours_note))
            WeekEditor(study.week) { week = Hours.encode(it) }
        }
        Section("5. " + getString(R.string.setup_start)) {
            Stepper(getString(R.string.first_day), date.text(), getString(R.string.earlier), getString(R.string.later),
                { startDay = date.minusDays(1).toString() }.takeIf { date > LocalDate.now().plusDays(1) },
                { startDay = date.plusDays(1).toString() })
            Stepper(getString(R.string.study_length), getString(R.string.days_value, days), getString(R.string.fewer), getString(R.string.more),
                { days -= 1 }.takeIf { days > 7 }, { days += 1 }.takeIf { days < 60 })
            Note(getString(R.string.how_often))
            Choices {
                for (m in listOf(30, 60, 90, 120)) Choice(getString(R.string.every_min, m), blockMinutes == m) { blockMinutes = m }
            }
            Text(getString(R.string.schedule_summary, study.total, blockMinutes))
            if (study == Study(date)) Note(getString(R.string.schedule_default))
            if (study.total < 150) Note(getString(R.string.schedule_small))
            Note(getString(R.string.schedule_note))
            Button(
                enabled = sampler.canNotify() && study.total > 0,
                onClick = { confirm = true },
            ) { Text(getString(R.string.start_button)) }
        }
        if (confirm) Confirm(
            getString(R.string.confirm_start), getString(R.string.confirm_start_text, date.text(), days), getString(R.string.start),
            { confirm = false },
        ) { sampler.begin(study); refresh() }
    }

    @Composable
    private fun Running(study: Study, openGuide: () -> Unit) {
        var confirm by rememberSaveable { mutableStateOf(false) }
        val prompts = remember(version) { sampler.store.prompts().filter { !it.practice } }
        val day = sampler.today()!!

        Permissions(showDone = false)
        Sleep()
        Section(
            if (day < 0) getString(R.string.starts_on, study.startDate.text())
            else getString(R.string.day_of, (day + 1).coerceAtMost(study.days), study.days)
        ) {
            val done = prompts.filter { it.status != Status.SCHEDULED && it.status != Status.PROMPTED && it.status != Status.ASLEEP }
            val passed = prompts.count { it.status != Status.SCHEDULED }
            LinearProgressIndicator(progress = { passed.toFloat() / prompts.size.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
            Text(
                if (done.isEmpty()) getString(R.string.none_yet)
                else getString(R.string.answered_of, done.count { it.status == Status.ANSWERED }, done.size)
            )
            Note(getString(R.string.hidden_note))
        }
        ActiveHours(study, day)
        Section(getString(R.string.tools)) {
            OutlinedButton(onClick = openGuide) { Text(getString(R.string.how_to)) }
            SoundSwitch()
            ExportButton(getString(R.string.backup))
            Note(getString(R.string.backup_note))
            TextButton(onClick = { confirm = true }) { Text(getString(R.string.end_early)) }
        }
        if (confirm) Confirm(
            getString(R.string.confirm_end), getString(R.string.confirm_end_text), getString(R.string.end_study),
            { confirm = false },
        ) { sampler.endEarly(); refresh() }
    }

    @Composable
    private fun Sleep() {
        version
        fun sleep(until: Long) { sampler.sleep(until); refresh() }
        val now = System.currentTimeMillis()
        sampler.sleepingUntil?.let { until ->
            Section(getString(R.string.sleeping, dayTime(until))) {
                Note(getString(R.string.sleeping_note))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { sampler.wake(); refresh() }) { Text(getString(R.string.sleep_awake)) }
                    OutlinedButton(onClick = { sleep(until + Sampler.HOUR) }) { Text(getString(R.string.sleep_more)) }
                }
            }
            return
        }
        val morning = sampler.nextStart()?.takeIf { sampler.today()!! >= 0 } ?: return
        Section(getString(R.string.sleep_tile)) {
            Button(onClick = { sleep(morning) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(getString(R.string.sleep_button)) }
            Note(getString(R.string.sleep_note, dayTime(morning)))
            Note(getString(R.string.sleep_nap))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { sleep(now + Sampler.HOUR) }) { Text(getString(R.string.sleep_1h)) }
                OutlinedButton(onClick = { sleep(now + 2 * Sampler.HOUR) }) { Text(getString(R.string.sleep_2h)) }
            }
            Note(getString(R.string.tile_note))
        }
    }

    @Composable
    private fun ActiveHours(study: Study, day: Int) = Section(getString(R.string.hours_title)) {
        /** The edited week, or null while just showing today's hours. */
        var draft by rememberSaveable { mutableStateOf<String?>(null) }
        if (day in 0 until study.days) {
            val h = study.hours(day)
            Text(if (h == null) getString(R.string.hours_today_off) else getString(R.string.hours_today, clock(h.start), clock(h.end)))
        }
        val edit = draft
        if (edit == null) {
            study.week.forEachIndexed { i, h ->
                if (study.week.distinct().size > 1) Note("${weekday(i)}: ${h?.let { "${clock(it.start)} – ${clock(it.end)}" } ?: getString(R.string.hours_off)}")
                else if (i == 0 && h != null) Note("${getString(R.string.every_day)}: ${clock(h.start)} – ${clock(h.end)}")
            }
            OutlinedButton(onClick = { draft = Hours.encode(study.week) }) { Text(getString(R.string.hours_change)) }
        } else {
            val week = Hours.decode(edit)
            WeekEditor(week) { draft = Hours.encode(it) }
            Note(getString(R.string.hours_change_note))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = week.any { it != null }, onClick = {
                    if (week != study.week) sampler.changeHours(week)
                    draft = null
                    refresh()
                }) { Text(getString(R.string.save)) }
                TextButton(onClick = { draft = null }) { Text(getString(R.string.cancel)) }
            }
        }
    }

    /** A time of day in the phone's clock style. */
    private fun clock(minutes: Int): String = DateFormat.getTimeFormat(this).run {
        timeZone = TimeZone.getTimeZone("UTC")
        format(Date(minutes * 60_000L))
    }

    private fun weekday(i: Int) = DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT_STANDALONE, Locale.getDefault())

    @Composable
    private fun WeekEditor(week: List<Hours?>, set: (List<Hours?>) -> Unit) {
        var byDay by rememberSaveable { mutableStateOf(week.distinct().size > 1) }
        Choices {
            Choice(getString(R.string.hours_same), !byDay) {
                byDay = false
                (week.firstNotNullOfOrNull { it } ?: Hours()).let { h -> set(List(7) { h }) }
            }
            Choice(getString(R.string.hours_by_day), byDay) { byDay = true }
        }
        if (!byDay) week[0]?.let { h -> HoursRow(getString(R.string.every_day), h) { new -> set(List(7) { new }) } }
        else week.forEachIndexed { i, h ->
            fun change(new: Hours?) = set(week.toMutableList().also { it[i] = new })
            HoursRow(weekday(i), h, onSwitch = { on -> change(if (on) week.firstNotNullOfOrNull { it } ?: Hours() else null) }, ::change)
        }
    }

    @Composable
    private fun HoursRow(name: String, h: Hours?, onSwitch: ((Boolean) -> Unit)? = null, set: (Hours) -> Unit) =
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f))
            if (h == null) Note(getString(R.string.hours_off)) else {
                TimeMenu("$name, ${getString(R.string.hours_starts)}", h.start, Hours.DAY_BREAK..20 * 60) { set(Hours(it, h.end.coerceAtLeast(it + MIN_HOURS))) }
                Text(getString(R.string.hours_to))
                TimeMenu("$name, ${getString(R.string.hours_ends)}", h.end, h.start + MIN_HOURS..Hours.LATEST) { set(Hours(h.start, it)) }
            }
            if (onSwitch != null) Switch(h != null, onSwitch, Modifier.semantics { contentDescription = name })
        }

    @Composable
    private fun TimeMenu(label: String, value: Int, choices: IntRange, pick: (Int) -> Unit) {
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(
                onClick = { open = true }, Modifier.semantics { contentDescription = "$label ${clock(value)}" },
                contentPadding = PaddingValues(horizontal = 10.dp),
            ) { Text(clock(value)) }
            DropdownMenu(open, { open = false }) {
                for (m in choices step 60) DropdownMenuItem({ Text(clock(m)) }, { open = false; pick(m) })
            }
        }
    }

    @Composable
    private fun Finished() {
        var confirm by rememberSaveable { mutableStateOf(false) }
        Text(getString(if (sampler.store.endedEarly) R.string.ended_early else R.string.complete))
        val results = remember(version) { Results(sampler.store.prompts()) }
        ExportButton(getString(R.string.export))
        if (results.notes.isNotEmpty()) ExportButton(getString(R.string.export_no_notes), notes = false)
        ResultsView(results)
        TextButton(onClick = { confirm = true }) { Text(getString(R.string.start_over)) }
        if (confirm) Confirm(
            getString(R.string.confirm_delete), getString(R.string.confirm_delete_text), getString(R.string.delete),
            { confirm = false },
        ) { sampler.reset(); refresh() }
    }

    @SuppressLint("BatteryLife") // Prompts must arrive on time while the phone is idle.
    @Composable
    private fun Permissions(showDone: Boolean) {
        version
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
            refresh()
        }
        val app = Uri.parse("package:$packageName")
        val notify = sampler.canNotify()
        val exact = sampler.canSetExactAlarms()
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        val wake = sampler.canWakeScreen()
        val dnd = sampler.canOverrideDnd()
        if (notify && exact && battery && wake && dnd && !showDone) return

        Section(if (showDone) "1. " + getString(R.string.perm_title) else getString(R.string.perm_problem)) {
            if (notify) Note(getString(R.string.perm_notify_ok)) else Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }) { Text(getString(R.string.perm_notify)) }
            if (!exact) Button(onClick = { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)) }) {
                Text(getString(R.string.perm_exact))
            }
            if (wake) Note(getString(R.string.perm_wake_ok)) else Button(onClick = {
                if (Build.VERSION.SDK_INT >= 34) startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app))
            }) { Text(getString(R.string.perm_wake)) }
            if (dnd) Note(getString(R.string.perm_dnd_ok)) else {
                Button(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }) {
                    Text(getString(R.string.perm_dnd))
                }
                Note(getString(R.string.perm_dnd_note))
            }
            if (battery) Note(getString(R.string.perm_battery_ok)) else Button(onClick = {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
            }) { Text(getString(R.string.perm_battery)) }
        }
    }

    @Composable
    private fun SoundSwitch() = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        version
        Column(Modifier.weight(1f)) {
            Text(getString(R.string.sound_title))
            Note(getString(R.string.sound_note))
        }
        Switch(
            sampler.store.sound, { sampler.store.sound = it; version++ },
            Modifier.semantics { contentDescription = getString(R.string.sound_title) },
        )
    }

    @Composable
    private fun ExportButton(label: String, notes: Boolean = true) {
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                val message = runCatching {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Csv.write(sampler.store.prompts(), notes).toByteArray()) }
                }.fold({ getString(R.string.saved) }, { getString(R.string.save_failed, it.message ?: "") })
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
        OutlinedButton(onClick = { save.launch("thought-samples-${LocalDate.now()}.csv") }) { Text(label) }
    }
}

@Composable
private fun Stepper(label: String, value: String, less: String, more: String, down: (() -> Unit)?, up: (() -> Unit)?) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Note(label); Text(value) }
        OutlinedButton({ down?.invoke() }, Modifier.semantics { contentDescription = "$label: $less" }, enabled = down != null) { Text(less) }
        OutlinedButton({ up?.invoke() }, Modifier.semantics { contentDescription = "$label: $more" }, enabled = up != null) { Text(more) }
    }

@Composable
private fun Confirm(title: String, text: String, yes: String, close: () -> Unit, action: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { close(); action() }) { Text(yes) } },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
)
