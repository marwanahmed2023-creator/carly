package com.marwanahmed.carly

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.util.UUID

class MainActivity : Activity() {
    private val serviceId = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
    private val charId = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    private val handler = Handler(Looper.getMainLooper())
    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private val found = linkedMapOf<String, BluetoothDevice>()
    private var gatt: BluetoothGatt? = null
    private var uart: BluetoothGattCharacteristic? = null
    private var speed = 180
    private var active = false
    private var stopping = false
    private lateinit var status: TextView
    private lateinit var deviceLabel: TextView
    private lateinit var connectButton: Button
    private lateinit var speedLabel: TextView
    private lateinit var speedBar: SeekBar
    private lateinit var controlViews: List<View>

    private val bg = Color.rgb(8, 13, 24)
    private val panel = Color.rgb(16, 26, 43)
    private val cyan = Color.rgb(57, 230, 239)
    private val white = Color.rgb(237, 247, 255)
    private val muted = Color.rgb(130, 148, 173)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        buildUi()
        updateConnected(false)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun text(value: String, size: Float, color: Int = white, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = value; textSize = size; setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun button(value: String, size: Float = 23f, color: Int = white): Button =
        Button(this).apply {
            text = value; textSize = size; setTextColor(color)
            isAllCaps = false
            setBackgroundColor(Color.rgb(27, 46, 71))
            minWidth = 0; minHeight = 0
            setPadding(dp(3), dp(2), dp(3), dp(2))
        }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(5), dp(10), dp(6))
            setBackgroundColor(bg)
        }
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        top.addView(text("C  CARLY", 19f, cyan, true), LinearLayout.LayoutParams(0, dp(40), 1f))
        status = text("NOT CONNECTED", 11f, muted, true)
        top.addView(status, LinearLayout.LayoutParams(dp(150), dp(40)))
        connectButton = button("CONNECT BLE", 12f, cyan).apply { setOnClickListener { startScan() } }
        top.addView(connectButton, LinearLayout.LayoutParams(dp(145), dp(40)))
        root.addView(top)

        val deviceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(5), dp(12), dp(5)); setBackgroundColor(panel)
        }
        val deviceInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        deviceLabel = text("No robot selected", 13f, white, true)
        deviceInfo.addView(deviceLabel)
        deviceInfo.addView(text("HM-10 BLE UART · FFE0 / FFE1", 9f, muted))
        deviceRow.addView(deviceInfo, LinearLayout.LayoutParams(0, dp(40), 1f))
        val disconnect = button("DISCONNECT", 10f, muted)
        disconnect.setOnClickListener { send("S"); gatt?.disconnect(); closeGatt() }
        deviceRow.addView(disconnect)
        root.addView(deviceRow)

        val body = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; weightSum = 1f }
        val drivePanel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; weightSum = 1f
            setBackgroundColor(panel); setPadding(dp(8), dp(5), dp(8), dp(5))
        }
        val dpad = makeDpad()
        drivePanel.addView(dpad, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        val centre = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        centre.addView(text("⬡", 45f, cyan, true), LinearLayout.LayoutParams(dp(90), 0, 1f))
        val stop = button("■  STOP", 12f, Color.rgb(255, 182, 194)).apply {
            setBackgroundColor(Color.rgb(84, 30, 49))
            setOnClickListener { emergencyStop() }
        }
        centre.addView(stop, LinearLayout.LayoutParams(dp(150), dp(52)))
        drivePanel.addView(centre, LinearLayout.LayoutParams(dp(170), ViewGroup.LayoutParams.MATCH_PARENT))
        drivePanel.addView(makeActions(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        body.addView(drivePanel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, .76f))

        val speedPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8)); setBackgroundColor(panel)
        }
        speedPanel.addView(text("DRIVE POWER", 11f, muted, true))
        speedLabel = text("180 / 255", 25f, cyan, true)
        speedPanel.addView(speedLabel, LinearLayout.LayoutParams(-1, dp(48)))
        val speedButtons = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        val minus = button("−", 23f)
        val plus = button("+", 23f)
        minus.setOnClickListener { changeSpeed(speed - 15) }
        plus.setOnClickListener { changeSpeed(speed + 15) }
        speedButtons.addView(minus, LinearLayout.LayoutParams(dp(42), dp(42)))
        speedButtons.addView(plus, LinearLayout.LayoutParams(dp(42), dp(42)))
        speedPanel.addView(speedButtons)
        speedBar = SeekBar(this).apply {
            max = 17; progress = 12
            progressTintList = android.content.res.ColorStateList.valueOf(cyan)
            thumbTintList = android.content.res.ColorStateList.valueOf(cyan)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) changeSpeed(p * 15) }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        speedPanel.addView(speedBar, LinearLayout.LayoutParams(-1, dp(45)))
        speedPanel.addView(text("15-POINT STEPS", 9f, muted))
        body.addView(speedPanel, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, .24f))
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        controlViews = listOf(dpad, centre, stop, speedPanel, minus, plus, speedBar) + drivePanel.childrenViews()
    }

    private fun LinearLayout.childrenViews(): List<View> = (0 until childCount).map { getChildAt(it) }

    private fun makeDpad(): View {
        val grid = GridLayout(this).apply { rowCount = 3; columnCount = 3; alignmentMode = GridLayout.ALIGN_BOUNDS }
        val commands = arrayOf("", "F", "", "L", "", "R", "", "B", "")
        val glyphs = arrayOf("", "▲", "", "◀", "", "▶", "", "▼", "")
        commands.forEachIndexed { i, cmd ->
            val b = if (cmd.isEmpty()) View(this) else button(glyphs[i], 21f)
            if (cmd.isEmpty()) b.visibility = View.INVISIBLE else bindHold(b, cmd)
            grid.addView(b, GridLayout.LayoutParams(
                GridLayout.spec(i / 3, 1f), GridLayout.spec(i % 3, 1f)
            ).apply { width = 0; height = 0; setMargins(dp(3), dp(3), dp(3), dp(3)) })
        }
        return grid
    }

    private fun makeActions(): View {
        val grid = GridLayout(this).apply { rowCount = 2; columnCount = 2 }
        listOf("F" to "△", "R" to "○", "L" to "□", "B" to "×").forEachIndexed { i, pair ->
            val b = button(pair.second, 22f)
            bindHold(b, pair.first)
            grid.addView(b, GridLayout.LayoutParams(
                GridLayout.spec(i / 2, 1f), GridLayout.spec(i % 2, 1f)
            ).apply { width = 0; height = 0; setMargins(dp(5), dp(5), dp(5), dp(5)) })
        }
        return grid
    }

    private fun bindHold(view: View, command: String) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { if (uart != null && !stopping) { active = true; send(command); v.alpha = .65f }; true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (active) { active = false; send("S") }; v.alpha = 1f; true }
                else -> true
            }
        }
    }

    private fun updateConnected(connected: Boolean) {
        status.text = if (connected) "● CONNECTED" else "● NOT CONNECTED"
        status.setTextColor(if (connected) Color.rgb(72, 237, 170) else muted)
        connectButton.text = if (connected) "CONNECTED" else "CONNECT BLE"
        connectButton.isEnabled = !connected
        controlViews.forEach { it.isEnabled = connected }
    }

    private fun permissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31)
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    private fun startScan() {
        val missing = permissions().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) { requestPermissions(missing.toTypedArray(), 10); return }
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter
        if (adapter == null || !adapter.isEnabled) {
            startActivity(android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)); return
        }
        found.clear()
        scanner = adapter.bluetoothLeScanner
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        scanCallback = object : ScanCallback() {
            private fun remember(result: ScanResult) {
                val d = result.device
                val key = d.address
                if (!found.containsKey(key)) {
                    found[key] = d
                    runOnUiThread { deviceLabel.text = "Searching…  ${found.size} devices found" }
                }
            }
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                remember(result)
            }
            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { remember(it) }
            }
            override fun onScanFailed(errorCode: Int) {
                runOnUiThread { toast("BLE scan failed: $errorCode") }
            }
        }
        try {
            val activeScanner = scanner
            if (activeScanner == null) {
                toast("This phone does not provide a BLE scanner.")
                return
            }
            activeScanner.startScan(null, settings, scanCallback)
            handler.postDelayed({ stopScan(); showDevices() }, 15000)
            deviceLabel.text = "Scanning for BLE devices…"
        } catch (e: SecurityException) { toast("Bluetooth permission is needed.") }
    }

    private fun stopScan() {
        try { if (checkSelfPermissionSafe(Manifest.permission.BLUETOOTH_SCAN)) scanner?.stopScan(scanCallback) } catch (_: Exception) {}
        scanCallback = null
    }

    private fun checkSelfPermissionSafe(permission: String) =
        Build.VERSION.SDK_INT < 31 || checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun showDevices() {
        if (found.isEmpty()) { toast("No BLE devices found. Move closer and try again."); deviceLabel.text = "No robot selected"; return }
        val devices = found.values.toList()
        val names = devices.mapIndexed { i, d ->
            val name = try { d.name } catch (_: SecurityException) { null }
            "${name ?: "BLE device"}   ·   ${d.address}"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Choose your Carly robot")
            .setItems(names) { _, which -> connectTo(devices[which]) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun connectTo(device: BluetoothDevice) {
        try {
            deviceLabel.text = try { device.name ?: device.address } catch (_: Exception) { device.address }
            gatt = device.connectGatt(this, false, object : BluetoothGattCallback() {
                override fun onConnectionStateChange(g: BluetoothGatt, statusCode: Int, newState: Int) {
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        g.discoverServices()
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                        runOnUiThread { uart = null; updateConnected(false); deviceLabel.text = "Connection lost" }
                        g.close()
                    }
                }
                override fun onServicesDiscovered(g: BluetoothGatt, statusCode: Int) {
                    val service = g.getService(serviceId)
                    val characteristic = service?.getCharacteristic(charId)
                    runOnUiThread {
                        if (statusCode == BluetoothGatt.GATT_SUCCESS && characteristic != null) {
                            uart = characteristic
                            updateConnected(true)
                            send("S")
                            deviceLabel.text = "Connected · ${deviceLabel.text}"
                        } else {
                            toast("FFE0 / FFE1 UART not found on this device.")
                            g.disconnect()
                        }
                    }
                }
            }, BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) { toast("Bluetooth permission is needed.") }
    }

    private fun send(command: String) {
        val g = gatt ?: return
        val c = uart ?: return
        try {
            c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, command.toByteArray(Charsets.UTF_8), BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
            } else {
                @Suppress("DEPRECATION")
                c.value = command.toByteArray(Charsets.UTF_8)
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        } catch (_: Exception) { }
    }

    private fun emergencyStop() {
        if (uart == null || stopping) return
        stopping = true; active = false
        send("B")
        handler.postDelayed({ send("S"); stopping = false }, 1000)
    }

    private fun changeSpeed(next: Int) {
        if (uart == null) return
        val target = (next.coerceIn(0, 255) / 15) * 15
        val steps = (target - speed) / 15
        if (steps != 0) {
            repeat(kotlin.math.abs(steps)) { send(if (steps > 0) "+" else "-") }
            speed = target
            speedLabel.text = "$speed / 255"
            speedBar.progress = speed / 15
        }
    }

    private fun closeGatt() {
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null; uart = null; stopping = false; active = false
        updateConnected(false); deviceLabel.text = "No robot selected"
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) startScan()
        else if (requestCode == 10) toast("Bluetooth permissions were not granted.")
    }

    override fun onDestroy() {
        stopScan()
        if (uart != null) send("S")
        closeGatt()
        super.onDestroy()
    }
}
