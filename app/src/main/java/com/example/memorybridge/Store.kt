package com.example.memorybridge

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class Memory(val id: Long, val category: String, val title: String, val story: String, val photoUri: String? = null)
data class Person(val id: Long, val name: String, val relation: String, val note: String, val photoUri: String? = null)

val CATEGORIES = listOf("Childhood", "Working life", "Family", "Hobbies", "Stories")

/**
 * Local storage (SQLite on the device). Online AI receives bounded retrieved text only after
 * explicit session consent; the database itself never leaves the device.
 * First launch is seeded with a fictional demo persona (Mr Tan) so the app can be demonstrated.
 * The caregiver can edit or delete everything in Caregiver mode.
 */
class Store(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "memorybridge.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE profile(k TEXT PRIMARY KEY, v TEXT NOT NULL)")
        db.execSQL(
            "CREATE TABLE memory(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "category TEXT NOT NULL, title TEXT NOT NULL, story TEXT NOT NULL, photo_uri TEXT)"
        )
        db.execSQL(
            "CREATE TABLE person(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, relation TEXT NOT NULL, note TEXT NOT NULL, photo_uri TEXT)"
        )
        seed(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE memory ADD COLUMN photo_uri TEXT")
            db.execSQL("ALTER TABLE person ADD COLUMN photo_uri TEXT")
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
        readableDatabase.rawQuery("SELECT id,name,relation,note,photo_uri FROM person ORDER BY id", null).use { c ->
            val out = mutableListOf<Person>()
            while (c.moveToNext()) out.add(Person(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4)))
            out
        }

    fun addPerson(name: String, relation: String, note: String, photoUri: String? = null) {
        writableDatabase.insert("person", null, ContentValues().apply {
            put("name", name); put("relation", relation); put("note", note); put("photo_uri", photoUri)
        })
    }

    fun updatePerson(id: Long, name: String, relation: String, note: String, photoUri: String?) {
        writableDatabase.update("person", ContentValues().apply {
            put("name", name); put("relation", relation); put("note", note); put("photo_uri", photoUri)
        }, "id=?", arrayOf(id.toString()))
    }

    fun deletePerson(id: Long) {
        writableDatabase.delete("person", "id=?", arrayOf(id.toString()))
    }
}
