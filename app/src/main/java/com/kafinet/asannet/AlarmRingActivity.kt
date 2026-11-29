package com.kafinet.asannet

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.kafinet.asannet.databinding.ActivityAlarmRingBinding

/** صفحه‌ی تمام‌صفحه‌ی زنگ؛ حتی روی قفل صفحه باز می‌شود. */
class AlarmRingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmRingBinding

    private val stoppedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        binding = ActivityAlarmRingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        bindTexts(intent)

        binding.btnRingStop.setOnClickListener {
            startService(Intent(this, AlarmService::class.java).setAction(AlarmService.ACTION_STOP))
            finish()
        }
        binding.btnRingSnooze.text = "${AlarmService.SNOOZE_MINUTES} دقیقه بعد"
        binding.btnRingSnooze.setOnClickListener {
            startService(Intent(this, AlarmService::class.java).setAction(AlarmService.ACTION_SNOOZE))
            finish()
        }

        ContextCompat.registerReceiver(
            this, stoppedReceiver, IntentFilter(AlarmService.ACTION_RING_STOPPED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        bindTexts(intent)
    }

    private fun bindTexts(i: Intent) {
        binding.txtRingTime.text = i.getStringExtra(AlarmScheduler.EXTRA_TIME) ?: ""
        binding.txtRingTitle.text = i.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: "آلارم"
        val text = i.getStringExtra(AlarmScheduler.EXTRA_TEXT) ?: ""
        binding.txtRingText.text = text
        binding.txtRingText.visibility = if (text.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(stoppedReceiver)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }
}
