# QRIStener

[Platform](https://www.google.com/search?q=https%3A%2F%2Fdeveloper.android.com%2F)
[SDK](https://www.google.com/search?q=https%3A%2F%2Fdeveloper.android.com%2F)
[JDK](https://www.google.com/search?q=https%3A%2F%2Fadoptium.net%2F)
[License: MIT](https://www.google.com/search?q=.%2FLICENSE)

**QRIStener** (sebelumnya *YanNotTamm-Listener*) adalah aplikasi Android ringan berbasis `NotificationListenerService` yang membaca notifikasi pembayaran QRIS masuk (seperti **Gojek Merchant / GoBiz**, **DANA Bisnis**, **Shopee Partner**, atau aplikasi merchant lainnya) dan meneruskannya ke backend aplikasi Anda melalui webhook HTTP agar pembayaran dapat diverifikasi otomatis (**Auto-Accept QRIS**).

> **Catatan:** QRIStener **bukan** alat steganografi QR code. Proyek ini berfokus pada otomasi pembacaan notifikasi di perangkat sendiri ke server pribadi Anda.

---

## Daftar Isi

- [Fitur Utama](#fitur-utama)
- [Cara Kerja](#cara-kerja)
- [Quick Start (Build & Install)](#quick-start-build--install)
- [Konfigurasi di HP Android](#konfigurasi-di-hp-android)
- [Ringkasan API](#ringkasan-api)
- [Keamanan & Privasi](#keamanan--privasi)
- [Disclaimer Hukum & Kepatuhan](#disclaimer-hukum--kepatuhan)
- [Dokumentasi Lengkap](#dokumentasi-lengkap)
- [Lisensi](#lisensi)

---

## Fitur Utama

- **Tanpa Biaya Payment Gateway:** Cocok untuk QRIS statis/dinamis milik merchant sendiri (GoBiz, DANA Bisnis, Shopee Partner, dll.).
- **Ekstraksi Nominal Otomatis:** Mengambil nominal Rupiah secara otomatis dari teks notifikasi (`Rp 18.245`, `Rp18.245`, `18.245`, dsb.).
- **Anti-Duplikat (Idempoten):** Setiap notifikasi dilengkapi `event_hash` (SHA-256) agar pembayaran tidak pernah diproses ganda.
- **Autentikasi Webhook:** Menggunakan header `X-Listener-Secret` yang dicocokkan dengan `LISTENER_SECRET` di backend Anda.
- **Multi-Package Merchant:** Daftar package aplikasi merchant dapat diatur langsung dari UI (default: `com.gojek.resto,com.gojek.gobiz`).
- **Test Koneksi & Log Lokal:** Tersedia tombol *Test Koneksi* dan riwayat **30 notifikasi terakhir** langsung di layar HP.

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
[Aplikasi QRIStener] ── POST /api/listener/payment-notification ──▶ [Backend Aplikasi Anda]
   (Header: X-Listener-Secret)                                        (Verifikasi secret, cek
                                                                       event_hash & cocokkan
                                                                       nominal unik order)
```

---

## Quick Start (Build & Install)

### Prasyarat
- **Android Studio** terbaru
- **JDK 17**
- **Android SDK 35**
- Perangkat Android minimal **Android 8.0 (API 26)**

### Langkah Build
1. **Clone repository:**
   ```bash
   git clone https://github.com/YanNotTamm/QRIStener.git
   ```
2. **Build APK:**
   - Buka folder `QRIStener` di **Android Studio**.
   - Klik **Build → Build Bundle(s) / APK(s) → Build APK(s)**, atau langsung **Run** ke perangkat Android Anda.

---

## Konfigurasi di HP Android

1. Buka aplikasi **QRIStener**.
2. Klik **Buka Pengaturan Akses Notifikasi**, lalu aktifkan izin untuk **QRIStener**.
   - *Pengguna Android 13+ (sideload APK):* jika opsi terkunci, buka **Info Aplikasi → ikon titik tiga → Allow restricted settings** terlebih dahulu.
3. Isi **URL Server Webhook API** (contoh: `https://api.domain-anda.com`).
4. Isi **Listener Secret** (harus sama persis dengan `LISTENER_SECRET` di server Anda).
5. Atur daftar **Package Merchant** sesuai aplikasi yang dipakai (default: `com.gojek.resto,com.gojek.gobiz`).
6. Klik **Simpan**, lalu klik **Test Koneksi**.

---

## Ringkasan API

Endpoint utama yang dikirim oleh QRIStener ke backend Anda:

- **Method & Path:** `POST /api/listener/payment-notification`
- **Headers:**
  - `Content-Type: application/json`
  - `X-Listener-Secret: <LISTENER_SECRET>`

> Contoh payload JSON acuan:
```json
{
  "event_hash": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
  "package_name": "com.gojek.gobiz",
  "title": "Pembayaran QRIS diterima",
  "text": "Kamu menerima pembayaran sebesar Rp 18.245 dari BUDI S.",
  "amount": 18245,
  "currency": "IDR",
  "notification_time": 1766368800000,
  "is_test": false
}
```

Untuk spesifikasi lengkap (termasuk strategi kode unik, kode status HTTP, cURL test, dan contoh handler backend), lihat **[documentation.md](https://www.google.com/search?q=.%2Fdocumentation.md)**.

---

## Keamanan & Privasi

- **Wajib HTTPS** di lingkungan produksi untuk mencegah penyadapan header `X-Listener-Secret` maupun data notifikasi.
- **Perangkat khusus:** Disarankan menjalankan QRIStener pada ponsel khusus kasir/merchant agar tidak membaca notifikasi pribadi (OTP, chat, email).
- **Constant-time verification:** Verifikasi `X-Listener-Secret` di backend menggunakan perbandingan *constant-time* (mis. `timingSafeEqual`, `compare_digest`, `hash_equals`).
- **Idempotency database:** Pasang constraint `UNIQUE` pada kolom `event_hash` di database agar aman dari duplikasi maupun *race condition*.
- **Minimisasi data:** Hindari menyimpan teks mentah notifikasi (yang dapat berisi nama pengirim) lebih lama dari kebutuhan rekonsiliasi.

---

## Disclaimer Hukum & Kepatuhan

Teknologi pembacaan notifikasi pada perangkat milik sendiri pada dasarnya tidak otomatis ilegal. Namun, pengguna **bertanggung jawab penuh** atas penggunaan proyek ini, termasuk:

- **Syarat & Ketentuan (ToS) Merchant:** Otomasi pembacaan notifikasi dapat bertentangan dengan ToS penyedia layanan merchant (risiko pembatasan atau penangguhan akun).
- **Perlindungan Data Pribadi (UU PDP):** Jika beroperasi di Indonesia, pastikan pengelolaan data transaksi/identitas pengirim mematuhi prinsip minimisasi, keamanan, dan retensi data sesuai UU PDP.
- **Larangan Penyalahgunaan:** Dilarang menggunakan aplikasi ini untuk intersepsi ilegal, pengawasan tanpa izin, atau membaca notifikasi perangkat milik pihak lain tanpa persetujuan sah.

Dokumen ini bukan merupakan opini hukum resmi.

---

## Dokumentasi Lengkap

Panduan integrasi backend, strategi kode unik, troubleshooting (termasuk MIUI/HyperOS/ColorOS), serta review edge case parsing notifikasi tersedia di **[documentation.md](https://www.google.com/search?q=.%2Fdocumentation.md)**.

---

## Lisensi

Proyek ini dilisensikan di bawah **[MIT License](https://www.google.com/search?q=.%2FLICENSE)** — bebas digunakan, dimodifikasi, dan didistribusikan (termasuk untuk keperluan komersial) dengan syarat menyertakan pemberitahuan lisensi asli. Perangkat lunak disediakan *"AS IS"* tanpa jaminan apa pun (*NO WARRANTY*).

> Pastikan file `LICENSE` berisi teks MIT License sudah ditambahkan di root repository.
