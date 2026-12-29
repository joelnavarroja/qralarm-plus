package com.sweak.qralarm.plus.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.view.WindowManager
import com.sweak.qralarm.core.domain.alarm.CodePolicy
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import com.sweak.qralarm.plus.scan.BackupAlarmActivity
import com.sweak.qralarm.plus.scan.BackupCode
import com.sweak.qralarm.plus.wake.Hush
import com.sweak.qralarm.plus.wake.WakeMission
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/**
 * A small bar over the ringing alarm: which code to scan now (QRAlarm paints its name right under
 * this bar, where it cannot be read), «Silenciar» (the morning's silences, to walk to the code
 * without the whole house awake), «Código de reserva» (if the real code is lost) and «Escanear con
 * zoom» (Despertar's scanner, for the bar codes QRAlarm's own doesn't read).
 */
object RingBar {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = MainScope()
    private var view: LinearLayout? = null
    private var muteButton: TextView? = null
    private var backupButton: TextView? = null
    private var codeLabel: TextView? = null
    private var purposeLabel: TextView? = null
    /** The first code of the ringing alarm; the scanner says which one comes next. */
    private var firstCode: String? = null
    private var service: AccessibilityService? = null
    private var muteUntil = 0L

    fun isMuted(now: Long = System.currentTimeMillis()) = now < muteUntil

    fun show(service: AccessibilityService, prefs: PlusPrefs) {
        if (view != null) return
        val purpose = runCatching { com.sweak.qralarm.plus.wake.WakePurpose.forToday(prefs) }.getOrNull()
        this.service = service
        val density = service.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        fun pill(color: Int) = TextView(service).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(color)
            }
        }
        val bar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        if (prefs.missionMaxMutes > 0) {
            muteButton = pill(0xE6202020.toInt()).also { b ->
                b.setOnClickListener { mute(service) }
                bar.addView(b)
            }
        }
        if (BackupCode.isSet(prefs)) {
            backupButton = pill(0xE64A2A00.toInt()).also { b ->
                b.text = "Código de reserva"
                b.setOnClickListener {
                    runCatching {
                        service.startActivity(
                            Intent(service, BackupAlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
                bar.addView(b, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(8) })
            }
        }
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        if (purpose != null) {
            root.addView(TextView(service).apply {
                text = if (purpose.startsWith("Hoy: ")) purpose else "Hoy te levantas para:\n$purpose"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(0xFFFFE6B0.toInt())
                gravity = Gravity.CENTER
                maxWidth = (service.resources.displayMetrics.widthPixels * 0.86f).toInt()
                setPadding(dp(18), dp(12), dp(18), dp(12))
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(0xE6301A00.toInt())
                }
                purposeLabel = this
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        codeLabel = TextView(service).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF101010.toInt())
            gravity = Gravity.CENTER
            maxWidth = (service.resources.displayMetrics.widthPixels * 0.86f).toInt()
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(0xFFFFFFFF.toInt())
            }
            visibility = View.GONE
            root.addView(this, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }
        if (bar.childCount > 0) root.addView(bar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        val zoomButton = pill(0xE6004A3A.toInt()).also { b ->
            b.text = "Escanear con zoom"
            b.visibility = View.GONE
            b.setOnClickListener {
                runCatching {
                    service.startActivity(
                        Intent(service, BackupAlarmActivity::class.java)
                            .putExtra(BackupAlarmActivity.EXTRA_OWN_CODE, true)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
            root.addView(b, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }
        // Only for an alarm that is turned off with a code.
        scope.launch {
            val alarm = Upstream.ringingAlarmId(service)?.let { id -> runCatching { Upstream.alarm(service, id) }.getOrNull() }
            if (alarm == null || Upstream.usesCode(alarm)) zoomButton.visibility = View.VISIBLE
            if (view === root && alarm != null && Upstream.usesCode(alarm)) {
                firstCode = CodePolicy.sequence(alarm).title
                showCode()
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(100)
        }
        try {
            service.getSystemService(WindowManager::class.java).addView(root, params)
            view = root
            handler.post(refresh)
        } catch (_: Throwable) {
            forget()
        }
    }

    private fun forget() {
        muteButton = null
        backupButton = null
        codeLabel = null
        purposeLabel = null
        firstCode = null
    }

    private fun showCode() {
        val scanning = CodePolicy.scanning
        val code = scanning ?: firstCode
        codeLabel?.apply {
            text = if (scanning == null) "Te toca escanear:\n$code" else "Escanea ahora:\n$code"
            visibility = if (code == null) View.GONE else View.VISIBLE
        }
        // With the camera open, leave it as much room as possible.
        purposeLabel?.visibility = if (scanning == null) View.VISIBLE else View.GONE
    }

    fun hide() {
        handler.removeCallbacksAndMessages(null)
        muteUntil = 0L
        val bar = view ?: return
        view = null
        forget()
        runCatching { service?.getSystemService(WindowManager::class.java)?.removeView(bar) }
        service = null
    }

    private fun mute(service: AccessibilityService) {
        if (isMuted()) return
        val prefs = PlusPrefs(service)
        if (!Hush.take(prefs)) {
            refresh.run()
            return
        }
        val seconds = prefs.missionMuteSeconds
        muteUntil = System.currentTimeMillis() + seconds * 1000L
        AlarmChaos.hush(seconds)
        handler.removeCallbacks(pump)
        handler.post(pump)
        refresh.run()
    }

    /** QRAlarm's emergency mute lasts a few seconds: sent again until the silence is over. */
    private val pump = object : Runnable {
        override fun run() {
            val ctx = service ?: return
            val left = muteUntil - System.currentTimeMillis()
            if (left <= 0) return
            Upstream.emergencyMute(ctx)
            val each = Upstream.EMERGENCY_MUTE_SECONDS * 1000L
            if (left > each) handler.postDelayed(this, minOf(each - 1_000L, left - each).coerceAtLeast(500L))
        }
    }

    private val refresh = object : Runnable {
        override fun run() {
            val ctx = service ?: return
            val prefs = PlusPrefs(ctx)
            val now = System.currentTimeMillis()
            muteButton?.let { b ->
                val left = Hush.left(prefs)
                b.text = when {
                    isMuted(now) -> "En silencio · ${(muteUntil - now + 999) / 1000} s"
                    left > 0 -> "Silenciar ${WakeMission.muteLabel(prefs.missionMuteSeconds)} · quedan $left"
                    else -> "Sin silencios hoy"
                }
                b.alpha = if (left > 0 || isMuted(now)) 1f else 0.6f
            }
            showCode()
            backupButton?.let { b ->
                b.visibility = if (BackupCode.usable(prefs)) View.VISIBLE else View.GONE
            }
            handler.postDelayed(this, 1_000L)
        }
    }
}
