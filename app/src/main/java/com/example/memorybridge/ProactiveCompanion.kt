package com.example.memorybridge

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Calendar

object ProactiveCompanion {
    private const val REQUEST_CODE = 6201
    const val CHANNEL_ID = "companion_invitations"

    fun schedule(context: Context, store: Store) {
        if (store.getProfile("invitations_enabled") != "true") return
        val hour = (store.getProfile("greeting_hour")?.toIntOrNull() ?: 10).coerceIn(0, 23)
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val alarm = context.getSystemService(AlarmManager::class.java)
        alarm.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            next.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            invitationPendingIntent(context)
        )
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(invitationPendingIntent(context))
    }

    fun isQuiet(store: Store, hour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): Boolean {
        val start = (store.getProfile("quiet_start")?.toIntOrNull() ?: 21).coerceIn(0, 23)
        val end = (store.getProfile("quiet_end")?.toIntOrNull() ?: 8).coerceIn(0, 23)
        return if (start == end) false else if (start < end) hour in start until end else hour >= start || hour < end
    }

    fun invitation(store: Store): String = Suggestions.today(store).take(120)

    fun notifyFallback(context: Context, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Companion invitations", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Optional caregiver-enabled MemoryKaki invitations"
            }
        )
        val content = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            CompanionActivation.intent(context, ActivationSource.SCHEDULED_INVITATION),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.notify(
            REQUEST_CODE,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("MemoryKaki")
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(content)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun invitationPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, InvitationReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}

class InvitationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val store = Store(context)
        if (store.getProfile("invitations_enabled") != "true" || ProactiveCompanion.isQuiet(store)) return
        val invitation = ProactiveCompanion.invitation(store)
        if (!PetService.showInvitation(invitation)) ProactiveCompanion.notifyFallback(context, invitation)
    }
}
