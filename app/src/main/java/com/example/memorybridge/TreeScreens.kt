package com.example.memorybridge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// C5: Life Memory Tree. My Life -> branch -> memory. One branch open at a time.
// ---------------------------------------------------------------------------
@Composable
fun MemoriesScreen(store: Store, onBack: () -> Unit) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    val all = remember { store.memories() }
    var open by remember { mutableStateOf<String?>(null) }
    var memory by remember { mutableStateOf<Memory?>(null) }
    val m = memory

    if (m != null) {
        ScreenScaffold(m.title, onBack = { memory = null }) {
            LocalPhoto(m.photoUri, "Photo for ${m.title}")
            BigText(m.story)
            val appr = store.getProfile("appr_${m.id}")
            if (appr != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Favorite, contentDescription = null, tint = MemoryKakiColors.Coral)
                Text("  Your family loved this story: $appr", fontSize = 20.sp)
            }
            Button(onClick = { speak(m.story) }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
                IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Read it to me", 22.sp)
            }
        }
        return
    }
    ScreenScaffold(if (store.zh()) "我的回忆" else "My Memories", onBack) {
        BigText("Choose a part of your life to look back on.")
        CATEGORIES.forEach { cat ->
            val items = all.filter { it.category == cat }
            val isOpen = open == cat
            TileButton(
                onClick = { open = if (isOpen) null else cat },
                modifier = Modifier.fillMaxWidth().height(72.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(categoryIcon(cat), size = 44.dp)
                    Text("  $cat", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("${items.size}", fontSize = 18.sp, color = MemoryKakiColors.InkSoft)
                    Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
                }
            }
            if (isOpen) {
                if (items.isEmpty()) BigText("      Nothing here yet.")
                items.forEach { mem ->
                    TileButton(
                        onClick = { memory = mem; store.bump("memory") },
                        modifier = Modifier.fillMaxWidth().padding(start = 32.dp).height(64.dp)
                    ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.Article, contentDescription = null, tint = MemoryKakiColors.Teal)
                    Text("  ${mem.title}", fontSize = 20.sp, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MemoryKakiColors.InkSoft)
                }
            }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// C4: Family Tree. Small, labelled rows by generation. Tap a person for their profile.
// ---------------------------------------------------------------------------
private fun generation(relation: String): Int {
    val r = relation.lowercase()
    return when {
        "grandson" in r || "granddaughter" in r || "grandchild" in r || "grandkid" in r -> 3
        "grandmother" in r || "grandfather" in r || "grandparent" in r || "grandma" in r || "grandpa" in r -> -2
        "mother" in r || "father" in r || "parent" in r || "uncle" in r || "aunt" in r -> -1
        "son" in r || "daughter" in r || "child" in r || "nephew" in r || "niece" in r -> 2
        else -> 1 // spouse, sibling, friend
    }
}

private fun avatar(relation: String): String {
    val r = relation.lowercase()
    return when {
        "grandmother" in r || "grandma" in r -> "👵"
        "grandfather" in r || "grandpa" in r -> "👴"
        "mother" in r || "wife" in r || "aunt" in r -> "👩"
        "father" in r || "husband" in r || "uncle" in r -> "👨"
        "daughter" in r || "granddaughter" in r || "sister" in r || "niece" in r -> "👧"
        "son" in r || "grandson" in r || "brother" in r || "nephew" in r -> "👦"
        else -> "🙂"
    }
}

@Composable
private fun Node(emoji: String, name: String, sub: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = modifier,
        colors = CardDefaults.cardColors()
    ) {
        Column(Modifier.padding(12.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            InitialsAvatar(name, size = 64.dp)
            Text(name, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(sub, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun FamilyScreen(store: Store, onBack: () -> Unit, go: (String) -> Unit, initialPersonName: String? = null) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    val people = remember { store.people() }
    val memories = remember { store.memories() }
    var selected by remember(initialPersonName, people) {
        mutableStateOf(people.firstOrNull { it.name.equals(initialPersonName, ignoreCase = true) })
    }
    var showAll by remember { mutableStateOf(false) }
    val p = selected

    if (p != null) {
        val callContext = LocalContext.current
        ScreenScaffold(p.name, onBack = { selected = null }) {
            if (p.photoUri != null) LocalPhoto(p.photoUri, "Photo of ${p.name}")
            else InitialsAvatar(p.name, size = 112.dp)
            BigText("${p.name} is my ${p.relation}.")
            if (p.note.isNotBlank()) BigText(p.note)
            val shared = memories.filter { it.story.contains(p.name, true) || it.title.contains(p.name, true) }
            if (shared.isNotEmpty()) {
                Text("Memories with ${p.name}", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                shared.forEach { BigText("• ${it.title}: ${it.story}") }
            }
            Button(
                onClick = {
                    speak("${p.name} is my ${p.relation}. ${p.note} " + shared.joinToString(" ") { it.story })
                },
                modifier = Modifier.fillMaxWidth().height(72.dp)
            ) { IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Read it to me", 22.sp) }
            TileButton(
                onClick = {
                    val phone = p.phone?.trim()
                    if (!phone.isNullOrEmpty()) {
                        if (!SmartphoneActionExecutor.openDialer(callContext, p)) {
                            go(Routes.PHONE_HELP)
                        }
                    } else {
                        go(Routes.PHONE_HELP)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(72.dp)
            ) { IconLabel(Icons.Rounded.Call, "Help me call ${p.name}", 21.sp) }
        }
        return
    }

    ScreenScaffold(if (store.zh()) "我的家人" else "My Family", onBack) {
        val limit = if (showAll) 100 else 4
        val shown = people.take(limit)
        val rows = shown.groupBy { generation(it.relation) }.toSortedMap()
        // Me sits in generation 0; same-generation people (spouse, siblings) share the row.
        val meRow = (rows[1] ?: emptyList())
        rows.filterKeys { it < 0 }.forEach { (_, list) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEach { Node(avatar(it.relation), it.name, it.relation, Modifier.weight(1f)) { selected = it } }
            }
            Text("│", fontSize = 24.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Tapping "Me" shows the user's own life story rather than doing nothing.
            Node("🧓", store.getProfile("name") ?: "Me", "Me", Modifier.weight(1f)) { go(Routes.MEMORIES) }
            meRow.forEach { Node(avatar(it.relation), it.name, it.relation, Modifier.weight(1f)) { selected = it } }
        }
        rows.filterKeys { it >= 2 }.forEach { (_, list) ->
            Text("│", fontSize = 24.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEach { Node(avatar(it.relation), it.name, it.relation, Modifier.weight(1f)) { selected = it } }
            }
        }
        if (people.isEmpty()) BigText("No family added yet. Your family can add them in Caregiver mode.")
        if (people.size > 4 && !showAll) TileButton(
            onClick = { showAll = true }, modifier = Modifier.fillMaxWidth().height(64.dp)
        ) { Text("Show more family", fontSize = 22.sp) }
        BigText("Tap a person to see more.")
    }
}

/** One icon per life-memory branch. */
private fun categoryIcon(category: String) = when (category.lowercase()) {
    "childhood" -> Icons.Rounded.ChildCare
    "working life" -> Icons.Rounded.Work
    "family" -> Icons.Rounded.People
    "hobbies" -> Icons.Rounded.Palette
    "stories" -> Icons.Rounded.AutoStories
    else -> Icons.Rounded.Bookmark
}
