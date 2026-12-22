# Dokumentasi Teknis — QRIStener

Dokumentasi ini melengkapi `README.md` untuk integrasi backend, strategi pencocokan nominal transaksi, pengujian, serta pemecahan masalah (**QRIStener**, sebelumnya *YanNotTamm-Listener*).

> **Catatan Audit:** Struktur payload JSON dan beberapa detail internal di bawah merupakan spesifikasi acuan berdasarkan arsitektur yang tercatat. Sesuaikan nama field opsional apabila terdapat perbedaan dengan model data di kode sumber Android terbaru.

---

## Daftar Isi

1. [Arsitektur Alur Data](#1-arsitektur-alur-data)
2. [Spesifikasi Endpoint & Payload JSON](#2-spesifikasi-endpoint--payload-json)
3. [Autentikasi & Idempotency](#3-autentikasi--idempotency)
4. [Strategi Kode Unik (Unique Amount)](#4-strategi-kode-unik-unique-amount)
5. [Konfigurasi Multi-Package Merchant](#5-konfigurasi-multi-package-merchant)
6. [Kode Status HTTP & Retry](#6-kode-status-http--retry)
7. [Pengujian dengan cURL](#7-pengujian-dengan-curl)
8. [Troubleshooting](#8-troubleshooting)
9. [Keamanan, Privasi (UU PDP) & Batasan](#9-keamanan-privasi-uu-pdp--batasan)

---

## 1. Arsitektur Alur Data

```text
Pembeli Bayar QRIS
      │
      ▼
Aplikasi Merchant (GoBiz / DANA Bisnis / Shopee Partner)
      │  (menampilkan notifikasi sistem Android)
      ▼
QRIStener (NotificationListenerService)
  ├─ Filter package name sesuai whitelist UI
  ├─ Ekstraksi nominal Rupiah & sanitasi teks
  ├─ Bangun event_hash (SHA-256)
  └─ Simpan ke log lokal (30 entri terakhir)
      │
      ▼  HTTP POST + Header X-Listener-Secret
Backend Server (`POST /api/listener/payment-notification`)
  ├─ Verifikasi X-Listener-Secret (constant-time compare)
  ├─ Cek duplikasi event_hash di DB/cache
  ├─ Validasi status transaksi & anti-refund/gagal
  └─ Cocokkan nominal dengan order PENDING -> LUNAS
```

---

## 2. Spesifikasi Endpoint & Payload JSON

- **Method:** `POST`
- **Path:** `/api/listener/payment-notification`
- **Content-Type:** `application/json`

### Header Wajib

| Header | Wajib | Keterangan |
| :--- | :---: | :--- |
| `Content-Type` | Ya | `application/json` |
| `X-Listener-Secret` | Ya | Token rahasia yang harus sama persis dengan `LISTENER_SECRET` di backend |

### Contoh Payload (Acuan)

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
  "received_at": "2026-12-22T02:00:00Z",
  "is_test": false
}
```

### Deskripsi Field

| Field | Tipe | Keterangan |
| :--- | :--- | :--- |
| `event_hash` | `string` | Hash SHA-256 untuk idempotency / mencegah pemrosesan ganda |
| `package_name` | `string` | Package Android sumber notifikasi (mis. `com.gojek.gobiz`) |
| `app_name` | `string` | Nama tampilan aplikasi (opsional) |
| `title` | `string` | Judul notifikasi (bisa kosong pada sebagian perangkat) |
| `text` | `string` | Isi lengkap notifikasi pembayaran *(perlakukan sebagai data sensitif sesuai UU PDP)* |
| `amount` | `integer` | Nominal Rupiah bersih tanpa titik/koma desimal (mis. `18245`) |
| `currency` | `string` | Default `IDR` |
| `notification_time` | `integer` | Timestamp notifikasi dalam epoch milidetik |
| `received_at` | `string` | Waktu ISO-8601 UTC saat aplikasi membaca notifikasi (opsional) |
| `is_test` | `boolean` | `true` saat dipicu dari fitur *Test Koneksi* (backend harus abaikan mutasi saldo/order) |

---

## 3. Autentikasi & Idempotency

### Verifikasi `X-Listener-Secret`
- Simpan `LISTENER_SECRET` di environment variable backend (jangan *hardcode* di kode sumber).
- Gunakan **constant-time comparison** (mis. `crypto.timingSafeEqual`, `hmac.compare_digest`, `hash_equals`, `subtle.ConstantTimeCompare`) agar tidak rentan *timing attack*.
- Wajib gunakan **HTTPS** di produksi.

### Strategi `event_hash` (SHA-256)
Untuk mencegah duplikasi saat Android menampilkan ulang notifikasi (*re-post*, *grouped notification*, atau *retry* jaringan):
- Masukkan kombinasi komponen stabil dalam hash, misalnya:
  `package_name | amount | normalized_title | normalized_text | time_bucket`
- Hindari memakai `System.currentTimeMillis()` mentah tanpa *bucket* waktu (mis. per 10–60 detik), karena notifikasi yang sama yang terkirim ulang 1 detik kemudian akan menghasilkan hash berbeda.
- Di sisi backend, buat **UNIQUE constraint** pada kolom `event_hash` di database agar tetap aman terhadap *race condition* ketika dua request masuk bersamaan.

---

## 4. Strategi Kode Unik (Unique Amount)

Karena QRIS statis/notifikasi merchant umumnya **tidak menyertakan ID order internal**, pencocokan dilakukan lewat **nominal unik**.

### Skema Pembuatan Order
1. Harga dasar order: `base_amount` (mis. `18000`).
2. Sistem memilih kode unik acak atau berurutan yang **belum aktif** pada rentang tertentu, misalnya `1`–`999` (mis. `245`).
3. Nominal yang harus dibayar pelanggan: `expected_amount = 18245`.
4. Simpan `expected_amount`, `status = PENDING`, dan `expires_at` (mis. 15–30 menit).

### Aturan Pencocokan di Backend
- Cari order dengan syarat:
  - `expected_amount == payload.amount`
  - `status == 'PENDING'`
  - `expires_at > NOW()`
- Gunakan **UNIQUE partial index** di PostgreSQL (jika didukung), misalnya:
  ```sql
  CREATE UNIQUE INDEX uniq_active_amount
  ON orders (expected_amount)
  WHERE status = 'PENDING';
  ```
- Jika tidak ada order cocok, **tetap simpan** log event ke tabel audit (`unmatched_notifications`) untuk rekonsiliasi manual, lalu kembalikan `200 OK` agar aplikasi tidak terus melakukan retry.

### Tips Operasional
- Batasi jendela kadaluarsa (`15`–`30` menit) agar pool kode unik tidak cepat habis.
- Untuk trafik tinggi (> ratusan transaksi bersamaan per 15 menit), perluas rentang kode unik (mis. `1`–`2999`) atau pertimbangkan **QRIS Dinamis** resmi dari PJP/bank.

---

## 5. Konfigurasi Multi-Package Merchant

Package name dapat diatur melalui UI aplikasi (pisahkan dengan koma tanpa spasi berlebih).

- **Default:** `com.gojek.resto,com.gojek.gobiz`
- Contoh lain yang sering digunakan *(verifikasi ulang package name terbaru di perangkat Anda karena developer dapat mengubahnya)*:
  - Gojek Merchant / GoBiz: `com.gojek.resto`, `com.gojek.gobiz`
  - DANA Bisnis: verifikasi via `adb shell pm list packages | grep -i dana`
  - Shopee Partner: verifikasi via `adb shell pm list packages | grep -i shopee`

---

## 6. Kode Status HTTP & Retry

| Status | Arti | Perilaku yang Disarankan |
| :--- | :--- | :--- |
| `200 OK` | Diterima (baru, duplikat yang diabaikan, `is_test`, atau *unmatched* yang dicatat) | Hentikan retry |
| `400 Bad Request` | Payload JSON tidak valid atau nominal tidak valid | Hentikan retry, catat ke log lokal |
| `401 Unauthorized` | Header `X-Listener-Secret` hilang atau tidak cocok | Hentikan retry, periksa konfigurasi secret |
| `429 Too Many Requests` | Rate limit terlampaui | Retry dengan *exponential backoff* |
| `5xx Server Error` | Gangguan sementara backend / database | Retry dengan *exponential backoff* |

---

## 7. Pengujian dengan cURL

```bash
curl -X POST https://domain-anda.com/api/listener/payment-notification \
  -H "Content-Type: application/json" \
  -H "X-Listener-Secret: GANTI_DENGAN_SECRET_ANDA" \
  -d '{
    "event_hash": "test-hash-0001",
    "package_name": "com.gojek.gobiz",
    "title": "Pembayaran QRIS diterima",
    "text": "Test pembayaran sebesar Rp 18.245",
    "amount": 18245,
    "currency": "IDR",
    "notification_time": 1766368800000,
    "is_test": true
  }'
```

---

## 8. Troubleshooting

### Notifikasi tidak terbaca sama sekali
1. Pastikan izin **Akses Notifikasi (Notification Access)** untuk QRIStener aktif di pengaturan Android.
2. Pada Android 13+, jika APK di-install lewat sideload (*outside Play Store*), buka **App Info → ikon titik tiga → Allow restricted settings** sebelum mengaktifkan Notification Access.
3. Cek apakah aplikasi merchant menampilkan notifikasi pada *notification shade* (bukan hanya *in-app toast*).
4. Pastikan mode **Do Not Disturb (DND)** tidak membisukan/menyembunyikan notifikasi merchant.

### Aplikasi berhenti sendiri di latar belakang (MIUI / HyperOS / ColorOS / OneUI)
- Matikan **Battery Optimization** (*Unrestricted* / *No restrictions*).
- Aktifkan **Autostart** (MIUI/HyperOS/ColorOS/FuntouchOS).
- Kunci (*Lock*) aplikasi QRIStener di tampilan *Recent Apps*.

### *Test Koneksi* gagal
- Pastikan backend memakai HTTPS dengan sertifikat TLS valid (Android 9+ memblokir HTTP cleartext secara default).
- Periksa kecocokan `X-Listener-Secret` (waspadai spasi/newline tak terlihat saat copy-paste).
- Cek firewall, WAF, atau reverse proxy (Nginx/Cloudflare) yang mungkin memblokir custom header atau user-agent tertentu.

### Nominal salah terbaca
- Lihat **log lokal (30 notifikasi terakhir)** untuk menangkap teks asli notifikasi.
- Pastikan regex parsing tidak mengambil tanggal, jam, ID transaksi, atau nominal desimal `,00` sebagai bagian dari angka utama.

---

## 9. Keamanan, Privasi (UU PDP) & Batasan

- **Perangkat khusus:** Disarankan menjalankan QRIStener di HP khusus kasir/merchant agar aplikasi tidak memiliki akses notifikasi pribadi (OTP, chat, email).
- **Minimisasi data (UU PDP):** Jangan menyimpan teks mentah notifikasi (yang dapat berisi nama pengirim) lebih lama dari kebutuhan rekonsiliasi. Terapkan *retention policy* atau masking.
- **Kepatuhan ToS Merchant:** Penggunaan pembaca notifikasi pihak ketiga dapat dibatasi oleh syarat layanan (ToS) penyedia merchant. Gunakan atas risiko sendiri.
- **Lisensi:** Disarankan menggunakan **MIT License** dengan klausul *AS IS* dan *NO WARRANTY*.
