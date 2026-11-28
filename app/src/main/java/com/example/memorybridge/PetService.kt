package com.example.memorybridge

import android.animation.ValueAnimator
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * The cartoon cat pet: a small floating widget drawn over other apps.
 * It wanders around, bounces, and sometimes says hello to get attention. Tap it to open Talk to Me.
 * Needs the "Display over other apps" permission, which the user grants once in Settings.
 * Limits: not shown on the lock screen; some phone brands restrict overlays.
 */
class PetService : Service() {
    private lateinit var wm: WindowManager
    private var root: LinearLayout? = null
    private lateinit var bubble: TextView
    private lateinit var cat: TextView
    private lateinit var lp: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var wander: Runnable? = null
    private var bounce: ValueAnimator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(1, notification())
        if (root == null) {
            if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
            addPet()
            running = true
        }
        return START_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("pet", "Pet buddy", NotificationManager.IMPORTANCE_MIN))
        return Notification.Builder(this, "pet")
            .setContentTitle("Your pet buddy is on screen")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
    }

    private fun addPet() {
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val d = resources.displayMetrics
        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = d.widthPixels - 260
        lp.y = d.heightPixels / 2

        val name = Store(this).getProfile("name") ?: "friend"
        bubble = TextView(this).apply {
            text = ""
            textSize = 16f
            setTextColor(0xFF222222.toInt())
            setBackgroundColor(0xFFFFF3C4.toInt())
            setPadding(20, 12, 20, 12)
            maxWidth = 520
            visibility = View.GONE
        }
        cat = TextView(this).apply { text = "🐱"; textSize = 56f; gravity = Gravity.CENTER }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(bubble)
            addView(cat)
        }

        // Tap opens Talk to Me; dragging moves the pet.
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false
        root!!.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.rawX - downX) > 15 || abs(e.rawY - downY) > 15) moved = true
                    if (moved) { lp.x = startX + (e.rawX - downX).toInt(); lp.y = startY + (e.rawY - downY).toInt(); wm.updateViewLayout(root, lp) }
                }
                MotionEvent.ACTION_UP -> if (!moved) openTalk()
            }
            true
        }
        wm.addView(root, lp)

        // little bounce
        bounce = ValueAnimator.ofFloat(0f, -14f, 0f).apply {
            duration = 900; repeatCount = ValueAnimator.INFINITE
            addUpdateListener { cat.translationY = it.animatedValue as Float }
            start()
        }
        // wander to a new spot, and now and then say hello
        var n = 0
        wander = object : Runnable {
            override fun run() {
                val dm = resources.displayMetrics
                val tx = (0..(dm.widthPixels - (root?.width ?: 300) - 10).coerceAtLeast(1)).random()
                val ty = (200..(dm.heightPixels - 500).coerceAtLeast(201)).random()
                val sx = lp.x; val sy = lp.y
                ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 2500
                    addUpdateListener {
                        val f = it.animatedValue as Float
                        lp.x = sx + ((tx - sx) * f).toInt(); lp.y = sy + ((ty - sy) * f).toInt()
                        try { wm.updateViewLayout(root, lp) } catch (_: Exception) {}
                    }
                    start()
                }
                n++
                if (n % 3 == 0) say("Hello $name! Want to chat? 🐾")
                handler.postDelayed(this, 9000)
            }
        }
        handler.postDelayed(wander!!, 4000)
    }

    private fun say(text: String) {
        bubble.text = text
        bubble.visibility = View.VISIBLE
        handler.postDelayed({ bubble.visibility = View.GONE }, 5000)
    }

    private fun openTalk() {
        cat.text = "😻"
        handler.postDelayed({ cat.text = "🐱" }, 1500)
        startActivity(Intent(this, MainActivity::class.java).apply {
            putExtra("route", Routes.TALK)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        })
    }

    override fun onDestroy() {
        wander?.let { handler.removeCallbacks(it) }
        bounce?.cancel()
        try { root?.let { wm.removeView(it) } } catch (_: Exception) {}
        root = null
        running = false
        super.onDestroy()
    }

    companion object {
        @Volatile var running = false
    }
}
