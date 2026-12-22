package com.yannottamm.listener

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import org.json.JSONObject
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()

    private lateinit var tvPermissionStatus: TextView
    private lateinit var btnOpenPermission: Button
    private lateinit var switchEnabled: Switch
    private lateinit var etApiUrl: EditText
    private lateinit var etSecret: EditText
    private lateinit var etPackages: EditText
    private lateinit var btnSave: Button
    private lateinit var btnTest: Button
    private lateinit var tvLogs: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvPermissionStatus = findViewById(R.id.tvPermissionStatus)
        btnOpenPermission = findViewById(R.id.btnOpenPermission)
        switchEnabled = findViewById(R.id.switchEnabled)
        etApiUrl = findViewById(R.id.etApiUrl)
        etSecret = findViewById(R.id.etSecret)
        etPackages = findViewById(R.id.etPackages)
        btnSave = findViewById(R.id.btnSave)
        btnTest = findViewById(R.id.btnTest)
        tvLogs = findViewById(R.id.tvLogs)

        etApiUrl.setText(Prefs.getApiUrl(this))
        etSecret.setText(Prefs.getSecret(this))
        etPackages.setText(Prefs.getAllowedPackages(this).joinToString(","))
        switchEnabled.isChecked = Prefs.isEnabled(this)

        switchEnabled.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setEnabled(this, isChecked)
        }

        btnOpenPermission.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        btnSave.setOnClickListener {
            Prefs.setApiUrl(this, etApiUrl.text.toString())
            Prefs.setSecret(this, etSecret.text.toString())
            Prefs.setAllowedPackages(this, etPackages.text.toString())
            Toast.makeText(this, "Pengaturan disimpan", Toast.LENGTH_SHORT).show()
        }

        btnTest.setOnClickListener {
            val url = etApiUrl.text.toString().trim()
            val secret = etSecret.text.toString().trim()
            Prefs.setApiUrl(this, url)
            Prefs.setSecret(this, secret)
            executor.execute {
                try {
                    val res = ApiClient.ping(url, secret)
                    val msg = if (res.ok) {
                        val mode = JSONObject(res.body).optString("payment_verify_mode", "manual")
                        "Terhubung! Mode Owner: $mode"
                    } else {
                        "Gagal (${res.statusCode}): ${res.body}"
                    }
                    runOnUiThread {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        refreshLogs()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshLogs()
    }

    private fun refreshPermissionStatus() {
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(this)
        val granted = packageName in enabledPackages
        tvPermissionStatus.text = if (granted) {
            "Izin Akses Notifikasi: AKTIF"
        } else {
            "Izin Akses Notifikasi: BELUM AKTIF (klik tombol di bawah)"
        }
    }

    private fun refreshLogs() {
        val logs = Prefs.getLogs(this)
        tvLogs.text = if (logs.isEmpty()) {
            "Belum ada notifikasi Gojek Merchant yang masuk."
        } else {
            logs.joinToString("\n")
        }
    }
}
