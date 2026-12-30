package com.yannottamm.listener

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastAutoRebindAtMs = 0L

    private lateinit var tvPermissionStatus: TextView
    private lateinit var tvServiceConnectionStatus: TextView
    private lateinit var tvBatteryStatus: TextView
    private lateinit var tvRestrictedHint: TextView
    private lateinit var btnOpenPermission: MaterialButton
    private lateinit var btnForceRebind: MaterialButton
    private lateinit var btnScanActive: MaterialButton
    private lateinit var btnOpenBattery: MaterialButton
    private lateinit var btnOpenAppInfo: MaterialButton
    private lateinit var switchEnabled: MaterialSwitch
    private lateinit var switchStrictFilter: MaterialSwitch
    private lateinit var switchKeepAlive: MaterialSwitch
    private lateinit var tilApiUrl: TextInputLayout
    private lateinit var etApiUrl: TextInputEditText
    private lateinit var tilSecret: TextInputLayout
    private lateinit var etSecret: TextInputEditText
    private lateinit var tilPackages: TextInputLayout
    private lateinit var etPackages: TextInputEditText
    private lateinit var btnPickApps: MaterialButton
    private lateinit var btnSave: MaterialButton
    private lateinit var btnTest: MaterialButton
    private lateinit var tvTestResult: TextView
    private lateinit var btnClearLogs: MaterialButton
    private lateinit var tvLogs: TextView

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Prefs.KEY_LOGS) {
            runOnUiThread { refreshLogs() }
        }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                Prefs.setKeepAliveEnabled(this, true)
                KeepAliveService.sync(this)
            } else {
                switchKeepAlive.isChecked = false
                Prefs.setKeepAliveEnabled(this, false)
                showTestBanner("Izin notifikasi diperlukan untuk Mode Kasir 24/7.", isError = true)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applyEdgeToEdgeInsets()
        bindViews()
        loadInitialValues()
        bindActions()
    }

    override fun onStart() {
        super.onStart()
        Prefs.registerOnChangeListener(this, prefListener)
        ListenerState.setCallback {
            runOnUiThread { refreshHealthStatus() }
        }
    }

    private val refreshStatusRunnable = Runnable {
        if (!isFinishing && !isDestroyed) {
            refreshHealthStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        val now = System.currentTimeMillis()
        if (isNotificationAccessGranted() && !ListenerState.isConnected() && now - lastAutoRebindAtMs >= 10_000L) {
            lastAutoRebindAtMs = now
            ListenerRebinder.forceRebind(this)
            mainHandler.removeCallbacks(refreshStatusRunnable)
            mainHandler.postDelayed(refreshStatusRunnable, 1500L)
        }
        refreshHealthStatus()
        refreshLogs()
    }

    override fun onStop() {
        mainHandler.removeCallbacks(refreshStatusRunnable)
        ListenerState.setCallback(null)
        Prefs.unregisterOnChangeListener(this, prefListener)
        super.onStop()
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun applyEdgeToEdgeInsets() {
        val rootScroll = findViewById<ScrollView>(R.id.rootScroll)
        val container = findViewById<View>(R.id.contentContainer)
        val basePadLeft = container.paddingLeft
        val basePadTop = container.paddingTop
        val basePadRight = container.paddingRight
        val basePadBottom = container.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootScroll) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            container.setPadding(
                basePadLeft + bars.left,
                basePadTop + bars.top,
                basePadRight + bars.right,
                basePadBottom + bars.bottom
            )
            insets
        }
    }

    private fun bindViews() {
        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        tvServiceConnectionStatus = findViewById(R.id.tvServiceConnectionStatus)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
        tvRestrictedHint = findViewById(R.id.tvRestrictedHint)
        btnOpenPermission = findViewById(R.id.btnOpenPermission)
        btnForceRebind = findViewById(R.id.btnForceRebind)
        btnScanActive = findViewById(R.id.btnScanActive)
        btnOpenBattery = findViewById(R.id.btnOpenBattery)
        btnOpenAppInfo = findViewById(R.id.btnOpenAppInfo)
        switchEnabled = findViewById(R.id.switchEnabled)
        switchStrictFilter = findViewById(R.id.switchStrictFilter)
        switchKeepAlive = findViewById(R.id.switchKeepAlive)
        tilApiUrl = findViewById(R.id.tilApiUrl)
        etApiUrl = findViewById(R.id.etApiUrl)
        tilSecret = findViewById(R.id.tilSecret)
        etSecret = findViewById(R.id.etSecret)
        tilPackages = findViewById(R.id.tilPackages)
        etPackages = findViewById(R.id.etPackages)
        btnPickApps = findViewById(R.id.btnPickApps)
        btnSave = findViewById(R.id.btnSave)
        btnTest = findViewById(R.id.btnTest)
        tvTestResult = findViewById(R.id.tvTestResult)
        btnClearLogs = findViewById(R.id.btnClearLogs)
        tvLogs = findViewById(R.id.tvLogs)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            btnOpenBattery.visibility = View.GONE
        }
    }

    private fun loadInitialValues() {
        etApiUrl.setText(Prefs.getApiUrl(this))
        etSecret.setText(Prefs.getSecret(this))
        etPackages.setText(Prefs.getAllowedPackages(this).joinToString(","))
        switchEnabled.isChecked = Prefs.isEnabled(this)
        switchStrictFilter.isChecked = Prefs.isStrictFilterEnabled(this)
        switchKeepAlive.isChecked = Prefs.isKeepAliveEnabled(this)
    }

    private fun bindActions() {
        clearErrorOnEdit(etApiUrl, tilApiUrl)
        clearErrorOnEdit(etSecret, tilSecret)
        clearErrorOnEdit(etPackages, tilPackages)

        switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setEnabled(this, isChecked)
            KeepAliveService.sync(this)
        }

        switchStrictFilter.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setStrictFilterEnabled(this, isChecked)
        }

        switchKeepAlive.setOnCheckedChangeListener { _, isChecked ->
            if (!isChecked) {
                Prefs.setKeepAliveEnabled(this, false)
                KeepAliveService.sync(this)
                return@setOnCheckedChangeListener
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    return@setOnCheckedChangeListener
                }
            }

            Prefs.setKeepAliveEnabled(this, true)
            KeepAliveService.sync(this)
        }

        btnOpenPermission.setOnClickListener { openNotificationListenerSettings() }
        btnForceRebind.setOnClickListener {
            if (!isNotificationAccessGranted()) {
                Toast.makeText(this, "Aktifkan izin Akses Notifikasi terlebih dahulu.", Toast.LENGTH_SHORT).show()
                openNotificationListenerSettings()
                return@setOnClickListener
            }
            lastAutoRebindAtMs = System.currentTimeMillis()
            ListenerRebinder.forceRebind(this)
            Prefs.appendLog(this, "Memaksa sambung ulang service...")
            Toast.makeText(this, "Menyambungkan ulang service listener...", Toast.LENGTH_SHORT).show()
            mainHandler.removeCallbacks(refreshStatusRunnable)
            mainHandler.postDelayed(refreshStatusRunnable, 1500L)
        }
        btnScanActive.setOnClickListener {
            val activeService = ListenerState.getActiveService()
            if (activeService == null) {
                if (isNotificationAccessGranted()) {
                    ListenerRebinder.forceRebind(this)
                    mainHandler.removeCallbacks(refreshStatusRunnable)
                    mainHandler.postDelayed(refreshStatusRunnable, 1500L)
                    Toast.makeText(this, "Service sedang disambungkan ulang. Coba tekan lagi sebentar.", Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, "Aktifkan izin Akses Notifikasi terlebih dahulu.", Toast.LENGTH_SHORT).show()
                }
                return@setOnClickListener
            }
            val result = activeService.scanActiveNotifications()
            refreshLogs()
            Toast.makeText(this, result, Toast.LENGTH_LONG).show()
        }
        btnOpenBattery.setOnClickListener { openBatterySettings() }
        btnOpenAppInfo.setOnClickListener { openAppInfoSettings() }

        btnPickApps.setOnClickListener {
            val current = etPackages.text?.toString()
                .orEmpty()
                .split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
            InstalledAppPicker.show(this, current, executor) { selected ->
                val csv = selected.joinToString(",")
                etPackages.setText(csv)
                tilPackages.error = null
                Prefs.setAllowedPackages(this, csv)
                Toast.makeText(
                    this,
                    "${selected.size} aplikasi dipilih & disimpan",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        btnSave.setOnClickListener {
            if (validateAndPersistForm()) {
                Toast.makeText(this, "Pengaturan disimpan", Toast.LENGTH_SHORT).show()
            }
        }

        btnTest.setOnClickListener {
            if (!validateAndPersistForm()) return@setOnClickListener
            val url = Prefs.getApiUrl(this)
            val secret = Prefs.getSecret(this)
            runConnectionTest(url, secret)
        }

        btnClearLogs.setOnClickListener {
            Prefs.clearLogs(this)
            refreshLogs()
        }
    }

    private fun clearErrorOnEdit(editText: TextInputEditText, layout: TextInputLayout) {
        editText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                layout.error = null
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun validateAndPersistForm(): Boolean {
        val rawUrl = etApiUrl.text?.toString().orEmpty()
        val rawSecret = etSecret.text?.toString()?.trim().orEmpty()
        val rawPackages = etPackages.text?.toString().orEmpty()

        var valid = true

        val urlCheck = UrlValidator.validateWebhookUrl(rawUrl, BuildConfig.DEBUG)
        if (!urlCheck.valid) {
            tilApiUrl.error = urlCheck.error
            valid = false
        } else {
            tilApiUrl.error = null
        }

        if (rawSecret.isEmpty()) {
            tilSecret.error = "Listener secret wajib diisi."
            valid = false
        } else {
            tilSecret.error = null
        }

        val packages = rawPackages.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (packages.isEmpty()) {
            tilPackages.error = "Isi minimal satu package aplikasi merchant."
            valid = false
        } else {
            tilPackages.error = null
        }

        if (!valid) return false

        Prefs.setApiUrl(this, urlCheck.normalizedUrl)
        Prefs.setSecret(this, rawSecret)
        Prefs.setAllowedPackages(this, packages.joinToString(","))

        if (!urlCheck.warning.isNullOrEmpty()) {
            showTestBanner(urlCheck.warning, isError = false, isWarning = true)
        }
        return true
    }

    private fun runConnectionTest(url: String, secret: String) {
        btnTest.isEnabled = false
        btnTest.text = "Menguji koneksi..."
        showTestBanner("Menghubungi server webhook...", isError = false)

        executor.execute {
            try {
                val res = ApiClient.ping(url, secret, allowCleartext = BuildConfig.DEBUG)
                val (message, isErr) = formatPingResult(res)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    btnTest.isEnabled = true
                    btnTest.text = "Test Koneksi"
                    showTestBanner(message, isError = isErr)
                }
            } catch (e: Exception) {
                val msg = "Tidak dapat terhubung ke server: ${e.message ?: "periksa koneksi internet dan URL"}."
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    btnTest.isEnabled = true
                    btnTest.text = "Test Koneksi"
                    showTestBanner(msg, isError = true)
                }
            }
        }
    }

    private fun formatPingResult(res: ApiResponse): Pair<String, Boolean> {
        return if (res.ok) {
            val mode = try {
                JSONObject(res.body).optString("payment_verify_mode", "").ifBlank { "terhubung" }
            } catch (_: Exception) {
                "terhubung (respons non-JSON)"
            }
            "Terhubung! Status/mode server: $mode." to false
        } else {
            when (res.statusCode) {
                401, 403 -> "Secret ditolak server (HTTP ${res.statusCode}). Pastikan sama dengan LISTENER_SECRET." to true
                404 -> "Endpoint /api/listener/ping tidak ditemukan (HTTP 404). Cek URL webhook Anda." to true
                else -> "Server mengembalikan HTTP ${res.statusCode}. Periksa log backend." to true
            }
        }
    }

    private fun showTestBanner(message: String, isError: Boolean, isWarning: Boolean = false) {
        tvTestResult.visibility = View.VISIBLE
        tvTestResult.text = message
        val colorRes = when {
            isError -> R.color.status_error
            isWarning -> R.color.status_warn
            else -> R.color.status_ok
        }
        tvTestResult.setTextColor(ContextCompat.getColor(this, colorRes))
    }

    private fun openNotificationListenerSettings() {
        try {
            startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Buka Pengaturan -> Akses Notifikasi secara manual.", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openBatterySettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                return
            } catch (_: Exception) {
                // Fall back to App Info
            }
        }
        openAppInfoSettings()
    }

    private fun openAppInfoSettings() {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak dapat membuka Info Aplikasi.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun isNotificationAccessGranted(): Boolean {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(this)
        return packageName in enabledPackages
    }

    private fun refreshHealthStatus() {
        val granted = isNotificationAccessGranted()
        tvPermissionStatus.text = if (granted) {
            "Izin Akses Notifikasi: AKTIF"
        } else {
            "Izin Akses Notifikasi: BELUM AKTIF"
        }
        tvPermissionStatus.setTextColor(
            ContextCompat.getColor(this, if (granted) R.color.status_ok else R.color.status_error)
        )

        val connected = ListenerState.isConnected()
        tvServiceConnectionStatus.text = when {
            !granted -> "Koneksi Service: Menunggu izin akses notifikasi"
            connected -> "Koneksi Service: TERHUBUNG (siap membaca notifikasi)"
            else -> "Koneksi Service: TERPUTUS sementara (Android sedang menyambungkan ulang)"
        }
        tvServiceConnectionStatus.setTextColor(
            ContextCompat.getColor(
                this,
                if (granted && connected) R.color.status_ok else R.color.status_warn
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
            tvBatteryStatus.text = if (ignoring) {
                "Optimasi Baterai: TIDAK DIBATASI (aman 24/7)"
            } else {
                "Optimasi Baterai: DIBATASI (disarankan atur ke Tanpa Batasan)"
            }
            tvBatteryStatus.setTextColor(
                ContextCompat.getColor(this, if (ignoring) R.color.status_ok else R.color.status_warn)
            )
        } else {
            tvBatteryStatus.text = "Optimasi Baterai: Tidak diperlukan (Android < 6.0)"
            tvBatteryStatus.setTextColor(ContextCompat.getColor(this, R.color.status_ok))
        }

        tvRestrictedHint.visibility =
            if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) View.VISIBLE else View.GONE
        btnForceRebind.isEnabled = granted
        btnScanActive.isEnabled = granted
    }

    private fun refreshLogs() {
        val logs = Prefs.getLogs(this)
        tvLogs.text = if (logs.isEmpty()) {
            "Belum ada aktivitas atau notifikasi pembayaran yang masuk."
        } else {
            logs.joinToString("\n")
        }
    }
}
