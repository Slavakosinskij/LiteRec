package com.lite.screenrec

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {

    private val resolutions = listOf("Рідна (макс.)", "2160p", "1440p", "1080p", "720p", "480p")
    private val resHeights = listOf(0, 2160, 1440, 1080, 720, 480)
    private val fpsList = listOf(24, 30, 48, 60, 90, 120)
    private val bitrates = listOf("Авто", "4 Мбіт/с", "8 Мбіт/с", "16 Мбіт/с", "30 Мбіт/с", "50 Мбіт/с", "80 Мбіт/с")
    private val bitrateVals = listOf(0, 4, 8, 16, 30, 50, 80)

    private lateinit var spRes: Spinner
    private lateinit var spFps: Spinner
    private lateinit var spBit: Spinner
    private lateinit var cbMic: CheckBox
    private lateinit var cbHevc: CheckBox
    private lateinit var delay: Spinner

    private val delays = listOf(0, 3, 5, 10)

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { askProjection() }

    private val projLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { r ->
        if (r.resultCode == Activity.RESULT_OK && r.data != null) {
            val i = Intent(this, RecorderService::class.java).apply {
                action = RecorderService.ACTION_START
                putExtra("code", r.resultCode)
                putExtra("data", r.data)
                putExtra("resH", resHeights[spRes.selectedItemPosition])
                putExtra("fps", fpsList[spFps.selectedItemPosition])
                putExtra("bitrate", bitrateVals[spBit.selectedItemPosition])
                putExtra("mic", cbMic.isChecked)
                putExtra("hevc", cbHevc.isChecked)
                putExtra("delay", delays[delay.selectedItemPosition])
            }
            startForegroundService(i)
            moveTaskToBack(true)
        }
    }

    private fun spinner(items: List<String>, sel: Int) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
        setSelection(sel)
    }

    private fun label(t: String) = TextView(this).apply { text = t; textSize = 14f; setPadding(0, 28, 0, 4) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        val title = TextView(this).apply { text = "LiteRec"; textSize = 28f }
        spRes = spinner(resolutions, 3)
        spFps = spinner(fpsList.map { "$it FPS" }, 3)
        spBit = spinner(bitrates, 0)
        delay = spinner(delays.map { if (it == 0) "Без затримки" else "$it сек" }, 1)
        cbMic = CheckBox(this).apply { text = "Записувати мікрофон" }
        cbHevc = CheckBox(this).apply { text = "HEVC (H.265) — менший файл" }
        val btn = Button(this).apply { text = "● ПОЧАТИ ЗАПИС"; textSize = 18f }
        val note = TextView(this).apply {
            text = "Зупинка: кнопка «Зупинити» у шторці сповіщень.\nВідео зберігаються в Movies/LiteRec."
            textSize = 12f; setPadding(0, 32, 0, 0)
        }
        listOf(title, label("Роздільна здатність"), spRes, label("Частота кадрів"), spFps,
            label("Бітрейт (якість)"), spBit, label("Таймер перед стартом"), delay, cbMic, cbHevc, btn, note)
            .forEach { root.addView(it) }
        setContentView(ScrollView(this).apply { addView(root) })

        btn.setOnClickListener {
            val need = mutableListOf<String>()
            if (cbMic.isChecked && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                need += Manifest.permission.RECORD_AUDIO
            if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                need += Manifest.permission.POST_NOTIFICATIONS
            if (need.isEmpty()) askProjection() else permLauncher.launch(need.toTypedArray())
        }
    }

    private fun askProjection() {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projLauncher.launch(mpm.createScreenCaptureIntent())
    }
}
