package com.example.memorybridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore

/**
 * Phase 7: contextual smartphone assistance.
 *
 * The companion can perform a small, validated set of phone actions on the user's behalf.
 * Actions are always resolved against real saved application data — never invented — and
 * consequential actions (opening the dialler with someone's number) always pass through the
 * same spoken/touch confirmation flow used for navigation suggestions.
 */

/** How to launch this app when an explicit package is not installed. Mapped to a real Android intent only at execution time. */
enum class AppLaunch { DIAL, SMS, CAMERA, PHOTOS, ALARMS, BROWSER, CALENDAR }

/** What the UI should do after a smartphone action request is resolved. */
sealed interface SmartphoneAction {
    /** Open the Android dialler with the saved number. The user always places the call themselves. */
    data class CallPerson(val person: Person) : SmartphoneAction

    /** Launch an installed well-known app. Only catalogued apps; never arbitrary packages. */
    data class OpenApp(val entry: AppCatalogEntry) : SmartphoneAction
}

/**
 * Curated app catalogue entry. The assistant never launches an app that is not listed here,
 * and the final availability check is always against the device's package manager at
 * execution time. Kept free of Android framework types so resolution is unit-testable on the JVM.
 */
data class AppCatalogEntry(
    val key: String,
    val label: String,
    val packages: List<String> = emptyList(),
    val launch: AppLaunch? = null
) {
    val confirmQuestion: String get() = "Would you like me to open $label for you?"
}

object AppCatalog {
    val entries: List<AppCatalogEntry> = listOf(
        AppCatalogEntry("phone", "the phone", packages = listOf("com.android.dialer", "com.samsung.android.dialer"), launch = AppLaunch.DIAL),
        AppCatalogEntry("messages", "messages", packages = listOf("com.google.android.apps.messaging", "com.samsung.android.messaging"), launch = AppLaunch.SMS),
        AppCatalogEntry("whatsapp", "WhatsApp", packages = listOf("com.whatsapp")),
        AppCatalogEntry("camera", "the camera", launch = AppLaunch.CAMERA),
        AppCatalogEntry("photos", "your photos", packages = listOf("com.google.android.apps.photos"), launch = AppLaunch.PHOTOS),
        AppCatalogEntry("youtube", "YouTube", packages = listOf("com.google.android.youtube")),
        AppCatalogEntry("music", "your music"),
        AppCatalogEntry("clock", "the clock", launch = AppLaunch.ALARMS),
        AppCatalogEntry("weather", "the weather"),
        AppCatalogEntry("calculator", "the calculator", packages = listOf("com.android.calculator2", "com.sec.android.app.popupcalculator", "com.miui.calculator")),
        AppCatalogEntry("calendar", "the calendar", launch = AppLaunch.CALENDAR),
        AppCatalogEntry("browser", "the browser", packages = listOf("com.android.chrome"), launch = AppLaunch.BROWSER)
    )

    /**
     * Resolve a model-provided app key or free-text name against the catalogue.
     * Returns null when nothing safely matches — the caller then explains gracefully.
     */
    fun resolve(name: String?): AppCatalogEntry? {
        val query = name?.trim()?.lowercase().orEmpty()
        if (query.isEmpty()) return null
        entries.firstOrNull { it.key == query || it.label.lowercase() == "the $query" || it.label.lowercase() == query }
            ?.let { return it }
        return entries.firstOrNull {
            it.key.contains(query) || it.label.lowercase().contains(query) || query.contains(it.key)
        }
    }
}

/** Result of intent resolution against actual app data. */
sealed interface SmartphoneResolution {
    /** A concrete action the user must confirm before it runs. */
    data class Ready(val action: SmartphoneAction, val explanation: String) : SmartphoneResolution

    /** The request matches several saved people; ask which one. */
    data class Ambiguous(val question: String, val options: List<Person>) : SmartphoneResolution

    /** The request cannot be honoured with the data on this phone. */
    data class NotAvailable(val message: String) : SmartphoneResolution
}

object SmartphoneActionResolver {

    /**
     * Resolve a call request. `personName` (validated AI parameter) wins; otherwise match
     * against saved people by name or relation keywords. Never invents a contact.
     */
    fun resolveCall(personName: String?, people: List<Person>): SmartphoneResolution {
        if (people.isEmpty()) {
            return SmartphoneResolution.NotAvailable(
                "I do not have any saved family members yet. Your family can add them in Caregiver mode, and then I can help you call."
            )
        }
        val named = matchPerson(personName, people)
        if (named.size == 1) return callResolution(named.first())
        if (named.size > 1) {
            val names = named.joinToString(" or ") { it.name }
            return SmartphoneResolution.Ambiguous("I found more than one person. Did you mean $names?", named)
        }
        // No direct name match: if exactly one person is saved, offer them; otherwise ask.
        if (people.size == 1) return callResolution(people.first())
        val names = people.take(4).joinToString(" or ") { it.name }
        return SmartphoneResolution.Ambiguous("Of course. Did you mean $names?", people)
    }

