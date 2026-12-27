package dev.thoughtsampler

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.thoughtsampler.core.Csv
import dev.thoughtsampler.core.Results
import dev.thoughtsampler.core.Status
import dev.thoughtsampler.core.Study
import dev.thoughtsampler.ui.Guide
import dev.thoughtsampler.ui.Note
import dev.thoughtsampler.ui.ResultsView
import dev.thoughtsampler.ui.Screen
import dev.thoughtsampler.ui.Section
import dev.thoughtsampler.ui.Title
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val dayFormat = DateTimeFormatter.ofPattern("EEE, MMM d")
private val hourFormat = DateTimeFormatter.ofPattern("h a")

class MainActivity : ComponentActivity() {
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
            Title("Thought Sampler")
            sampler.openPrompt()?.let { p ->
                Button(
                    onClick = { startActivity(Sampler.surveyIntent(this@MainActivity, p.id)) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Answer the open prompt") }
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
        var hour by rememberSaveable { mutableIntStateOf(8) }
        var confirm by rememberSaveable { mutableStateOf(false) }
        val date = LocalDate.parse(startDay)
        val start = LocalTime.of(hour, 0)

        Permissions(showDone = true)
        Section("2. Learn the questions") {
            Note("Read what counts as a memory and try five examples. It takes about two minutes.")
            OutlinedButton(onClick = openGuide) { Text("How to answer") }
        }
        Section("3. Try a prompt") {
            Note("Sends one practice prompt in 10 seconds. Lock your phone to test it properly. Practice is never counted.")
            SoundSwitch()
            OutlinedButton(enabled = sampler.canNotify(), onClick = {
                sampler.practice()
                Toast.makeText(this@MainActivity, "Coming in 10 seconds", Toast.LENGTH_SHORT).show()
            }) { Text("Send practice prompt") }
        }
        Section("4. Start the study") {
            Text("21 days, 14 prompts a day, one at a random time in each hour.")
            Stepper("First day", date.format(dayFormat),
                { startDay = date.minusDays(1).toString() }.takeIf { date > LocalDate.now().plusDays(1) },
                { startDay = date.plusDays(1).toString() })
            Stepper("Daily window", "${start.format(hourFormat)} to ${start.plusHours(14).format(hourFormat)}",
                { hour -= 1 }.takeIf { hour > 4 }, { hour += 1 }.takeIf { hour < 14 })
            Note("Pick a first day when you'll be in your normal routine, and hours when you're usually awake. These are fixed once you start.")
            Button(enabled = sampler.canNotify(), onClick = { confirm = true }) { Text("Start study") }
        }
        if (confirm) Confirm(
            "Start the study?", "Prompts begin ${date.format(dayFormat)}. Results stay hidden until all 21 days are done.", "Start",
            { confirm = false },
        ) { sampler.begin(Study(date, hour * 60)); refresh() }
    }

    @Composable
    private fun Running(study: Study, openGuide: () -> Unit) {
        var confirm by rememberSaveable { mutableStateOf(false) }
        val prompts = remember(version) { sampler.store.prompts().filter { !it.practice } }
        val day = ChronoUnit.DAYS.between(study.startDate, LocalDate.now()).toInt()

        Permissions(showDone = false)
        Section(
            if (day < 0) "Starts ${study.startDate.format(dayFormat)}"
            else "Day ${(day + 1).coerceAtMost(study.days)} of ${study.days}"
        ) {
            val done = prompts.count { it.status != Status.SCHEDULED && it.status != Status.PROMPTED }
            val answered = prompts.count { it.status == Status.ANSWERED }
            LinearProgressIndicator(progress = { done.toFloat() / study.total }, modifier = Modifier.fillMaxWidth())
            Text(if (done == 0) "No prompts yet." else "$answered of $done prompts answered.")
            Note("Prompt times and results stay hidden until the study ends.")
        }
        Section("Tools") {
            OutlinedButton(onClick = openGuide) { Text("How to answer") }
            SoundSwitch()
            ExportButton("Back up raw data")
            Note("A backup holds your individual answers, so save it without opening it. Uninstalling the app deletes its data.")
            TextButton(onClick = { confirm = true }) { Text("End study early") }
        }
        if (confirm) Confirm(
            "End the study now?", "No more prompts will come and your results will be shown. This can't be undone.", "End study",
            { confirm = false },
        ) { sampler.endEarly(); refresh() }
    }

    @Composable
    private fun Finished() {
        var confirm by rememberSaveable { mutableStateOf(false) }
        Text(if (sampler.store.endedEarly) "You ended the study early." else "The study is complete.")
        ExportButton("Export data as CSV")
        ResultsView(remember(version) { Results(sampler.store.prompts()) })
        TextButton(onClick = { confirm = true }) { Text("Delete data and start over") }
        if (confirm) Confirm(
            "Delete everything?", "All answers will be erased. Export the CSV first if you want to keep them.", "Delete",
            { confirm = false },
        ) { sampler.reset(); refresh() }
    }

    @SuppressLint("BatteryLife") // Prompts must arrive on time while the phone is idle.
    @Composable
    private fun Permissions(showDone: Boolean) {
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

        Section(if (showDone) "1. Allow prompts to reach you" else "Prompts may not reach you") {
            if (notify) Note("✓ Notifications are on") else Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }) { Text("Allow notifications") }
            if (!exact) Button(onClick = { startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)) }) {
                Text("Allow exact timing")
            }
            if (wake) Note("✓ Prompts can wake the screen") else Button(onClick = {
                if (Build.VERSION.SDK_INT >= 34) startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app))
            }) { Text("Let prompts wake the screen") }
            if (dnd) Note("✓ Prompts come through Do Not Disturb") else {
                Button(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }) {
                    Text("Come through Do Not Disturb")
                }
                Note("Pick Thought Sampler in the list. Without this, a mode that blocks alarms also blocks prompts.")
            }
            if (battery) Note("✓ Battery saving won't delay prompts") else Button(onClick = {
                startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app))
            }) { Text("Stop battery saving from delaying prompts") }
        }
    }

    @Composable
    private fun SoundSwitch() = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Sound if I don't react")
            Note("After 30 seconds of buzzing, plays your alarm sound for up to 30 more. It uses alarm volume, even in vibrate mode. Turn it off before meetings.")
        }
        Switch(
            sampler.store.sound, { sampler.store.sound = it; version++ },
            Modifier.semantics { contentDescription = "Sound if I don't react" },
        )
    }

    @Composable
    private fun ExportButton(label: String) {
        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                val message = runCatching {
                    contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Csv.write(sampler.store.prompts()).toByteArray()) }
                }.fold({ "Saved" }, { "Could not save the file: ${it.message}" })
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
        OutlinedButton(onClick = { save.launch("thought-samples-${LocalDate.now()}.csv") }) { Text(label) }
    }
}

@Composable
private fun Stepper(label: String, value: String, down: (() -> Unit)?, up: (() -> Unit)?) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Note(label); Text(value) }
        OutlinedButton({ down?.invoke() }, Modifier.semantics { contentDescription = "$label earlier" }, enabled = down != null) { Text("Earlier") }
        OutlinedButton({ up?.invoke() }, Modifier.semantics { contentDescription = "$label later" }, enabled = up != null) { Text("Later") }
    }

@Composable
private fun Confirm(title: String, text: String, yes: String, close: () -> Unit, action: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { close(); action() }) { Text(yes) } },
    dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
)
