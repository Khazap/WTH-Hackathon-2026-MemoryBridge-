package com.example.memorybridge

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Memory(val id: Long, val category: String, val title: String, val story: String, val photoUri: String? = null)
data class Person(
    val id: Long,
    val name: String,
    val relation: String,
    val note: String,
    val photoUri: String? = null,
    val phone: String? = null
)

/** Caregiver-managed daily item: routine, reminder, or appointment. No invented data. */
data class Reminder(
    val id: Long,
    val kind: String,
    val title: String,
    val detail: String,
    val dateTime: String? = null
)

/** Completed-activity record for caregiver visibility. Usage information only, never a clinical measure. */
data class ActivityEvent(
    val id: Long,
    val activity: String,
    val completedAt: Long,
    val score: Int?,
    val status: String,
    val details: String?
)

val CATEGORIES = listOf("Childhood", "Working life", "Family", "Hobbies", "Stories")
val REMINDER_KINDS = listOf("routine", "reminder", "appointment")

/**
 * Local storage (SQLite on the device). Online AI receives bounded retrieved text only after
 * explicit session consent; the database itself never leaves the device.
 * First launch is seeded with a fictional demo persona (Mr Tan) so the app can be demonstrated.
 * The caregiver can edit or delete everything in Caregiver mode.
 */
