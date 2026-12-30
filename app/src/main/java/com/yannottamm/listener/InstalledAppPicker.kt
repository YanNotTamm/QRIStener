package com.yannottamm.listener

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import java.util.Locale
import java.util.concurrent.ExecutorService

data class AppEntry(
    val label: String,
    val packageName: String,
    val isSelected: Boolean = false
)

data class InstalledAppInfo(
    val label: String,
    val packageName: String,
    val icon: Drawable?
)

object InstalledAppPicker {
    private val merchantKeywords = listOf(
        "dana", "gojek", "gobiz", "gopay", "shopee", "qris", "ovo", "linkaja",
        "bca", "bri", "bni", "mandiri", "livin", "bsi", "cimb", "seabank",
        "jago", "merchant", "kasir", "moka", "majoo", "pay", "bank"
    )

    fun isLikelyMerchantApp(label: String, packageName: String): Boolean {
        val hay = "${label.lowercase(Locale.ROOT)} ${packageName.lowercase(Locale.ROOT)}"
        return merchantKeywords.any { kw -> hay.contains(kw) }
    }

    fun filterAndSort(
        entries: List<AppEntry>,
        selectedPackages: Set<String>,
        query: String
    ): List<AppEntry> {
        val q = query.trim().lowercase(Locale.ROOT)
        return entries
            .filter { entry ->
                q.isEmpty() ||
                    entry.label.lowercase(Locale.ROOT).contains(q) ||
                    entry.packageName.lowercase(Locale.ROOT).contains(q)
            }
            .map { entry ->
                entry.copy(isSelected = entry.packageName in selectedPackages)
            }
            .sortedWith(
                compareByDescending<AppEntry> { it.isSelected }
                    .thenByDescending { isLikelyMerchantApp(it.label, it.packageName) }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
                    .thenBy { it.packageName }
            )
    }

    fun mergeSelectedPackages(
        existingPackages: Set<String>,
        installedPackages: Set<String>,
        chosenFromDialog: Set<String>
    ): List<String> {
        val preservedManual = existingPackages
            .map { it.trim() }
            .filter { it.isNotEmpty() && it !in installedPackages }
        val chosenSorted = chosenFromDialog
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
        return (preservedManual + chosenSorted).distinct()
    }

    fun loadInstalledApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seen = HashSet<String>()
        val result = mutableListOf<InstalledAppInfo>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seen.add(pkg)) continue
            val label = try {
                ri.loadLabel(pm).toString().trim().ifEmpty { pkg }
            } catch (_: Exception) {
                pkg
            }
            val icon = try {
                ri.loadIcon(pm)
            } catch (_: Exception) {
                null
            }
            result.add(InstalledAppInfo(label = label, packageName = pkg, icon = icon))
        }
        return result
    }

    fun show(
        activity: AppCompatActivity,
        currentPackages: Set<String>,
        executor: ExecutorService,
        onApply: (List<String>) -> Unit
    ) {
        Toast.makeText(activity, "Memuat daftar aplikasi...", Toast.LENGTH_SHORT).show()
        executor.execute {
            val installed = try {
                loadInstalledApps(activity.applicationContext)
            } catch (_: Exception) {
                emptyList()
            }

            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (installed.isEmpty()) {
                    Toast.makeText(
                        activity,
                        "Tidak ada aplikasi yang bisa ditampilkan. Anda tetap bisa mengetik package manual.",
                        Toast.LENGTH_LONG
                    ).show()
                    return@runOnUiThread
                }

                showLoadedDialog(activity, installed, currentPackages, onApply)
            }
        }
    }

    private fun showLoadedDialog(
        activity: AppCompatActivity,
        installed: List<InstalledAppInfo>,
        currentPackages: Set<String>,
        onApply: (List<String>) -> Unit
    ) {
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_app_picker, null)
        val etSearch = dialogView.findViewById<TextInputEditText>(R.id.etAppSearch)
        val tvCount = dialogView.findViewById<TextView>(R.id.tvAppPickerCount)
        val listView = dialogView.findViewById<ListView>(R.id.lvInstalledApps)

        val iconByPkg = installed.associateBy({ it.packageName }, { it.icon })
        val allEntries = installed.map { AppEntry(it.label, it.packageName) }
        val installedPkgSet = installed.map { it.packageName }.toSet()
        val selected = currentPackages.filter { it in installedPkgSet }.toMutableSet()

        var visibleEntries = filterAndSort(allEntries, selected, "")
        val adapter = AppListAdapter(activity, visibleEntries, iconByPkg)
        listView.adapter = adapter

        fun updateCount() {
            val manualCount = currentPackages.count { it.isNotBlank() && it !in installedPkgSet }
            val text = if (manualCount > 0) {
                "${selected.size} dipilih (+$manualCount manual tidak terpasang)"
            } else {
                "${selected.size} aplikasi dipilih"
            }
            tvCount.text = text
        }

        fun refreshList(query: String) {
            visibleEntries = filterAndSort(allEntries, selected, query)
            adapter.updateItems(visibleEntries)
            updateCount()
        }

        updateCount()

        listView.setOnItemClickListener { _, _, position, _ ->
            val item = visibleEntries.getOrNull(position) ?: return@setOnItemClickListener
            if (!selected.add(item.packageName)) {
                selected.remove(item.packageName)
            }
            visibleEntries = visibleEntries.map { entry ->
                if (entry.packageName == item.packageName) {
                    entry.copy(isSelected = entry.packageName in selected)
                } else {
                    entry
                }
            }
            adapter.updateItems(visibleEntries)
            updateCount()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshList(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        MaterialAlertDialogBuilder(activity)
            .setTitle("Pilih Aplikasi Merchant")
            .setView(dialogView)
            .setNegativeButton("Batal", null)
            .setPositiveButton("Terapkan") { _, _ ->
                val merged = mergeSelectedPackages(currentPackages, installedPkgSet, selected)
                onApply(merged)
            }
            .show()
    }

    private class AppListAdapter(
        context: Context,
        private var items: List<AppEntry>,
        private val icons: Map<String, Drawable?>
    ) : BaseAdapter() {
        private val inflater = LayoutInflater.from(context)

        fun updateItems(newItems: List<AppEntry>) {
            items = newItems
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): AppEntry = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: inflater.inflate(R.layout.item_app_picker, parent, false)
            val holder = (view.tag as? ViewHolder) ?: ViewHolder(
                icon = view.findViewById(R.id.ivAppIcon),
                label = view.findViewById(R.id.tvAppLabel),
                pkg = view.findViewById(R.id.tvAppPackage),
                check = view.findViewById(R.id.cbAppSelected)
            ).also { view.tag = it }

            val entry = items[position]
            holder.label.text = entry.label
            holder.pkg.text = entry.packageName
            holder.check.isChecked = entry.isSelected
            val drawable = icons[entry.packageName]
            if (drawable != null) {
                holder.icon.setImageDrawable(drawable)
            } else {
                holder.icon.setImageResource(android.R.drawable.sym_def_app_icon)
            }
            return view
        }

        private class ViewHolder(
            val icon: ImageView,
            val label: TextView,
            val pkg: TextView,
            val check: CheckBox
        )
    }
}