    private fun callResolution(person: Person): SmartphoneResolution {
        val phone = person.phone?.trim()
        if (phone.isNullOrEmpty()) {
            return SmartphoneResolution.NotAvailable(
                "${person.name} is saved in your family, but no phone number is saved yet. " +
                    "Your family can add the number in Caregiver mode."
            )
        }
        return SmartphoneResolution.Ready(
            SmartphoneAction.CallPerson(person),
            "Okay. I will open the phone with ${person.name}'s number, and you can press the call button."
        )
    }

    /** Exact, then partial name match; relation keywords resolve "my daughter"-style requests. */
    fun matchPerson(query: String?, people: List<Person>): List<Person> {
        val q = query?.trim()?.lowercase().orEmpty()
        if (q.isEmpty()) return emptyList()
        people.filter { it.name.lowercase() == q }.let { if (it.isNotEmpty()) return it }
        people.filter { it.name.lowercase().contains(q) || q.contains(it.name.lowercase()) }
            .let { if (it.isNotEmpty()) return it }
        val relation = normalizeRelation(q) ?: return emptyList()
        return people.filter { normalizeRelation(it.relation) == relation }
    }

    /** Maps common relation words to a singular family role for "call my daughter" style requests. */
    fun normalizeRelation(value: String): String? {
        val v = value.lowercase().trim()
        RELATION_SYNONYMS.forEach { (key, canonical) -> if (v.contains(key)) return canonical }
        return null
    }

    private val RELATION_SYNONYMS = linkedMapOf(
        "granddaughter" to "granddaughter",
        "grandson" to "grandson",
        "grandchild" to "grandchild",
        "daughter" to "daughter",
        "son" to "son",
        "wife" to "wife",
        "husband" to "husband",
        "sister" to "sister",
        "brother" to "brother",
        "mother" to "mother",
        "mom" to "mother",
        "father" to "father",
        "dad" to "father",
        "niece" to "niece",
        "nephew" to "nephew",
        "cousin" to "cousin",
        "doctor" to "doctor",
        "physician" to "doctor",
        "nurse" to "doctor",
        "clinic" to "doctor",
        "dentist" to "doctor"
    )
}

/**
 * Executes confirmed actions. Kept separate from the conversation controller so the action
 * system is unit-testable without Android.
 */
object SmartphoneActionExecutor {
    fun execute(context: Context, action: SmartphoneAction): Boolean = when (action) {
        is SmartphoneAction.CallPerson -> openDialer(context, action.person)
        is SmartphoneAction.OpenApp -> launchApp(context, action.entry)
    }

    /** Opens the dialler with the number ready; the user always presses the call button. */
    fun openDialer(context: Context, person: Person): Boolean {
        val phone = person.phone?.trim().orEmpty()
        if (phone.isEmpty()) return false
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(phone))).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun launchApp(context: Context, entry: AppCatalogEntry): Boolean {
        val pm = context.packageManager
        entry.packages.forEach { pkg ->
            val launchIntent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(launchIntent) }.isSuccess) return true
            }
        }
        val category = launchIntentFor(entry.launch) ?: return false
        val resolved = runCatching { pm.resolveActivity(category, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        if (resolved != null) {
            runCatching {
                context.startActivity(Intent(category).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onSuccess { return true }
        }
        return false
    }

    private fun launchIntentFor(launch: AppLaunch?): Intent? = when (launch) {
        AppLaunch.DIAL -> Intent(Intent.ACTION_DIAL).setData(Uri.parse("tel:"))
        AppLaunch.SMS -> Intent(Intent.ACTION_SENDTO).setData(Uri.parse("smsto:"))
        AppLaunch.CAMERA -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        AppLaunch.PHOTOS -> Intent(Intent.ACTION_VIEW).setData(Uri.parse("content://media/external/images/media"))
        AppLaunch.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS)
        AppLaunch.BROWSER -> Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com"))
        AppLaunch.CALENDAR -> Intent(Intent.ACTION_VIEW).setData(Uri.parse("content://com.android.calendar/time"))
        null -> null
    }
}
