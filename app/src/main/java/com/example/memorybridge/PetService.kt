package com.example.memorybridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.TextView
import android.view.View

/** Predictable, opt-in floating companion. It never starts the microphone automatically. */
class PetService : Service() {
    private lateinit var windowManager: WindowManager
    private var root: LinearLayout? = null
    private lateinit var bubble: TextView
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, foregroundNotification())
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (root == null) addPet()
        intent?.getStringExtra(EXTRA_INVITATION)?.let(::say)
        running = true
        active = this
        return START_STICKY
    }

    private fun foregroundNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("pet", "Pet buddy", NotificationManager.IMPORTANCE_MIN))
        val content = PendingIntent.getActivity(
            this, 6202, CompanionActivation.intent(this, ActivationSource.PET),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, "pet")
            .setContentTitle("MemoryKaki pet buddy is available")
            .setContentText("Tap to open the conversation")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(content)
            .build()
    }

    private fun addPet() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = 24
            y = 180
        }

        bubble = TextView(this).apply {
            text = ""
            textSize = 16f
            setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply {
                setColor(0xFF006B68.toInt())
                cornerRadius = 28f
            }
            setPadding(20, 12, 20, 12)
            maxWidth = 480
            visibility = View.GONE
        }
        val otter = ImageView(this).apply {
            setImageResource(R.drawable.memorykaki_otter)
            contentDescription = "MemoryKaki otter companion"
            adjustViewBounds = true
            layoutParams = LinearLayout.LayoutParams(220, 220)
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            contentDescription = "MemoryKaki companion. Tap to talk."
            isClickable = true
            isFocusable = true
            addView(bubble)
            addView(otter)
            setOnClickListener { CompanionActivation.open(this@PetService, ActivationSource.PET) }
        }
        windowManager.addView(root, params)
    }

    private fun say(text: String) {
        if (::bubble.isInitialized) {
            bubble.text = text.take(140)
            bubble.visibility = View.VISIBLE
            mainHandler.removeCallbacksAndMessages(null)
            mainHandler.postDelayed({ if (::bubble.isInitialized) bubble.visibility = View.GONE }, 6_000)
        }
    }

    override fun onDestroy() {
        try {
            root?.let { windowManager.removeView(it) }
        } catch (_: Exception) {
        }
        root = null
        mainHandler.removeCallbacksAndMessages(null)
        running = false
        active = null
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_INVITATION = "invitation"
        @Volatile var running = false
        @Volatile private var active: PetService? = null

        fun showInvitation(text: String): Boolean {
            val service = active ?: return false
            service.mainHandler.post { service.say(text) }
            return true
        }
    }
}
