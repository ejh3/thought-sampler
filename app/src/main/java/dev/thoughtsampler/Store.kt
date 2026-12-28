package dev.thoughtsampler

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import dev.thoughtsampler.core.Answer
import dev.thoughtsampler.core.Company
import dev.thoughtsampler.core.Dominant
import dev.thoughtsampler.core.Hours
import dev.thoughtsampler.core.Prompt
import dev.thoughtsampler.core.Recall
import dev.thoughtsampler.core.Status
import dev.thoughtsampler.core.Study
import java.time.LocalDate

/** All persistent state. Everything stays in the app's private storage. */
class Store(context: Context) : SQLiteOpenHelper(context, "samples.db", null, 2) {
    private val prefs = context.getSharedPreferences("study", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE prompt(
                id INTEGER PRIMARY KEY AUTOINCREMENT, practice INTEGER NOT NULL, day INTEGER NOT NULL,
                block INTEGER NOT NULL, scheduled_at INTEGER NOT NULL, zone TEXT NOT NULL, status TEXT NOT NULL,
                delivered_at INTEGER, opened_at INTEGER, submitted_at INTEGER, dnd INTEGER,
                recall TEXT, recall_s INTEGER, past INTEGER, present INTEGER, future INTEGER, atemporal INTEGER,
                dominant TEXT, company TEXT, note TEXT)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("ALTER TABLE prompt ADD COLUMN note TEXT")
    }

    var study: Study?
        get() = prefs.getString("start", null)?.let {
            // Before version 2 a study had one window, stored as its start and number of one-hour blocks.
            val old = prefs.getInt("minute", 480).let { m -> Hours(m, m + prefs.getInt("blocks", 14) * 60) }
            Study(
                LocalDate.parse(it), prefs.getInt("days", 21),
                prefs.getString("week", null)?.let(Hours::decode) ?: List(7) { old },
                prefs.getInt("block_minutes", 60),
                prefs.getString("old_week", null)?.let(Hours::decode), prefs.getInt("week_from", 0),
            )
        }
        set(s) = prefs.edit().run {
            // Starting over keeps the settings and forgets only the study.
            listOf("start", "minute", "days", "blocks", "week", "block_minutes", "old_week", "week_from").forEach { remove(it) }
            if (s == null) listOf("ended", "zone", "sleep_from", "sleep_until").forEach { remove(it) }
            else {
                putString("start", s.startDate.toString()).putInt("days", s.days)
                putString("week", Hours.encode(s.week)).putInt("block_minutes", s.blockMinutes)
                s.oldWeek?.let { putString("old_week", Hours.encode(it)) }
                putInt("week_from", s.weekFrom)
            }
            check(commit())
        }

    /** The latest stretch of sleep. Prompts in it are not sent. */
    var sleep: LongRange
        get() = prefs.getLong("sleep_from", 0) until prefs.getLong("sleep_until", 0)
        set(v) = check(prefs.edit().putLong("sleep_from", v.first).putLong("sleep_until", v.last + 1).commit())

    /** Set when the study was ended early. */
    var endedEarly: Boolean
        get() = prefs.getBoolean("ended", false)
        set(v) = check(prefs.edit().putBoolean("ended", v).commit())

    /** Whether a prompt nobody has reacted to starts to sound after the buzz. */
    var sound: Boolean
        get() = prefs.getBoolean("late_sound", true)
        set(v) = check(prefs.edit().putBoolean("late_sound", v).commit())

    /** The zone the pending schedule was drawn in. */
    var zone: String?
        get() = prefs.getString("zone", null)
        set(v) = check(prefs.edit().putString("zone", v).commit())

    fun prompts(): List<Prompt> =
        readableDatabase.query("prompt", null, null, null, null, null, "scheduled_at").use { c ->
            buildList { while (c.moveToNext()) add(read(c)) }
        }

    fun prompt(id: Long): Prompt? =
        readableDatabase.query("prompt", null, "id=?", arrayOf("$id"), null, null, null)
            .use { if (it.moveToFirst()) read(it) else null }

    fun insert(practice: Boolean, day: Int, block: Int, at: Long, zone: String): Long =
        writableDatabase.insertOrThrow("prompt", null, ContentValues().apply {
            put("practice", practice); put("day", day); put("block", block)
            put("scheduled_at", at); put("zone", zone); put("status", Status.SCHEDULED.name)
        })

    fun transaction(body: () -> Unit) = writableDatabase.run {
        beginTransaction()
        try { body(); setTransactionSuccessful() } finally { endTransaction() }
    }

    fun delivered(id: Long, at: Long, dnd: Boolean) = update(id) {
        put("status", Status.PROMPTED.name); put("delivered_at", at); put("dnd", dnd)
    }

    fun opened(id: Long, at: Long) = update(id) { put("opened_at", at) }
    fun status(id: Long, status: Status) = update(id) { put("status", status.name) }

    fun noRecall(id: Long, at: Long) = update(id) {
        put("status", Status.NO_RECALL.name); put("submitted_at", at)
    }

    fun answered(id: Long, at: Long, a: Answer) = update(id) {
        put("status", Status.ANSWERED.name); put("submitted_at", at)
        put("recall", a.recall.name); put("recall_s", a.recallSeconds)
        put("past", a.past); put("present", a.present); put("future", a.future); put("atemporal", a.atemporal)
        put("dominant", a.dominant.name); put("company", a.company.name)
        put("note", a.note)
    }

    fun deleteScheduled(fromDay: Int = 0) =
        writableDatabase.delete("prompt", "status=? AND practice=0 AND day>=?", arrayOf(Status.SCHEDULED.name, "$fromDay"))
    fun deleteAll() = writableDatabase.delete("prompt", null, null)

    private fun update(id: Long, values: ContentValues.() -> Unit) {
        writableDatabase.update("prompt", ContentValues().apply(values), "id=?", arrayOf("$id"))
    }

    private fun read(c: Cursor): Prompt {
        fun i(name: String) = c.getColumnIndexOrThrow(name)
        fun long(name: String) = i(name).let { if (c.isNull(it)) null else c.getLong(it) }
        fun str(name: String): String? = c.getString(i(name))
        fun bool(name: String) = long(name) == 1L
        return Prompt(
            id = long("id")!!, practice = bool("practice"), day = long("day")!!.toInt(), block = long("block")!!.toInt(),
            scheduledAt = long("scheduled_at")!!, zone = str("zone")!!, status = Status.valueOf(str("status")!!),
            deliveredAt = long("delivered_at"), openedAt = long("opened_at"), submittedAt = long("submitted_at"),
            dnd = long("dnd")?.let { it == 1L },
            answer = str("recall")?.let {
                Answer(
                    Recall.valueOf(it), long("recall_s")?.toInt(), bool("past"), bool("present"), bool("future"),
                    bool("atemporal"), Dominant.valueOf(str("dominant")!!), Company.valueOf(str("company")!!), str("note"),
                )
            },
        )
    }
}
