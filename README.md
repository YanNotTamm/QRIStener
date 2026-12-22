# QRIStener

**QRIStener** (sebelumnya *YanNotTamm-Listener*) adalah aplikasi Android ringan berbasis `NotificationListenerService` yang membaca notifikasi pembayaran QRIS masuk (seperti **Gojek Merchant / GoBiz** atau aplikasi merchant lainnya) dan meneruskannya ke backend aplikasi Anda melalui webhook HTTP agar pembayaran dapat diverifikasi otomatis (**Auto-Accept QRIS**).

Dirancang agar **mudah diintegrasikan ke aplikasi apa pun** (POS, kedai kopi, toko online, SaaS, bot, dsb.) hanya dengan menyediakan 2 endpoint HTTP sederhana.

---

## Fitur Utama
- **Tanpa Biaya Payment Gateway:** Cocok untuk QRIS statis/dinamis milik merchant sendiri (GoBiz, DANA Bisnis, Shopee Partner, dll.).
- **Ekstraksi Nominal Otomatis:** Mengambil nominal Rupiah secara otomatis dari teks notifikasi (`Rp 18.245`, `Rp18.245`, `18.245`, dsb.).
- **Anti-Duplikat (Idempoten):** Setiap notifikasi dilengkapi `event_hash` (SHA-256) agar pembayaran tidak pernah diproses ganda.
- **Autentikasi Aman:** Menggunakan header `X-Listener-Secret` yang dicocokkan dengan secret di server Anda.
- **Multi-Package:** Daftar package aplikasi merchant bisa diatur langsung dari UI (default: `com.gojek.resto,com.gojek.gobiz`).
- **Test Koneksi & Log Lokal:** Tombol *Test Koneksi* dan riwayat 30 notifikasi terakhir langsung di layar HP.

---

## Cara Kerja Singkat

```text
[Pelanggan Bayar QRIS]
   (mis. Rp18.245 dengan kode unik 245)
           │
           ▼
[Notifikasi Gojek Merchant / GoBiz di HP Android]
           │
           ▼
[Aplikasi QRIStener] ── POST /api/listener/payment-notification ──▶ [Backend Aplikasi Anda]
   (Header: X-Listener-Secret)                                        (Cocokkan nominal unik
                                                                       & auto-approve order)
```

---

## Quick Start (Build & Install)

1. **Clone repository:**
   ```bash
   git clone https://github.com/YanNotTamm/QRIStener.git
   ```
2. **Build APK:**
   - Buka folder `QRIStener` di **Android Studio** (JDK 17, Android SDK 35).
   - Klik **Build → Build Bundle(s) / APK(s) → Build APK(s)**, atau langsung **Run** ke perangkat Android (minimal Android 8.0 / API 26).
3. **Konfigurasi di HP Android:**
   - Buka aplikasi **QRIStener**.
   - Klik **Buka Pengaturan Akses Notifikasi** lalu aktifkan izin untuk **QRIStener**.
   - Isi **URL Server Webhook API** (contoh: `https://api.domain-anda.com`).
   - Isi **Listener Secret** (harus sama dengan `LISTENER_SECRET` di server Anda).
   - Klik **Simpan** lalu klik **Test Koneksi**.

---

## Dokumentasi Integrasi Lengkap

Untuk spesifikasi endpoint, format JSON, strategi kode unik, keamanan, troubleshooting, serta contoh kode backend (**Node.js, Python, PHP, Go, Rust**), silakan baca **[dokumentation.md](./dokumentation.md)**.

---

## Lisensi
Bebas digunakan dan dikembangkan untuk kebutuhan integrasi pembayaran QRIS internal maupun proyek Anda.
