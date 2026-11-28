package com.example.memorybridge

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProactiveCompanionInstrumentedTest {
    @Test
    fun optInScheduleAndQuietHoursAreDeterministic() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = Store(context)
        val oldEnabled = store.getProfile("invitations_enabled")
        val oldStart = store.getProfile("quiet_start")
        val oldEnd = store.getProfile("quiet_end")
        try {
            store.setProfile("invitations_enabled", "true")
            store.setProfile("greeting_hour", "10")
            store.setProfile("quiet_start", "21")
            store.setProfile("quiet_end", "8")
            assertTrue(ProactiveCompanion.isQuiet(store, 23))
            assertTrue(ProactiveCompanion.isQuiet(store, 7))
            assertFalse(ProactiveCompanion.isQuiet(store, 12))

            ProactiveCompanion.schedule(context, store)
            val scheduled = PendingIntent.getBroadcast(
                context,
                6201,
                Intent(context, InvitationReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            assertNotNull(scheduled)
        } finally {
            ProactiveCompanion.cancel(context)
            store.setProfile("invitations_enabled", oldEnabled ?: "false")
            store.setProfile("quiet_start", oldStart ?: "21")
            store.setProfile("quiet_end", oldEnd ?: "8")
            store.close()
        }
    }
}
