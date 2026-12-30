# QRIStener

[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](./LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android%205.0%E2%80%9315%20(API%2021%E2%80%9335)-green.svg)]()
[![JDK](https://img.shields.io/badge/JDK-17-orange.svg)]()

**QRIStener** adalah aplikasi Android ringan berbasis `NotificationListenerService` yang membaca notifikasi pembayaran QRIS masuk (seperti **Gojek Merchant / GoBiz**, **DANA Bisnis**, **Shopee Partner**, atau aplikasi merchant lainnya) dan meneruskannya ke backend aplikasi Anda melalui webhook HTTPS agar pembayaran dapat diverifikasi otomatis (**Auto-Accept QRIS**).

> **Catatan:** QRIStener **bukan** alat steganografi QR code. Proyek ini berfokus pada otomasi pembacaan notifikasi di perangkat sendiri ke server pribadi Anda.

---

## Daftar Isi

- [Fitur Utama](#fitur-utama)
- [Cara Kerja](#cara-kerja)
- [Quick Start (Build & Install)](#quick-start-build--install)
- [Konfigurasi di HP Android](#konfigurasi-di-hp-android)
- [Ringkasan API](#ringkasan-api)
- [Kompatibilitas Android Jadul & Terbaru](#kompatibilitas-android-jadul--terbaru)
- [Keamanan & Privasi](#keamanan--privasi)
- [Disclaimer Hukum & Kepatuhan](#disclaimer-hukum--kepatuhan)
- [Dokumentasi Lengkap](#dokumentasi-lengkap)
- [Lisensi](#lisensi)

---

## Fitur Utama

- **Support Android Jadul hingga Terbaru:** Berjalan dari **Android 5.0 Lollipop (API 21)** hingga **Android 15 (API 35)** lengkap dengan ikon PNG legacy dan adaptive icon Android 8+.
- **Tanpa Biaya Payment Gateway:** Cocok untuk QRIS statis/dinamis milik merchant sendiri (GoBiz, DANA Bisnis, Shopee Partner, dll.).
- **Ekstraksi Nominal Akurat:** Memprioritaskan nominal transaksi berprefix `Rp`/`IDR`, mendukung desimal `,00`/`.00`, nominal `< Rp 1.000` hingga `Rp 500.000.000`, serta mengabaikan saldo, biaya MDR, diskon, Ref ID, dan tahun.
- **Filter Ketat Anti False-Positive:** Mengabaikan notifikasi `group summary`, `ongoing`, refund, batal, gagal, pencairan/settlement, promo, dan OTP secara default.
- **Anti-Duplikat, Pengiriman Instan & Fallback Offline (`v1.1.1`):** Mengirim HTTP POST **langsung instan** ala Tasker (kebal *throttling* `JobScheduler` saat *low storage* / Huawei EMUI), dan otomatis fallback ke `WorkManager` (*exponential backoff*) ketika jaringan putus atau server mengembalikan `429`/`5xx`.
- **Force-Rebind Ala Tasker & Scan Notif Aktif (`v1.1.1`):** Auto toggle komponen (`DISABLED → ENABLED`) + `requestRebind()` + tombol **Sambung Ulang Service** dan **Scan Notif Aktif** agar cepat pulih di Huawei EMUI & Android lama.
- **Dukungan Notifikasi Grup DANA (`+2` / `EXTRA_TEXT_LINES`):** Mengevaluasi tiap baris dalam grup secara terpisah sehingga promo/info di grup yang sama tidak memblokir notifikasi pembayaran masuk.
- **Keamanan Webhook Diperketat:** HTTPS wajib di build *release*, `LISTENER_SECRET` terenkripsi via Android Keystore, plus tanda tangan `X-Listener-Signature` (HMAC-SHA256) dan `X-Listener-Timestamp`.
- **Mode Kasir 24/7 & Auto-Rebind:** Opsi Foreground Service persisten, `requestRebind()` otomatis setelah putus/update, serta `BootReceiver` setelah HP restart.
- **Test Koneksi & Log Live:** Validasi form inline, tombol *Test Koneksi* (`GET /api/listener/ping`), dan riwayat **40 log terakhir** yang ter-update real-time.

---

## Cara Kerja

```text
[Pelanggan Bayar QRIS]
   (mis. Rp18.245 dengan kode unik 245)
           │
           ▼
[Notifikasi Gojek Merchant / GoBiz di HP Android]
           │
           ▼
[QRIStener + WorkManager Queue] ── POST /api/listener/payment-notification ──▶ [Backend Aplikasi Anda]
   (X-Listener-Secret,                                                          (Verifikasi HMAC & secret,
    X-Listener-Timestamp,                                                        cek UNIQUE event_hash,
    X-Listener-Signature)                                                        cocokkan nominal order)
```

---

## Quick Start (Build & Install)

### Prasyarat
- **JDK 17**
- **Android SDK 35** (Build Tools 35.0.0)
- Perangkat Android minimal **Android 5.0 (API 21)**

### Langkah Build via CLI (Gradle Wrapper)
```bash
git clone https://github.com/YanNotTamm/QRIStener.git
cd QRIStener

# Jalankan unit test
./gradlew :app:testDebugUnitTest

# Build APK Debug & Release (R8 minify)
./gradlew :app:assembleDebug :app:assembleRelease
```

---

## Konfigurasi di HP Android

1. Buka aplikasi **QRIStener**.
2. Klik **Atur Akses Notifikasi**, lalu aktifkan izin untuk **QRIStener**.
   - *Pengguna Android 13+ (sideload APK):* jika opsi terkunci abu-abu, buka **Info Aplikasi → ikon titik tiga → Allow restricted settings** terlebih dahulu.
3. *(Disarankan)* Klik **Atur Baterai** lalu pilih **Tidak dibatasi / Unrestricted** (khusus Android 6.0+).
4. *(Opsional)* Aktifkan **Mode Kasir 24/7** agar notifikasi persisten menjaga service tetap hidup di ROM agresif (MIUI/HyperOS/ColorOS/FuntouchOS).
5. Isi **URL Server Webhook API** (wajib `https://` pada versi release).
6. Isi **Listener Secret** (harus sama persis dengan `LISTENER_SECRET` di server Anda).
7. Atur daftar **Package Aplikasi Merchant** langsung lewat tombol **Pilih dari Aplikasi Terpasang** (agar package name 100% akurat) atau ketik manual (default: `com.gojek.resto,com.gojek.gobiz,com.gojek.gopaymerchant,id.dana`).
8. Klik **Simpan Pengaturan**, lalu klik **Test Koneksi**.

---

## Ringkasan API

- **Health Check:** `GET /api/listener/ping`
- **Webhook Pembayaran:** `POST /api/listener/payment-notification`
- **Headers:**
  - `Content-Type: application/json; charset=utf-8`
  - `X-Listener-Secret: <LISTENER_SECRET>`
  - `X-Listener-Timestamp: <unix_epoch_seconds>`
  - `X-Listener-Signature: <hex_hmac_sha256>`

Contoh payload JSON yang dikirim aplikasi:
```json
{
  "event_hash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "package_name": "com.gojek.gobiz",
  "app_name": "GoBiz",
  "title": "Pembayaran QRIS diterima",
  "text": "Kamu menerima pembayaran sebesar Rp 18.245 dari BUDI S.",
  "amount": 18245,
  "currency": "IDR",
  "notification_time": 1766368800000,
  "received_at": "2025-12-22T02:00:00Z",
  "is_test": false
}
```

Spesifikasi lengkap (verifikasi HMAC, format respons JSON, kode status HTTP, strategi kode unik, cURL, dan troubleshooting) tersedia di **[Documentation.md](./Documentation.md)**.

---

## Kompatibilitas Android Jadul & Terbaru

- **Android 5.0–5.1 (API 21–22):** Enkripsi secret via RSA-wrapped AES Keystore dengan fallback aman untuk quirk OEM lama; tanpa syarat battery optimization; ikon launcher PNG legacy.
- **Android 6.0–7.1 (API 23–25):** Enkripsi secret via AES-256-GCM Android Keystore; tombol pengaturan baterai aktif; `requestRebind()` aktif mulai API 24.
- **Android 8.0–12 (API 26–31):** Adaptive icon, Notification Channel untuk Mode Kasir 24/7, `FLAG_IMMUTABLE`, dan aturan `dataExtractionRules`.
- **Android 13–15 (API 33–35):** Panduan Restricted Settings, runtime permission `POST_NOTIFICATIONS` untuk Mode Kasir 24/7, tipe Foreground Service `specialUse`, dan Edge-to-Edge `WindowInsets`.

---

## Keamanan & Privasi

- **Wajib HTTPS** di build *release* (`cleartextTrafficPermitted="false"` via Network Security Config).
- **Perangkat khusus:** Disarankan menjalankan QRIStener pada ponsel khusus kasir/merchant agar tidak membaca notifikasi pribadi (OTP, chat, email).
- **Verifikasi HMAC & Constant-Time:** Verifikasi `X-Listener-Signature` dan `X-Listener-Secret` di backend dengan perbandingan *constant-time*.
- **Idempotency database:** Pasang constraint `UNIQUE` pada kolom `event_hash` di database agar aman dari duplikasi maupun *race condition*.
- **Enkripsi lokal:** `LISTENER_SECRET` disimpan terenkripsi dan dikecualikan dari backup cloud maupun device-to-device transfer.

---

## Disclaimer Hukum & Kepatuhan

Pengguna **bertanggung jawab penuh** atas penggunaan proyek ini, termasuk kepatuhan terhadap Syarat & Ketentuan (ToS) penyedia merchant dan regulasi Perlindungan Data Pribadi (UU PDP). Dilarang menggunakan aplikasi ini untuk intersepsi ilegal atau membaca notifikasi perangkat pihak lain tanpa persetujuan sah.

Dokumen ini bukan merupakan opini hukum resmi.

---

## Dokumentasi Lengkap

Lihat **[Documentation.md](./Documentation.md)** untuk panduan integrasi backend, contoh verifikasi HMAC, format respons JSON, dan troubleshooting.

---

## Lisensi

Proyek ini dilisensikan di bawah **[MIT License](./LICENSE)** — bebas digunakan, dimodifikasi, dan didistribusikan dengan syarat menyertakan pemberitahuan lisensi asli. Perangkat lunak disediakan *"AS IS"* tanpa jaminan apa pun (*NO WARRANTY*).