class Store(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "memorybridge.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE profile(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE memory(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "category TEXT NOT NULL, title TEXT NOT NULL, story TEXT NOT NULL, photo_uri TEXT)"
        )
        db.execSQL(
            "CREATE TABLE person(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, relation TEXT NOT NULL, note TEXT NOT NULL, photo_uri TEXT, phone TEXT)"
        )
        db.execSQL(
            "CREATE TABLE reminder(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "kind TEXT NOT NULL, title TEXT NOT NULL, detail TEXT NOT NULL, date_time TEXT)"
        )
        db.execSQL(
            "CREATE TABLE activity_event(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "activity TEXT NOT NULL, completed_at INTEGER NOT NULL, score INTEGER, " +
                "status TEXT NOT NULL, details TEXT)"
        )
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE memory ADD COLUMN photo_uri TEXT")
            db.execSQL("ALTER TABLE person ADD COLUMN photo_uri TEXT")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE person ADD COLUMN phone TEXT")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS reminder(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "kind TEXT NOT NULL, title TEXT NOT NULL, detail TEXT NOT NULL, date_time TEXT)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS activity_event(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                    "activity TEXT NOT NULL, completed_at INTEGER NOT NULL, score INTEGER, " +
                    "status TEXT NOT NULL, details TEXT)"
            )
        }
    }

    private fun seed(db: SQLiteDatabase) {
        fun p(k: String, v: String) = db.insert("profile", null, ContentValues().apply { put("k", k); put("v", v) })
        fun m(c: String, t: String, s: String) = db.insert("memory", null, ContentValues().apply {
            put("category", c); put("title", t); put("story", s)
        })
        fun f(n: String, r: String, note: String) = db.insert("person", null, ContentValues().apply {
            put("name", n); put("relation", r); put("note", note)
        })
        p("name", "Mr Tan")
        p("occupation", "retired hawker")
        p("language", "English")
        p("pin", "1234")
        m("Working life", "My chicken rice stall", "I ran a chicken rice stall at the hawker centre for thirty years. I woke up at four every morning to prepare the chicken.")
        m("Hobbies", "Making kopi", "I love making kopi. I pour it from a height so it cools a little and gets a nice froth.")
        m("Family", "Mei Ling's wedding", "My daughter Mei Ling got married on a sunny day. The whole family ate together.")
        m("Childhood", "Kampong days", "When I was a boy we lived in a kampong. We played with spinning tops and caught fish in the stream.")
        f("Mei Ling", "daughter", "She visits on Sundays and brings kaya toast.")
        f("Xiao Hui", "granddaughter", "She loves drawing and calls on Friday evenings.")
    }

    // ---- profile ----
    fun getProfile(key: String): String? =
        readableDatabase.rawQuery("SELECT v FROM profile WHERE k=?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    fun setProfile(key: String, value: String) {
        writableDatabase.insertWithOnConflict(
            "profile", null,
            ContentValues().apply { put("k", key); put("v", value) },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    // ---- activity log (counts only, no scores) ----
    fun counter(key: String): Int = getProfile("log_$key")?.toIntOrNull() ?: 0
    fun bump(key: String) { setProfile("log_$key", (counter(key) + 1).toString()) }
    fun zh(): Boolean = getProfile("language") == "中文"

    /** Read a fresh snapshot for retrieval. Call this away from the UI thread. */
    fun personalSnapshot(): PersonalSnapshot = PersonalSnapshot(
        name = getProfile("name"),
        occupation = getProfile("occupation"),
        language = getProfile("language") ?: "English",
        memories = memories(),
        people = people()
    )

    // ---- memories ----
    fun memories(): List<Memory> =
        readableDatabase.rawQuery("SELECT id,category,title,story,photo_uri FROM memory ORDER BY id", null).use { c ->
            val out = mutableListOf<Memory>()
            while (c.moveToNext()) out.add(Memory(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
            out
        }

    fun addMemory(category: String, title: String, story: String, photoUri: String? = null) {
        writableDatabase.insert("memory", null, ContentValues().apply {
            put("category", category); put("title", title); put("story", story); put("photo_uri", photoUri)
        })
    }

    fun updateMemory(id: Long, category: String, title: String, story: String, photoUri: String?) {
        writableDatabase.update("memory", ContentValues().apply {
            put("category", category); put("title", title); put("story", story); put("photo_uri", photoUri)
        }, "id=?", arrayOf(id.toString()))
    }

    fun deleteMemory(id: Long) {
        writableDatabase.delete("memory", "id=?", arrayOf(id.toString()))
    }

    // ---- family ----
    fun people(): List<Person> =
        readableDatabase.rawQuery("SELECT id,name,relation,note,photo_uri,phone FROM person ORDER BY id", null).use { c ->
            val out = mutableListOf<Person>()
            while (c.moveToNext()) out.add(
                Person(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5))
            )
            out
        }

    fun addPerson(name: String, relation: String, note: String, photoUri: String? = null, phone: String? = null) {
        writableDatabase.insert("person", null, ContentValues().apply {
            put("name", name); put("relation", relation); put("note", note); put("photo_uri", photoUri); put("phone", phone)
        })
    }

    fun updatePerson(
        id: Long,
        name: String,
        relation: String,
        note: String,
        photoUri: String?,
        phone: String? = null
    ) {
        writableDatabase.update(
            "person", ContentValues().apply {
                put("name", name); put("relation", relation); put("note", note)
                put("photo_uri", photoUri); put("phone", phone)
            }, "id=?", arrayOf(id.toString())
        )
    }

    fun deletePerson(id: Long) {
        writableDatabase.delete("person", "id=?", arrayOf(id.toString()))
    }

    // ---- reminders, routines and appointments (caregiver-managed, never invented) ----
    fun reminders(): List<Reminder> =
        readableDatabase.rawQuery("SELECT id,kind,title,detail,date_time FROM reminder ORDER BY id", null).use { c ->
            val out = mutableListOf<Reminder>()
            while (c.moveToNext()) out.add(
                Reminder(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))
            )
            out
        }

    fun addReminder(kind: String, title: String, detail: String, dateTime: String? = null): Long =
        writableDatabase.insert(
            "reminder", null,
            ContentValues().apply {
                put("kind", kind); put("title", title); put("detail", detail); put("date_time", dateTime)
            }
        )

    fun updateReminder(id: Long, kind: String, title: String, detail: String, dateTime: String?) {
        writableDatabase.update(
            "reminder", ContentValues().apply {
                put("kind", kind); put("title", title); put("detail", detail); put("date_time", dateTime)
            }, "id=?", arrayOf(id.toString())
        )
    }

    fun deleteReminder(id: Long) {
        writableDatabase.delete("reminder", "id=?", arrayOf(id.toString()))
    }

    // ---- completed-activity history (usage record only, never a clinical measure) ----
    fun recordActivity(activity: String, score: Int? = null, status: String = "completed", details: String? = null): Long =
        writableDatabase.insert(
            "activity_event", null,
            ContentValues().apply {
                put("activity", activity); put("completed_at", System.currentTimeMillis())
                put("score", score); put("status", status); put("details", details)
            }
        )

    fun activityEvents(): List<ActivityEvent> =
        readableDatabase.rawQuery(
            "SELECT id,activity,completed_at,score,status,details FROM activity_event ORDER BY completed_at DESC",
            null
        ).use { c ->
            val out = mutableListOf<ActivityEvent>()
            while (c.moveToNext()) out.add(
                ActivityEvent(
                    c.getLong(0), c.getString(1), c.getLong(2),
                    if (c.isNull(3)) null else c.getInt(3),
                    c.getString(4), c.getString(5)
                )
            )
            out
        }
}
