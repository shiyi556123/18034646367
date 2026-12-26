package com.midegg.app

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.midegg.app.adapter.MappingAdapter
import com.midegg.app.engine.MappingEngine
import com.midegg.app.model.AppSettings
import com.midegg.app.model.KeyMapping
import com.midegg.app.model.SettingsStore
import com.midegg.app.model.TriggerType
import com.midegg.app.midi.MidiEvent
import com.midegg.app.service.MidiService
import com.midegg.app.service.TouchAccessibilityService
import com.midegg.app.touch.TouchInjector
import com.midegg.app.util.ShizukuHelper
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var injector: TouchInjector
    private lateinit var engine: MappingEngine

    private var midiService: MidiService? = null
    private var bound = false

    private lateinit var tvStatus: TextView
    private lateinit var tvShizuku: TextView
    private lateinit var tvAccess: TextView
    private lateinit var tvLastEvent: TextView
    private lateinit var etNote: EditText
    private lateinit var etLabel: EditText
    private lateinit var btnLearn: Button
    private lateinit var swTapHold: Switch
    private lateinit var swEnabled: Switch
    private lateinit var etThreshold: EditText
    private lateinit var etInterval: EditText
    private lateinit var rvMappings: androidx.recyclerview.widget.RecyclerView
    private lateinit var adapter: MappingAdapter

    private var learnMode = false
    private var overlayView: OverlayLayer? = null

    private val midiListener = object : MidiService.MidiListener {
        override fun onEvent(ev: MidiEvent) {
            runOnUiThread {
                tvLastEvent.text = when (ev.type) {
                    MidiEvent.Type.NOTE_ON -> "Note On  音符=${ev.note} 力度=${ev.velocity}"
                    MidiEvent.Type.NOTE_OFF -> "Note Off 音符=${ev.note}"
                    MidiEvent.Type.CC -> "CC ${ev.note}=${ev.velocity}"
                    else -> "未知事件"
                }
                if (learnMode && ev.type == MidiEvent.Type.NOTE_ON) {
                    etNote.setText(ev.note.toString())
                    learnMode = false
                    btnLearn.text = "学习按键"
                    toast("已学习音符 ${ev.note}")
                }
                engine.onMidiEvent(ev)
            }
        }

        override fun onStateChanged(state: MidiService.State, message: String?) {
            runOnUiThread {
                tvStatus.text = when (state) {
                    MidiService.State.SCANNING -> "🔄 $message"
                    MidiService.State.CONNECTING -> "🔗 $message"
                    MidiService.State.CONNECTED -> "✅ $message"
                    MidiService.State.DISCONNECTED -> "⛔ $message"
                    MidiService.State.IDLE -> "💤 $message"
                }
            }
        }
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            midiService = (service as MidiService.LocalBinder).service()
            bound = true
            midiService?.addListener(midiListener)
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            midiService?.removeListener(midiListener)
            midiService = null
            bound = false
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()

        injector = TouchInjector(this)
        injector.setAccessibilityFallback(TouchAccessibilityService.instance())

        engine = MappingEngine(
            tap = { m -> injector.tap(m.x, m.y, !m.isNormalized) },
            down = { m -> injector.down(m.x, m.y, !m.isNormalized) },
            up = { m -> injector.up(m.x, m.y, !m.isNormalized) }
        )
        engine.updateSettings(SettingsStore.load(this))

        setupAdapter()
        setupButtons()
        updateStatusIndicators()
        refreshList()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        } catch (_: Throwable) { }

        try {
            val intent = Intent(this, MidiService::class.java)
            startForegroundServiceCompat(intent)
            bindService(intent, conn, Context.BIND_AUTO_CREATE)
        } catch (_: Throwable) { }

        overlayView = OverlayLayer(this)

        try { ShizukuHelper.ensureRuntime() } catch (_: Throwable) { }
        try { Shizuku.addBinderReceivedListenerSticky { runOnUiThread { refreshShizuku() } } } catch (_: Throwable) { }
        try { Shizuku.addBinderDeadListener { runOnUiThread { refreshShizuku() } } } catch (_: Throwable) { }
    }

    private fun bindViews() {
        tvStatus = findViewById(R.id.tvStatus)
        tvShizuku = findViewById(R.id.tvShizuku)
        tvAccess = findViewById(R.id.tvAccess)
        tvLastEvent = findViewById(R.id.tvLastEvent)
        etNote = findViewById(R.id.etNote)
        etLabel = findViewById(R.id.etLabel)
        btnLearn = findViewById(R.id.btnLearn)
        swTapHold = findViewById(R.id.swTapHold)
        swEnabled = findViewById(R.id.swEnabled)
        etThreshold = findViewById(R.id.etThreshold)
        etInterval = findViewById(R.id.etInterval)
        rvMappings = findViewById(R.id.rvMappings)
    }

    private fun setupAdapter() {
        adapter = MappingAdapter { m ->
            val s = SettingsStore.load(this)
            s.mappings.removeAll { it.note == m.note }
            SettingsStore.save(this, s)
            engine.updateSettings(s)
            refreshList()
            toast("已删除音符 ${m.note}")
        }
        rvMappings.layoutManager = LinearLayoutManager(this)
        rvMappings.adapter = adapter
    }

    private fun setupButtons() {
        findViewById<Button>(R.id.btnScan).setOnClickListener { scan() }
        findViewById<Button>(R.id.btnDisconnect).setOnClickListener { midiService?.disconnect() }
        findViewById<Button>(R.id.btnShizuku).setOnClickListener { grantShizuku() }
        findViewById<Button>(R.id.btnAccess).setOnClickListener { openAccessibility() }
        findViewById<Button>(R.id.btnOverlay).setOnClickListener { requestOverlay() }
        findViewById<Button>(R.id.btnSave).setOnClickListener { saveMapping() }
        findViewById<Button>(R.id.btnPickPoint).setOnClickListener { pickPoint() }

        btnLearn.setOnClickListener {
            learnMode = !learnMode
            btnLearn.text = if (learnMode) "弹奏一个琴键…" else "学习按键"
        }

        findViewById<Button>(R.id.btnClear).setOnClickListener {
            etNote.setText("")
            etLabel.setText("")
        }

        swEnabled.setOnCheckedChangeListener { _, checked ->
            val s = SettingsStore.load(this)
            val ns = s.copy(enabled = checked)
            SettingsStore.save(this, ns)
            engine.updateSettings(ns)
            toast(if (checked) "映射已启用" else "映射已暂停")
        }

        findViewById<Button>(R.id.btnApplySettings).setOnClickListener { applySettings() }
    }

    private fun applySettings() {
        val s = SettingsStore.load(this)
        val thr = etThreshold.text.toString().toIntOrNull() ?: s.velocityThreshold
        val itv = etInterval.text.toString().toLongOrNull() ?: s.minIntervalMs
        val news = s.copy(velocityThreshold = thr, minIntervalMs = itv)
        SettingsStore.save(this, news)
        engine.updateSettings(news)
        toast("设置已保存：力度阈值=$thr 去抖=${itv}ms")
    }

    private fun refreshList() {
        val s = SettingsStore.load(this)
        adapter.submit(s.mappings)
        swEnabled.isChecked = s.enabled
        etThreshold.setText(s.velocityThreshold.toString())
        etInterval.setText(s.minIntervalMs.toString())
    }

    private fun saveMapping() {
        val note = etNote.text.toString().trim().toIntOrNull()
        if (note == null || note !in 0..127) {
            toast("请先学习或输入音符号(0-127)")
            return
        }
        val type = if (swTapHold.isChecked) TriggerType.HOLD else TriggerType.TAP
        val label = etLabel.text.toString().trim()

        val s = SettingsStore.load(this)
        val existing = s.mappings.firstOrNull { it.note == note }
        if (existing != null) {
            val m = existing.copy(type = type, label = label)
            s.mappings.removeAll { it.note == note }
            s.mappings.add(m)
        } else {
            s.mappings.add(KeyMapping(note = note, x = 0.5f, y = 0.6f, isNormalized = true, type = type, label = label))
        }
        SettingsStore.save(this, s)
        engine.updateSettings(s)
        refreshList()
        toast("已保存音符 $note（${if (type == TriggerType.TAP) "单击" else "长按"}）")
    }

    private fun pickPoint() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            requestOverlay()
            return
        }
        overlayView?.onPick = { x, y, nx, ny ->
            val note = etNote.text.toString().trim().toIntOrNull()
            if (note != null && note in 0..127) {
                val s = SettingsStore.load(this)
                val type = if (swTapHold.isChecked) TriggerType.HOLD else TriggerType.TAP
                val label = etLabel.text.toString().trim()
                val m = KeyMapping(note, nx, ny, true, type, label)
                s.mappings.removeAll { it.note == note }
                s.mappings.add(m)
                SettingsStore.save(this, s)
                engine.updateSettings(s)
                refreshList()
                toast("坐标已保存：音符 $note → (${x.toInt()}, ${y.toInt()})")
            } else {
                toast("请先输入/学习音符号再拾取坐标")
            }
            overlayView?.hide()
        }
        overlayView?.show()
    }

    private fun scan() {
        if (!checkBlePermission()) { requestBlePermission(); return }
        midiService?.startScan()
    }

    private fun checkBlePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
                checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun requestBlePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT))
        }
    }

    private fun grantShizuku() {
        ShizukuHelper.request(this) { ok ->
            runOnUiThread {
                toast(if (ok) "Shizuku 授权成功" else "Shizuku 授权失败（请先启动 Shizuku）")
                refreshShizuku()
            }
        }
    }

    private fun refreshShizuku() {
        try {
            tvShizuku.text = if (ShizukuHelper.isGranted()) "✅ Shizuku 已授权" else "❌ Shizuku 未授权"
        } catch (_: Throwable) {
            tvShizuku.text = "Shizuku 状态未知"
        }
    }

    private fun openAccessibility() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun requestOverlay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        if (overlayView?.isShowing() == false) overlayView?.show()
    }

    private fun updateStatusIndicators() {
        refreshShizuku()
        tvAccess.text = if (isAccessibilityEnabled()) "✅ 无障碍已开启" else "❌ 无障碍未开启"
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = ComponentName(this, TouchAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onResume() {
        super.onResume()
        updateStatusIndicators()
        refreshList()
        injector.setAccessibilityFallback(TouchAccessibilityService.instance())
    }

    override fun onDestroy() {
        if (bound) {
            midiService?.removeListener(midiListener)
            unbindService(conn)
        }
        overlayView?.dismiss()
        super.onDestroy()
    }

    private fun startForegroundServiceCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
    }
}
