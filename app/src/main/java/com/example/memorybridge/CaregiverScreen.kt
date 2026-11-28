package com.example.memorybridge

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

/**
 * Caregiver mode, on the same device and same local database as the elderly screens.
 * The PIN is a simple gate for the demo (default 1234). It is NOT strong security.
 */
@Composable
fun CaregiverScreen(store: Store, onBack: () -> Unit, dock: DockConnection? = null) {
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
        Text(
            "Set up ${store.getProfile("name")?.takeIf { it.isNotBlank() } ?: "their"}'s companion. Changes appear in MemoryKaki straight away.",
            fontSize = 17.sp, lineHeight = 24.sp, color = MemoryKakiColors.InkSoft
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Profile", "Memories", "Family", "Reminders", "Activity").forEach { name ->
                val selected = tab == name
                FilterChip(
                    selected = selected,
                    onClick = { tab = name },
                    label = { Text(name, fontSize = 17.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White,
                        selectedContainerColor = MemoryKakiColors.Teal,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
        when (tab) {
            "Profile" -> ProfileTab(store, dock)
            "Memories" -> MemoriesTab(store, tick) { tick++ }
            "Reminders" -> RemindersTab(store, tick) { tick++ }
            "Activity" -> ActivityTab(store)
            else -> FamilyTab(store, tick) { tick++ }
        }
    }
}

@Composable
private fun ProfileTab(store: Store, dock: DockConnection? = null) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(store.getProfile("name") ?: "") }
    var job by remember { mutableStateOf(store.getProfile("occupation") ?: "") }
    var language by remember { mutableStateOf(store.getProfile("language") ?: "English") }
    var saved by remember { mutableStateOf(false) }
    var petNeedsPermission by remember { mutableStateOf(false) }
    var invitations by remember { mutableStateOf(store.getProfile("invitations_enabled") == "true") }
    var petEnabled by remember { mutableStateOf(store.getProfile("pet_enabled") == "true") }
    var onlineAiEnabled by remember { mutableStateOf(store.getProfile("online_ai_enabled") != "false") }
    var greetingHour by remember { mutableStateOf(store.getProfile("greeting_hour") ?: "10") }
    var quietStart by remember { mutableStateOf(store.getProfile("quiet_start") ?: "21") }
    var quietEnd by remember { mutableStateOf(store.getProfile("quiet_end") ?: "8") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    SettingsSection("About the person") {
        OutlinedTextField(
            value = name, onValueChange = { name = it; saved = false },
            label = { Text("Preferred name") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = job, onValueChange = { job = it; saved = false },
            label = { Text("Former occupation") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
    }
    SettingsSection("Language", note = "Used for speaking and listening. Singapore Hokkien is not supported yet.") {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("English", "中文").forEach { l ->
                val selected = language == l
                FilterChip(
                    selected = selected,
                    onClick = { language = l; saved = false },
                    label = { Text(l, fontSize = 19.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                    modifier = Modifier.weight(1f).height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Color.White,
                        selectedContainerColor = MemoryKakiColors.Teal,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
    }
    SettingsSection("Companion") {
        SettingSwitch(
            "Talk with the AI",
            "MemoryKaki uses an online AI to talk. Only the relevant profile, memory and family text is sent. Photos and recordings never leave this phone. When off, MemoryKaki will say chat is turned off.",
            onlineAiEnabled
        ) { onlineAiEnabled = it; saved = false }
        SettingSwitch(
            "Floating companion",
            "A small otter stays in one place on screen and opens MemoryKaki when tapped.",
            petEnabled
        ) { petEnabled = it; saved = false }
    }
    SettingsSection("Daily invitation", note = "A gentle notification at the greeting hour. It never turns on the microphone by itself.") {
        SettingSwitch("Send a daily invitation", "Off by default.", invitations) { invitations = it; saved = false }
        OutlinedTextField(
            value = greetingHour, onValueChange = { greetingHour = it.filter(Char::isDigit).take(2); saved = false },
            label = { Text("Greeting hour (0–23)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = quietStart, onValueChange = { quietStart = it.filter(Char::isDigit).take(2); saved = false },
                label = { Text("Quiet from") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f), singleLine = true
            )
            OutlinedTextField(
                value = quietEnd, onValueChange = { quietEnd = it.filter(Char::isDigit).take(2); saved = false },
                label = { Text("Quiet until") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f), singleLine = true
            )
        }
    }
    Button(
        onClick = {
            store.setProfile("name", name.trim())
            store.setProfile("occupation", job.trim())
            store.setProfile("language", language)
            store.setProfile("online_ai_enabled", onlineAiEnabled.toString())
            store.setProfile("invitations_enabled", invitations.toString())
            store.setProfile("pet_enabled", petEnabled.toString())
            store.setProfile("greeting_hour", (greetingHour.toIntOrNull() ?: 10).coerceIn(0, 23).toString())
            store.setProfile("quiet_start", (quietStart.toIntOrNull() ?: 21).coerceIn(0, 23).toString())
            store.setProfile("quiet_end", (quietEnd.toIntOrNull() ?: 8).coerceIn(0, 23).toString())
            if (invitations) {
                ProactiveCompanion.schedule(context, store)
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else ProactiveCompanion.cancel(context)
            if (!petEnabled) context.stopService(Intent(context, PetService::class.java))
            else if (Settings.canDrawOverlays(context)) context.startForegroundService(Intent(context, PetService::class.java))
            petNeedsPermission = petEnabled && !Settings.canDrawOverlays(context)
            saved = true
        },
        modifier = Modifier.fillMaxWidth().height(64.dp),
        shape = RoundedCornerShape(20.dp)
    ) { Text(if (saved) "Saved ✓" else "Save changes", fontSize = 22.sp, fontWeight = FontWeight.Bold) }
    if (petNeedsPermission) {
        Text(
            "The floating companion needs one more permission. Tap the button, find ${context.packageName} in the list, and allow \"Display over other apps\".",
            fontSize = 16.sp
        )
        Button(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                )
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Open display-over-apps permission") }
    }
    if (saved) Text("Saved. MemoryKaki will use these settings from now on.", fontSize = 17.sp, color = MemoryKakiColors.Teal)
    if (dock != null) {
        val blePermission = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { grants ->
            if (grants.values.all { it }) {
                store.setProfile("dock_enabled", "true")
                dock.enable()
            }
        }
        fun toggleDock(on: Boolean) {
            if (!on) {
                store.setProfile("dock_enabled", "false")
                dock.disable()
                return
            }
            if (dock.hasPermissions()) {
                store.setProfile("dock_enabled", "true")
                dock.enable()
            } else if (Build.VERSION.SDK_INT >= 31) {
                blePermission.launch(
                    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
                )
            }
        }
        SettingsSection("Talk button dock") {
            SettingSwitch(
                "Use the dock",
                if (dock.connected) "Connected. Pressing the big button starts MemoryKaki, and the light shows when it is listening."
                else if (dock.enabled) "Looking for the dock… keep it switched on and nearby."
                else "Connects the 3D-printed dock with the big Talk button and status light (Bluetooth).",
                dock.enabled
            ) { toggleDock(it) }
        }
    }
    if (BuildConfig.DEBUG && dock != null) {
        OutlinedButton(
            onClick = {
                CompanionActivation.open(context, ActivationSource.FUTURE_HARDWARE, startListening = false)
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(18.dp)
        ) { Text("Try a dock press without the dock", fontSize = 17.sp) }
    }
}

@Composable
private fun MemoriesTab(store: Store, tick: Int, changed: () -> Unit) {
    val context = LocalContext.current
    val items = remember(tick) { store.memories() }
    var category by remember { mutableStateOf(CATEGORIES.first()) }
    var title by remember { mutableStateOf("") }
    var story by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photoUri = persistLocalPhoto(context, uri)
    }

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
    LocalPhoto(photoUri, "Selected memory photo")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.weight(1f)
        ) { Text("Choose photo") }
        if (photoUri != null) OutlinedButton(onClick = { photoUri = null }, modifier = Modifier.weight(1f)) { Text("Remove photo") }
    }
    Button(
        onClick = {
            if (title.isNotBlank() && story.isNotBlank()) {
                val id = editingId
                if (id == null) store.addMemory(category, title.trim(), story.trim(), photoUri)
                else store.updateMemory(id, category, title.trim(), story.trim(), photoUri)
                title = ""; story = ""; photoUri = null; editingId = null
                changed()
            }
        },
        modifier = Modifier.fillMaxWidth().height(60.dp)
    ) { Text(if (editingId == null) "Add memory" else "Save memory changes", fontSize = 20.sp) }
    if (editingId != null) OutlinedButton(onClick = {
        editingId = null; title = ""; story = ""; photoUri = null
    }, Modifier.fillMaxWidth()) { Text("Cancel editing") }

    Text("Saved memories (${items.size})", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    items.forEach { m ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${m.category}: ${m.title}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                LocalPhoto(m.photoUri, "Photo for ${m.title}")
                Text(m.story, fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editingId = m.id; category = m.category; title = m.title; story = m.story; photoUri = m.photoUri
                    }) { Text("Edit") }
                    OutlinedButton(onClick = { store.deleteMemory(m.id); if (editingId == m.id) editingId = null; changed() }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun FamilyTab(store: Store, tick: Int, changed: () -> Unit) {
    val context = LocalContext.current
    val people = remember(tick) { store.people() }
    var name by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var photoUri by remember { mutableStateOf<String?>(null) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) photoUri = persistLocalPhoto(context, uri)
    }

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
    OutlinedTextField(
        value = phone, onValueChange = { phone = it },
        label = { Text("Phone number (optional; lets MemoryKaki open the dialler)") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        modifier = Modifier.fillMaxWidth()
    )
    LocalPhoto(photoUri, "Selected family photo")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.weight(1f)
        ) { Text("Choose photo") }
        if (photoUri != null) OutlinedButton(onClick = { photoUri = null }, modifier = Modifier.weight(1f)) { Text("Remove photo") }
    }
    Button(
        onClick = {
            if (name.isNotBlank() && relation.isNotBlank()) {
                val id = editingId
                val digits = phone.trim().takeIf { it.isNotBlank() }
                if (id == null) store.addPerson(name.trim(), relation.trim(), note.trim(), photoUri, digits)
                else store.updatePerson(id, name.trim(), relation.trim(), note.trim(), photoUri, digits)
                name = ""; relation = ""; note = ""; phone = ""; photoUri = null; editingId = null
                changed()
            }
        },
        modifier = Modifier.fillMaxWidth().height(60.dp)
    ) { Text(if (editingId == null) "Add family member" else "Save family changes", fontSize = 20.sp) }
    if (editingId != null) OutlinedButton(onClick = {
        editingId = null; name = ""; relation = ""; note = ""; phone = ""; photoUri = null
    }, Modifier.fillMaxWidth()) { Text("Cancel editing") }

    Text("Family (${people.size})", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    people.forEach { p ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${p.name} (${p.relation})", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                LocalPhoto(p.photoUri, "Photo of ${p.name}")
                if (p.note.isNotBlank()) Text(p.note, fontSize = 16.sp)
                if (!p.phone.isNullOrBlank()) Text("📞 ${p.phone}", fontSize = 16.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editingId = p.id; name = p.name; relation = p.relation
                        note = p.note; photoUri = p.photoUri; phone = p.phone.orEmpty()
                    }) { Text("Edit") }
                    OutlinedButton(onClick = { store.deletePerson(p.id); if (editingId == p.id) editingId = null; changed() }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun RemindersTab(store: Store, tick: Int, changed: () -> Unit) {
    val items = remember(tick) { store.reminders() }
    var kind by remember { mutableStateOf(REMINDER_KINDS.first()) }
    var title by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var dateTime by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }

    Text("Add a reminder, routine or appointment", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Routine" to "routine", "Reminder" to "reminder", "Appointment" to "appointment").forEach { (label, value) ->
            if (kind == value) {
                FilledTonalButton(onClick = { kind = value }, modifier = Modifier.weight(1f)) {
                    Text(label, fontSize = 16.sp)
                }
            } else {
                OutlinedButton(onClick = { kind = value }, modifier = Modifier.weight(1f)) {
                    Text(label, fontSize = 16.sp)
                }
            }
        }
    }
    OutlinedTextField(
        value = title, onValueChange = { title = it },
        label = { Text("Title (e.g. Morning walk)") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = detail, onValueChange = { detail = it },
        label = { Text("What happens") }, modifier = Modifier.fillMaxWidth()
    )
    OutlinedTextField(
        value = dateTime, onValueChange = { dateTime = it },
        label = { Text("When (e.g. every morning 9am, or a date)") }, modifier = Modifier.fillMaxWidth()
    )
    Button(
        onClick = {
            if (title.isNotBlank()) {
                val id = editingId
                val whenText = dateTime.trim().takeIf { it.isNotBlank() }
                if (id == null) store.addReminder(kind, title.trim(), detail.trim(), whenText)
                else store.updateReminder(id, kind, title.trim(), detail.trim(), whenText)
                title = ""; detail = ""; dateTime = ""; editingId = null
                changed()
            }
        },
        modifier = Modifier.fillMaxWidth().height(60.dp)
    ) { Text(if (editingId == null) "Add" else "Save changes", fontSize = 20.sp) }
    if (editingId != null) OutlinedButton(onClick = {
        editingId = null; title = ""; detail = ""; dateTime = ""
    }, Modifier.fillMaxWidth()) { Text("Cancel editing") }

    Text("Reminders and appointments (${items.size})", fontSize = 22.sp, fontWeight = FontWeight.Bold)
    if (items.isEmpty()) {
        Text("Nothing yet. The elderly user will see these in My Reminders.", fontSize = 16.sp)
    }
    items.forEach { r ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${r.kind.replaceFirstChar { it.uppercase() }}: ${r.title}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (r.detail.isNotBlank()) Text(r.detail, fontSize = 16.sp)
                r.dateTime?.let { Text(it, fontSize = 15.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        editingId = r.id; kind = r.kind; title = r.title; detail = r.detail; dateTime = r.dateTime.orEmpty()
                    }) { Text("Edit") }
                    OutlinedButton(onClick = { store.deleteReminder(r.id); if (editingId == r.id) editingId = null; changed() }) { Text("Delete") }
                }
            }
        }
    }
}
