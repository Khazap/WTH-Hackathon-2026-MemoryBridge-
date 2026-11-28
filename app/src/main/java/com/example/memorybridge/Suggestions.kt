package com.example.memorybridge

import java.util.Calendar

/** C7: one optional, practical suggestion linked to a saved memory or a family member. Rule-based. */
object Suggestions {
    fun today(store: Store): String {
        val mems = store.memories()
        val people = store.people()
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val who = if (people.isEmpty()) null else people[day % people.size]
        if (mems.isNotEmpty()) {
            val m = mems[day % mems.size]
            val text = (m.title + " " + m.story).lowercase()
            val withWho = if (who != null) " with ${who.name}" else ""
            return when {
                "kopi" in text || "coffee" in text ->
                    "You enjoy making kopi. Would you like to make a cup$withWho this week?"
                "chicken rice" in text || "stall" in text || "cook" in text ->
                    "You used to cook for many people. Would you like to cook a simple recipe$withWho?"
                "wedding" in text || m.category == "Family" ->
                    "Remember \"${m.title}\"? Would you like to look at it together$withWho?"
                m.category == "Childhood" ->
                    "Would you like to tell ${who?.name ?: "someone"} about \"${m.title}\"?"
                else ->
                    "Would you like to talk about \"${m.title}\"${if (who != null) " and share it with ${who.name}" else ""}?"
            }
        }
        if (who != null) return "Would you like to call ${who.name} today?"
        return "Would you like to play a short game today?"
    }
}
