package com.example.memorybridge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Caregiver mode, on the same device and same local database as the elderly screens.
 * The PIN is a simple gate for the demo (default 1234). It is NOT strong security.
 */
@Composable
fun CaregiverScreen(store: Store, onBack: () -> Unit) {
    var unlocked by remember { mutableStateOf(false) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf("Profile") }
    var tick by remember { mutableIntStateOf(0) } // bump to reload lists after a change

    if (!unlocked) {
        ScreenScaffold("Caregiver Mode", onBack) {
            BigText("Enter the caregiver PIN.")
            Text(if (pinInput.isEmpty()) "PIN: ____" else "PIN: " + "●".repeat(pinInput.length), fontSize = 28.sp)
            listOf("123", "456", "789", "0⌫").forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { ch ->
                        OutlinedButton(
                            onClick = {
                                pinError = false
                                if (ch == '⌫') pinInput = pinInput.dropLast(1)
                                else if (pinInput.length < 8) pinInput += ch
                            },
                            modifier = Modifier.weight(1f).height(64.dp)
                        ) { Text(ch.toString(), fontSize = 26.sp) }
                    }
                }
            }
            if (pinError) BigText("That PIN is not right.")
            Button(
                onClick = {
                    if (pinInput == (store.getProfile("pin") ?: "1234")) unlocked = true else pinError = true
                },
                modifier = Modifier.fillMaxWidth().height(64.dp)
            ) { Text("Unlock", fontSize = 22.sp) }
            Text("Demo PIN: 1234", fontSize = 16.sp)
        }
        return
    }

    ScreenScaffold("Caregiver Mode", onBack) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Profile", "Memories", "Family", "Activity").forEach { name ->
                if (tab == name) {
                    FilledTonalButton(onClick = { tab = name }, modifier = Modifier.weight(1f)) {
                        Text(name, fontSize = 16.sp)
                    }
                } else {
                    OutlinedButton(onClick = { tab = name }, modifier = Modifier.weight(1f)) {
                        Text(name, fontSize = 16.sp)
                    }
                }
            }
        }
        when (tab) {
            "Profile" -> ProfileTab(store)
            "Memories" -> MemoriesTab(store, tick) { tick++ }
            "Activity" -> ActivityTab(store)
            else -> FamilyTab(store, tick) { tick++ }
        }
    }
}

@Composable
private fun ProfileTab(store: Store) {
    var name by remember { mutableStateOf(store.getProfile("name") ?: "") }
    var job by remember { mutableStateOf(store.getProfile("occupation") ?: "") }
    var language by remember { mutableStateOf(store.getProfile("language") ?: "English") }
    var saved by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = name, onValueChange = { name = it; saved = false },
        label = { Text("Preferred name") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = job, onValueChange = { job = it; saved = false },
        label = { Text("Former occupation") }, modifier = Modifier.fillMaxWidth()
    )
    Text("Speaking language (read-aloud)", fontSize = 18.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("English", "中文").forEach { l ->
            if (language == l) {
                FilledTonalButton(onClick = { language = l; saved = false }, modifier = Modifier.weight(1f)) {
                    Text(l, fontSize = 18.sp)
                }
            } else {
                OutlinedButton(onClick = { language = l; saved = false }, modifier = Modifier.weight(1f)) {
                    Text(l, fontSize = 18.sp)
                }
            }
        }
    }
    Text("Singapore Hokkien is not supported yet.", fontSize = 16.sp)
    Button(
        onClick = {
            store.setProfile("name", name.trim())
            store.setProfile("occupation", job.trim())
            store.setProfile("language", language)
            saved = true
        },
        modifier = Modifier.fillMaxWidth().height(64.dp)
    ) { Text("Save profile", fontSize = 22.sp) }
    if (saved) Text("Saved. ✔", fontSize = 20.sp)
}

@Composable
private fun MemoriesTab(store: Store, tick: Int, changed: () -> Unit) {
    val items = remember(tick) { store.memories() }
    var category by remember { mutableStateOf(CATEGORIES.first()) }
    var title by remember { mutableStateOf("") }
    var story by remember { mutableStateOf("") }

    Text("Add a memory", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    CATEGORIES.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { c ->
                if (category == c) {
                    FilledTonalButton(onClick = { category = c }, modifier = Modifier.weight(1f)) {
                        Text(c, fontSize = 14.sp)
                    }
                } else {
                    OutlinedButton(onClick = { category = c }, modifier = Modifier.weight(1f)) {
                        Text(c, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    OutlinedTextField(
        value = title, onValueChange = { title = it },
        label = { Text("Title") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = story, onValueChange = { story = it },
        label = { Text("Story or details") }, modifier = Modifier.fillMaxWidth()
    )
    Button(
        onClick = {
            if (title.isNotBlank() && story.isNotBlank()) {
                store.addMemory(category, title.trim(), story.trim())
                title = ""; story = ""
                changed()
            }
        },
        modifier = Modifier.fillMaxWidth().height(60.dp)
    ) { Text("Add memory", fontSize = 20.sp) }

    Text("Saved memories (${items.size})", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    items.forEach { m ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${m.category}: ${m.title}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(m.story, fontSize = 16.sp)
                OutlinedButton(onClick = { store.deleteMemory(m.id); changed() }) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun FamilyTab(store: Store, tick: Int, changed: () -> Unit) {
    val people = remember(tick) { store.people() }
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    Text("Add a family member", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = name, onValueChange = { name = it },
        label = { Text("Name") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = relation, onValueChange = { relation = it },
        label = { Text("Relationship (e.g. daughter)") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = note, onValueChange = { note = it },
        label = { Text("A short note") }, modifier = Modifier.fillMaxWidth()
    )
    Button(
        onClick = {
            if (name.isNotBlank() && relation.isNotBlank()) {
                store.addPerson(name.trim(), relation.trim(), note.trim())
                name = ""; relation = ""; note = ""
                changed()
            }
        },
        modifier = Modifier.fillMaxWidth().height(60.dp)
    ) { Text("Add family member", fontSize = 20.sp) }

    Text("Family (${people.size})", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    people.forEach { p ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${p.name} (${p.relation})", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (p.note.isNotBlank()) Text(p.note, fontSize = 16.sp)
                OutlinedButton(onClick = { store.deletePerson(p.id); changed() }) { Text("Delete") }
            }
        }
    }
}
