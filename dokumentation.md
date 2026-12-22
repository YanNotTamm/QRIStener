# Dokumentasi Integrasi QRIStener

Dokumen ini menjelaskan kontrak API, skema keamanan, strategi pencocokan pembayaran, serta contoh kode server agar **aplikasi backend apa pun** dapat terintegrasi dengan **QRIStener**.

---

## 1. Prasyarat Arsitektur (Strategi Nominal Unik)

Karena notifikasi QRIS dari aplikasi merchant (seperti Gojek Merchant / GoBiz) umumnya hanya menampilkan **nominal pembayaran** (bukan ID pesanan dari sistem Anda), cara paling akurat untuk mencocokkan pembayaran secara otomatis adalah **Kode Unik 3 Digit**:

1. Saat pelanggan membuat pesanan (misalnya total `Rp18.000`), backend Anda menambahkan angka acak unik 3 digit yang sedang tidak dipakai pesanan aktif lain (misalnya `200`–`499`, contoh `245`).
2. Total yang harus dibayar pelanggan menjadi `pay_amount = 18245`.
3. Saat pelanggan membayar `Rp18.245`, QRIStener menangkap notifikasi GoBiz dan mengirim `amount: 18245` ke backend Anda.
4. Backend mencari **tepat 1 pesanan** dengan `status = pending` dan `pay_amount = 18245`, lalu langsung menyetujuinya.

> **Penting:** Jika ditemukan lebih dari 1 pesanan pending dengan `pay_amount` yang sama, backend **tidak boleh** auto-approve; tandai sebagai *ambiguous* untuk dicek manual.

---

## 2. Kontrak API yang Harus Disediakan Backend Anda

QRIStener memanggil 2 endpoint di server Anda (berdasarkan `URL Server Webhook API` yang diisi di aplikasi Android):

### Autentikasi (Wajib di kedua endpoint)
Setiap request dari QRIStener menyertakan header:
```http
X-Listener-Secret: <LISTENER_SECRET_ANDA>
```
Backend wajib memvalidasi header ini menggunakan *constant-time comparison* terhadap secret yang disimpan di environment variable server (mis. `LISTENER_SECRET`). Jika tidak cocok, kembalikan HTTP `401 Unauthorized`.

---

### Endpoint 1: Health / Test Koneksi
Dipakai saat pengguna menekan tombol **Test Koneksi** di aplikasi QRIStener.

- **Method & Path:** `GET /api/listener/ping`
- **Headers:**
  - `X-Listener-Secret: <secret>`
  - `Accept: application/json`
- **Response `200 OK`:**
  ```json
  {
    "ok": true,
    "service": "nama-aplikasi-anda",
    "listener": "connected",
    "payment_verify_mode": "auto_listener"
  }
  ```
  Field `payment_verify_mode` (opsional, default `"manual"`) akan ditampilkan di toast Android saat tombol *Test Koneksi* ditekan.

---

### Endpoint 2: Menerima Notifikasi Pembayaran
Dipanggil otomatis oleh QRIStener setiap kali notifikasi masuk dari package yang diizinkan (default: `com.gojek.resto`, `com.gojek.gobiz`).

- **Method & Path:** `POST /api/listener/payment-notification`
- **Headers:**
  - `Content-Type: application/json; charset=utf-8`
  - `X-Listener-Secret: <secret>`
- **Request Body (JSON):**
  ```json
  {
    "package_name": "com.gojek.resto",
    "title": "Pembayaran QRIS diterima",
    "text": "Anda menerima pembayaran QRIS sebesar Rp 18.245",
    "amount": 18245,
    "event_hash": "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08"
  }
  ```

| Field | Tipe | Keterangan |
| :--- | :--- | :--- |
| `package_name` | `string` | Package Android pengirim notifikasi (mis. `com.gojek.resto` / `com.gojek.gobiz`). |
| `title` | `string` | Judul notifikasi. |
| `text` | `string` | Isi lengkap notifikasi (`EXTRA_BIG_TEXT` atau `EXTRA_TEXT`). |
| `amount` | `integer \| omitted` | Nominal Rupiah hasil parsing QRIStener (dalam satuan rupiah, tanpa titik/koma). Bisa kosong jika tidak terbaca. |
| `event_hash` | `string` | Hash SHA-256 unik untuk notifikasi ini. Gunakan sebagai **idempotency key** di database Anda. |

- **Response `200 OK` (Contoh Berhasil Auto-Approve):**
  ```json
  {
    "ok": true,
    "mode": "auto_listener",
    "auto_approved": true,
    "order_code": "ORD-2026-001",
    "parsed_amount": 18245
  }
  ```
- **Response `200 OK` (Contoh Mode Manual / Tidak Cocok / Duplikat):**
  ```json
  {
    "ok": true,
    "duplicate": false,
    "auto_approved": false,
    "reason": "Tidak ada pesanan pending dengan nominal tersebut"
  }
  ```
  Field `auto_approved`, `order_code`, `duplicate`, dan `reason` akan otomatis diringkas dan ditampilkan di **Log Notifikasi Terakhir** di layar aplikasi QRIStener.

---

## 3. Contoh Implementasi Backend

