package com.yannottamm.listener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstalledAppPickerTest {

    private val sampleApps = listOf(
        AppEntry("Calculator", "com.android.calculator2"),
        AppEntry("Gallery", "com.android.gallery3d"),
        AppEntry("Shopee Partner", "com.shopee.partner"),
        AppEntry("DANA", "id.dana"),
        AppEntry("GoBiz", "com.gojek.gobiz"),
        AppEntry("WhatsApp", "com.whatsapp")
    )

    @Test
    fun prioritizesSelectedThenMerchantAppsThenAlphabetical() {
        val sorted = InstalledAppPicker.filterAndSort(
            entries = sampleApps,
            selectedPackages = setOf("com.whatsapp"),
            query = ""
        )

        assertEquals("com.whatsapp", sorted[0].packageName)
        assertTrue(sorted[0].isSelected)

        // Merchant/payment apps must appear before unrelated apps
        assertEquals("id.dana", sorted[1].packageName)
        assertEquals("com.gojek.gobiz", sorted[2].packageName)
        assertEquals("com.shopee.partner", sorted[3].packageName)

        // Remaining unrelated apps alphabetical
        assertEquals("com.android.calculator2", sorted[4].packageName)
        assertEquals("com.android.gallery3d", sorted[5].packageName)
    }

    @Test
    fun searchesByLabelAndPackageNameCaseInsensitive() {
        val byLabel = InstalledAppPicker.filterAndSort(sampleApps, emptySet(), "gobiz")
        assertEquals(listOf("com.gojek.gobiz"), byLabel.map { it.packageName })

        val byPkg = InstalledAppPicker.filterAndSort(sampleApps, emptySet(), "ID.DANA")
        assertEquals(listOf("id.dana"), byPkg.map { it.packageName })
    }

    @Test
    fun identifiesLikelyMerchantApps() {
        assertTrue(InstalledAppPicker.isLikelyMerchantApp("DANA", "id.dana"))
        assertTrue(InstalledAppPicker.isLikelyMerchantApp("GoPay Merchant", "com.gojek.gopaymerchant"))
        assertTrue(InstalledAppPicker.isLikelyMerchantApp("Livin' Merchant", "id.bmri.livin"))
        assertFalse(InstalledAppPicker.isLikelyMerchantApp("Calculator", "com.android.calculator2"))
    }

    @Test
    fun mergeSelectedPackagesPreservesUninstalledManualPackages() {
        val existing = setOf("com.gojek.resto", "id.dana", "com.custom.notinstalled")
        val installed = setOf("com.gojek.resto", "id.dana", "com.shopee.partner")
        val chosen = setOf("id.dana", "com.shopee.partner")

        val merged = InstalledAppPicker.mergeSelectedPackages(existing, installed, chosen)
        assertEquals(
            listOf("com.custom.notinstalled", "com.shopee.partner", "id.dana"),
            merged
        )
    }
}
