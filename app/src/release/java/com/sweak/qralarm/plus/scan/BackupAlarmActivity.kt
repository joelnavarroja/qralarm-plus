package com.sweak.qralarm.plus.scan

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.sweak.qralarm.plus.PlusPrefs
import com.sweak.qralarm.plus.Upstream
import kotlinx.coroutines.launch

/**
 * «Código de reserva» on the ringing alarm: scans the spare code and, if it is accepted, turns the
 * alarm off as if its own code had been scanned. The challenges after it still come.
 */
class BackupAlarmActivity : ComponentActivity() {

    private val scan = registerForActivityResult(CodeScanActivity.Contract()) { code ->
        if (code == null) {
            Upstream.bringAlarmToFront(this)
            finish()
            return@registerForActivityResult
        }
        val alarmId = Upstream.ringingAlarmId(this)
        if (alarmId == null) {
            finish()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val ok = runCatching { Upstream.dismissRinging(this@BackupAlarmActivity, alarmId) }.isSuccess
            if (ok) Upstream.closeAlarmScreen()
            else Toast.makeText(this@BackupAlarmActivity, "No se pudo apagar: escanea el código de la alarma", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        if (savedInstanceState != null) return
        val prefs = PlusPrefs(this)
        when {
            !BackupCode.isSet(prefs) -> {
                Toast.makeText(this, "No tienes código de reserva", Toast.LENGTH_LONG).show()
                finish()
            }
            !BackupCode.usable(prefs) -> {
                Toast.makeText(this, BackupCode.spentMessage(prefs), Toast.LENGTH_LONG).show()
                finish()
            }
            else -> scan.launch(BackupCode.ONLY to "Escanea tu código de reserva")
        }
    }
}