### A. Node.js (Express)
```js
import express from "express";
import crypto from "crypto";

const app = express();
app.use(express.json());

const LISTENER_SECRET = process.env.LISTENER_SECRET || "";

function verifySecret(req, res, next) {
  const provided = req.header("x-listener-secret") || "";
  const a = Buffer.from(provided);
  const b = Buffer.from(LISTENER_SECRET);
  if (!LISTENER_SECRET || a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
    return res.status(401).json({ ok: false, error: "Unauthorized" });
  }
  next();
}

app.get("/api/listener/ping", verifySecret, (req, res) => {
  res.json({ ok: true, listener: "connected", payment_verify_mode: "auto_listener" });
});

app.post("/api/listener/payment-notification", verifySecret, async (req, res) => {
  const { amount, event_hash } = req.body;

  // 1. Cek idempotensi di DB Anda berdasarkan event_hash
  // if (await db.hasEvent(event_hash)) return res.json({ ok: true, duplicate: true });

  if (!amount || amount <= 0) {
    return res.json({ ok: true, auto_approved: false, reason: "Nominal tidak terbaca" });
  }

  // 2. Cari pesanan pending dengan pay_amount === amount
  // const matches = await db.findPendingOrdersByAmount(amount);
  // if (matches.length !== 1) return res.json({ ok: true, auto_approved: false, reason: "Pesanan tidak cocok / ambigu" });

  // 3. Update status pesanan menjadi paid/diproses dan simpan event_hash
  return res.json({
    ok: true,
    auto_approved: true,
    order_code: "ORD-001",
    parsed_amount: amount,
  });
});
```

### B. Python (FastAPI)
```python
import hmac, os
from fastapi import FastAPI, Header, HTTPException
from pydantic import BaseModel

app = FastAPI()
LISTENER_SECRET = os.getenv("LISTENER_SECRET", "")

class PaymentNotification(BaseModel):
    package_name: str = ""
    title: str = ""
    text: str = ""
    amount: int | None = None
    event_hash: str = ""

def check_secret(x_listener_secret: str | None):
    if not LISTENER_SECRET or not x_listener_secret:
        raise HTTPException(status_code=401, detail="Unauthorized")
    if not hmac.compare_digest(x_listener_secret.strip(), LISTENER_SECRET):
        raise HTTPException(status_code=401, detail="Unauthorized")

@app.get("/api/listener/ping")
def ping(x_listener_secret: str | None = Header(default=None)):
    check_secret(x_listener_secret)
    return {"ok": True, "listener": "connected", "payment_verify_mode": "auto_listener"}

@app.post("/api/listener/payment-notification")
def payment_notification(
    payload: PaymentNotification,
    x_listener_secret: str | None = Header(default=None),
):
    check_secret(x_listener_secret)
    if not payload.amount:
        return {"ok": True, "auto_approved": False, "reason": "Nominal tidak terbaca"}
    # Cocokkan payload.amount dengan tabel orders (status='pending') + simpan payload.event_hash
    return {
        "ok": True,
        "auto_approved": True,
        "order_code": "ORD-001",
        "parsed_amount": payload.amount,
    }
```

### C. PHP (Laravel)
```php
Route::middleware('listener.secret')->prefix('api/listener')->group(function () {
    Route::get('/ping', fn () => response()->json([
        'ok' => true,
        'listener' => 'connected',
        'payment_verify_mode' => 'auto_listener',
    ]));

    Route::post('/payment-notification', function (\Illuminate\Http\Request $request) {
        $amount = (int) $request->input('amount', 0);
        $hash   = (string) $request->input('event_hash', '');

        // Validasi hash_equals(config('services.listener.secret'), $request->header('X-Listener-Secret'))
        // Cek idempotensi $hash, cari tepat 1 order pending dengan pay_amount = $amount, lalu approve.
        return response()->json([
            'ok' => true,
            'auto_approved' => true,
            'order_code' => 'ORD-001',
            'parsed_amount' => $amount,
        ]);
    });
});
```

---

## 4. Daftar Package Name Aplikasi Merchant Umum

Anda dapat menambahkan atau mengubah daftar package name langsung di kolom **Package Name** di aplikasi QRIStener (pisahkan dengan koma):

| Aplikasi | Package Name |
| :--- | :--- |
| Gojek Merchant / GoBiz | `com.gojek.resto`, `com.gojek.gobiz` |
| DANA Bisnis | `id.dana.merchant` |
| Shopee Partner | `com.shopee.merchant.id` |
| GrabMerchant | `com.grab.merchant` |

---

## 5. Checklist Keamanan & Stabilitas Produksi

1. **Gunakan HTTPS:** Pastikan `URL Server Webhook API` di produksi menggunakan `https://` agar `X-Listener-Secret` terenkripsi.
2. **Secret Kuat:** Gunakan string acak minimal 32 karakter untuk `LISTENER_SECRET`.
3. **Matikan Battery Optimization di HP Android:** Buka *Pengaturan HP → Baterai → QRIStener → Tidak dibatasi (Unrestricted)* agar Android tidak mematikan `NotificationListenerService` di latar belakang.
4. **Sediakan Toggle Manual/Otomatis di Panel Admin:** Seperti pada FOLD OUT, sediakan pengaturan di panel admin agar owner dapat beralih ke **Verifikasi Manual** kapan saja jika HP kasir sedang offline atau baterai habis.
5. **Simpan Log `listener_events`:** Selalu simpan `event_hash` (UNIQUE) beserta `status` (`approved`, `ignored_manual_mode`, `no_matching_order`, `ambiguous_match`) untuk audit.

---

## 6. Troubleshooting

| Gejala | Penyebab & Solusi |
| :--- | :--- |
| **Test Koneksi gagal `401`** | `Listener Secret` di HP tidak sama dengan `LISTENER_SECRET` di server. |
| **Test Koneksi gagal `503`** | Environment variable `LISTENER_SECRET` belum di-set di server. |
| **Notifikasi GoBiz masuk tapi tidak tercatat di log QRIStener** | Cek izin *Akses Notifikasi* di Android, pastikan switch *Aktifkan Listener Pembayaran* menyala, dan pastikan package name aplikasi merchant ada di daftar. |
| **Nominal tidak cocok** | Pastikan pelanggan membayar **persis** sesuai nominal unik, dan tidak ada 2 pesanan pending dengan nominal yang sama. |
