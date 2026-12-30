# Dokumentasi Teknis — QRIStener (v1.1.1)

Dokumentasi ini melengkapi [README.md](./README.md) untuk integrasi backend, verifikasi keamanan webhook (HMAC + Secret), format respons JSON, strategi pencocokan nominal unik, serta dukungan **Android 5.0 (API 21) – Android 15 (API 35)**.

---

## Daftar Isi

1. [Arsitektur Alur Data](#1-arsitektur-alur-data)
2. [Spesifikasi Endpoint & Payload JSON](#2-spesifikasi-endpoint--payload-json)
3. [Autentikasi, HMAC Signature & Idempotency](#3-autentikasi-hmac-signature--idempotency)
4. [Format Respons Backend yang Dibaca Aplikasi](#4-format-respons-backend-yang-dibaca-aplikasi)
5. [Strategi Kode Unik (Unique Amount)](#5-strategi-kode-unik-unique-amount)
6. [Konfigurasi Multi-Package Merchant](#6-konfigurasi-multi-package-merchant)
7. [Kode Status HTTP & Perilaku Retry WorkManager](#7-kode-status-http--perilaku-retry-workmanager)
8. [Pengujian dengan cURL](#8-pengujian-dengan-curl)
9. [Troubleshooting (Termasuk Android Jadul & Android 13–15)](#9-troubleshooting-termasuk-android-jadul--android-1315)
10. [Keamanan, Privasi (UU PDP) & Batasan](#10-keamanan-privasi-uu-pdp--batasan)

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
  ├─ Cek izin, status aktif, dan whitelist package
  ├─ Abaikan FLAG_GROUP_SUMMARY, isOngoing, teks kosong
  ├─ Ekstraksi baris grup (`EXTRA_TEXT_LINES` DANA `+2`) secara independen
  ├─ Filter ketat (tolak refund/batal/gagal/pencairan/promo/OTP)
  ├─ Ekstraksi nominal akurat (prioritas Rp/IDR, abaikan saldo/MDR/Ref ID)
  ├─ Bangun event_hash (SHA-256 kanonis + time bucket 60 detik) + dedup lokal (50 hash)
  └─ Kirim HTTP POST langsung instan (ala Tasker) -> fallback WorkManager jika 429/5xx/IOException
      │
      ▼  HTTPS POST + X-Listener-Secret + X-Listener-Timestamp + X-Listener-Signature
Backend Server (`POST /api/listener/payment-notification`)
  ├─ Cek selisih timestamp (anti-replay, mis. <= 300 detik)
  ├─ Verifikasi X-Listener-Signature (HMAC-SHA256, constant-time compare)
  ├─ Verifikasi X-Listener-Secret (constant-time compare)
  ├─ Cek UNIQUE event_hash di DB
  └─ Cocokkan nominal dengan order PENDING -> LUNAS
```

---

## 2. Spesifikasi Endpoint & Payload JSON

### Endpoint 1: Health Check (`Test Koneksi`)
- **Method:** `GET`
- **Path:** `/api/listener/ping`
- **Signature string:** `"${timestampSec}.GET./api/listener/ping"`

### Endpoint 2: Webhook Pembayaran Masuk
- **Method:** `POST`
- **Path:** `/api/listener/payment-notification`
- **Content-Type:** `application/json; charset=utf-8`
- **Signature string:** `"${timestampSec}.${rawBody}"`

### Header Wajib pada Semua Request

| Header | Wajib | Keterangan |
| :--- | :---: | :--- |
| `Accept` | Ya | `application/json` |
| `X-Listener-Secret` | Ya | Token rahasia yang sama dengan `LISTENER_SECRET` di backend |
| `X-Listener-Timestamp` | Ya | Unix epoch detik saat request dikirim (mis. `"1766368800"`) |
| `X-Listener-Signature` | Ya | Hex lowercase **HMAC-SHA256** menggunakan key `LISTENER_SECRET` |

### Payload JSON Aktual (`POST /api/listener/payment-notification`)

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

| Field | Tipe | Keterangan |
| :--- | :--- | :--- |
| `event_hash` | `string` | SHA-256 hex dari `package\|amount\|norm_title\|norm_text\|bucket_60s` |
| `package_name` | `string` | Package Android sumber notifikasi |
| `app_name` | `string` | Label aplikasi hasil `PackageManager` (fallback ke `package_name`) |
| `title` | `string` | Judul notifikasi (`EXTRA_TITLE`) |
| `text` | `string` | Isi notifikasi (`EXTRA_BIG_TEXT`, fallback `EXTRA_TEXT` / `EXTRA_TEXT_LINES`) |
| `amount` | `integer` | Nominal Rupiah bulat (selalu `> 0`) |
| `currency` | `string` | Selalu `"IDR"` |
| `notification_time` | `integer` | `sbn.postTime` dalam epoch milidetik |
| `received_at` | `string` | Timestamp ISO-8601 UTC saat aplikasi memproses notifikasi |
| `is_test` | `boolean` | `false` untuk notifikasi riil; backend wajib abaikan mutasi jika `true` |

---

## 3. Autentikasi, HMAC Signature & Idempotency

### Verifikasi di Backend (Contoh Node.js)
```js
const crypto = require('crypto');

function verifyListenerRequest(req, rawBody, secret) {
  const providedSecret = req.headers['x-listener-secret'] || '';
  const ts = req.headers['x-listener-timestamp'] || '';
  const sig = req.headers['x-listener-signature'] || '';

  // 1. Cek anti-replay (toleransi 5 menit)
  const nowSec = Math.floor(Date.now() / 1000);
  if (Math.abs(nowSec - Number(ts)) > 300) return false;

  // 2. Hitung ulang HMAC-SHA256 atas raw body
  const payloadToSign = req.method === 'GET'
    ? `${ts}.GET.${req.path}`
    : `${ts}.${rawBody}`;

  const expectedSig = crypto
    .createHmac('sha256', secret)
    .update(payloadToSign, 'utf8')
    .digest('hex');

  const safeEqual = (a, b) => {
    const bufA = Buffer.from(a, 'utf8');
    const bufB = Buffer.from(b, 'utf8');
    return bufA.length === bufB.length && crypto.timingSafeEqual(bufA, bufB);
  };

  return safeEqual(providedSecret, secret) && safeEqual(sig, expectedSig);
}
```

### Strategi `event_hash`
- QRIStener menormalisasi spasi/huruf kecil dan mengelompokkan waktu ke **bucket 60 detik** (`postTimeMs / 60_000`) sehingga notifikasi yang di-repost Android beberapa detik kemudian menghasilkan hash yang sama.
- Simpan `event_hash` dengan constraint `UNIQUE` di database untuk perlindungan penuh terhadap duplikasi maupun *race condition*.

---

## 4. Format Respons Backend yang Dibaca Aplikasi

### Respons `GET /api/listener/ping` (`200 OK`)
```json
{
  "ok": true,
  "payment_verify_mode": "auto"
}
```
Aplikasi menampilkan nilai `payment_verify_mode` pada banner hasil *Test Koneksi*.

### Respons `POST /api/listener/payment-notification` (`200 OK`)
```json
{
  "auto_approved": true,
  "order_code": "ORD-2026-0042",
  "duplicate": false,
  "reason": "matched"
}
```
- Jika `auto_approved: true`, log mencatat `AUTO-APPROVE <order_code> (Rp<amount>)`.
- Jika `duplicate: true`, log mencatat `Duplikat diabaikan`.
- Jika tidak cocok, kirim `200 OK` dengan `{"auto_approved": false, "reason": "unmatched"}` agar WorkManager tidak melakukan retry terus-menerus.

---

## 5. Strategi Kode Unik (Unique Amount)

1. Harga dasar order: `base_amount` (mis. `18000`).
2. Tambahkan kode unik aktif (`1`–`999`, mis. `245`) → `expected_amount = 18245`.
3. Pasang partial unique index pada PostgreSQL:
   ```sql
   CREATE UNIQUE INDEX uniq_active_amount
   ON orders (expected_amount)
   WHERE status = 'PENDING';
   ```
4. Batasi masa berlaku order (`15`–`30` menit) dan catat notifikasi tanpa order cocok ke tabel audit `unmatched_notifications`.

---

## 6. Konfigurasi Multi-Package Merchant

Atur di UI aplikasi (dipisahkan koma). Default: `com.gojek.resto,com.gojek.gobiz,com.gojek.gopaymerchant,id.dana`.
Untuk memeriksa package name aplikasi merchant di perangkat:
```bash
adb shell pm list packages | grep -iE "gojek|dana|shopee|merchant|qris"
```

---

## 7. Kode Status HTTP & Perilaku Retry WorkManager

| Status / Kondisi | Perilaku QRIStener |
| :--- | :--- |
| `200–299` | Sukses, hentikan retry dan catat ringkasan ke log |
| `429`, `500–599`, atau `IOException` | Retry otomatis (*exponential backoff* mulai 15 detik, maks 8 percobaan) |
| `400`, `401`, `403`, `404` | Gagal permanen (tidak retry) dan tampilkan pesan kesalahan jelas di log |

---

## 8. Pengujian dengan cURL

```bash
SECRET="GANTI_DENGAN_SECRET_ANDA"
TS=$(date +%s)
BODY='{"event_hash":"test-hash-0001","package_name":"com.gojek.gobiz","app_name":"GoBiz","title":"Pembayaran QRIS diterima","text":"Test pembayaran sebesar Rp 18.245","amount":18245,"currency":"IDR","notification_time":1766368800000,"received_at":"2025-12-22T02:00:00Z","is_test":true}'
SIG=$(printf "%s.%s" "$TS" "$BODY" | openssl dgst -sha256 -hmac "$SECRET" | awk '{print $2}')

curl -X POST https://domain-anda.com/api/listener/payment-notification \
  -H "Content-Type: application/json" \
  -H "X-Listener-Secret: $SECRET" \
  -H "X-Listener-Timestamp: $TS" \
  -H "X-Listener-Signature: $SIG" \
  -d "$BODY"
```

---

## 9. Troubleshooting (Termasuk Android Jadul & Android 13–15)

### Notifikasi tidak terbaca
1. Pastikan **Izin Akses Notifikasi** berstatus **AKTIF** dan **Koneksi Service** berstatus **TERHUBUNG**.
2. Pada **Android 13–15 (sideload APK)**, buka **Info Aplikasi → titik tiga → Allow restricted settings** sebelum mengaktifkan Notification Access.
3. Jika aplikasi merchant menampilkan nominal tanpa kata kunci pembayaran (mis. format kustom), nonaktifkan sementara **Filter Ketat Pembayaran Masuk** sambil memantau log.

### Service stuck `TERPUTUS` di Huawei EMUI / Android lama
- Tekan tombol **Sambung Ulang Service** di QRIStener (menjalankan force-rebind komponen ala Tasker).
- Pada **Huawei EMUI**: buka **Pengaturan → Baterai → Peluncuran aplikasi (*App launch*) → QRIStener**, matikan *Kelola secara otomatis*, lalu aktifkan *Luncurkan otomatis*, *Luncurkan sekunder*, dan *Jalankan di latar belakang*.
- Gunakan tombol **Scan Notif Aktif** untuk memverifikasi notifikasi yang sudah ada di status bar terbaca dan terkirim.

### Service berhenti di HP Android lama / MIUI / HyperOS / ColorOS
- Matikan **Battery Optimization** (*Tidak dibatasi*) melalui tombol **Atur Baterai** (Android 6.0+).
- Aktifkan **Autostart** di pengaturan OEM dan kunci aplikasi di *Recent Apps*.
- Aktifkan **Mode Kasir 24/7 (Notifikasi Persisten)** di UI QRIStener.

### *Test Koneksi* gagal
- Pada build **release**, URL **wajib `https://`** dengan sertifikat TLS valid. HTTP lokal hanya diizinkan pada build **debug**.
- Pastikan server mengembalikan `200 OK` pada `GET /api/listener/ping` dan menerima header `X-Listener-Secret`, `X-Listener-Timestamp`, serta `X-Listener-Signature`.

---

## 10. Keamanan, Privasi (UU PDP) & Batasan

- Gunakan ponsel khusus kasir/merchant agar aplikasi tidak mengakses notifikasi pribadi (OTP, chat, email).
- Terapkan retensi singkat atau masking pada teks mentah notifikasi di backend sesuai prinsip minimisasi UU PDP.
- Build release mengaktifkan `isMinifyEnabled = true`, `isShrinkResources = true`, `usesCleartextTraffic="false"`, serta pengecualian `SharedPreferences` dari cloud backup & device transfer.
