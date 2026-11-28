package com.example.memorybridge

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.padding

/** Caregiver "Activity" tab: simple usage counts (no scores, not clinical) + story appreciation (C6). */
@Composable
fun ActivityTab(store: Store) {
    var tick by remember { mutableIntStateOf(0) }
    val read = tick // re-read after a change
    Text("What ${store.getProfile("name") ?: "they"} has done (counts only, not a clinical measure)", fontSize = 18.sp)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            listOf(
                "talk" to "Messages sent in Talk to Me",
                "game_hawker" to "Hawker Centre opened",
                "kopitiam" to "Kopitiam Memory Shop completed orders",
                "game_match" to "Match the Pairs opened",
                "game_sequence" to "Remember the Order opened",
                "game_attention" to "Spot the Difference opened",
                "game_math" to "Sums opened",
                "game_words" to "Word Recall opened",
                "game_shop" to "Neighbourhood Shop opened",
                "game_kitchen" to "Home Kitchen opened",
                "game_garden" to "Garden opened",
                "game_move" to "Movement Memories opened",
                "memory" to "Memories viewed"
            ).forEach { (k, label) -> Text("$label: ${store.counter(k)}", fontSize = 18.sp) }
        }
    }
    Text("Recently completed activities", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    val events = store.activityEvents().take(20)
    if (events.isEmpty()) {
        Text("No completed-activity records yet.", fontSize = 18.sp)
    }
    events.forEach { e ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "${e.activity} — ${e.status}" + (e.score?.let { " ($it/4)" } ?: ""),
                    fontSize = 18.sp, fontWeight = FontWeight.Bold
                )
                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(e.completedAt)), fontSize = 14.sp)
                e.details?.let { Text(it, fontSize = 15.sp) }
            }
        }
    }
    Text("Stories shared (send appreciation)", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    val stories = store.memories().filter { it.category == "Stories" }
    if (stories.isEmpty() && read >= 0) Text("No stories saved yet. Stories saved from Talk to Me appear here.", fontSize = 18.sp)
    stories.forEach { s ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(s.title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(s.story, fontSize = 18.sp)
                Text("(Saved as their own account, not a verified fact.)", fontSize = 14.sp)
                val a = store.getProfile("appr_${s.id}")
                if (a != null) Text("❤️ Appreciation sent", fontSize = 18.sp)
                else OutlinedButton(onClick = {
                    store.setProfile("appr_${s.id}", "Thank you for sharing this. We love it!"); tick++
                }) { Text("❤️  Send appreciation", fontSize = 18.sp) }
            }
        }
    }
}
