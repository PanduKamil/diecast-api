# DiecastData API v2 — Spring Boot

**Live demo (Swagger):** https://diecast-api.onrender.com/swagger-ui/index.html
Backend sistem manajemen gudang dan keuangan untuk bisnis resale diecast/hotwheels. Migrasi dari Javalin ke Spring Boot dengan arsitektur berlapis yang lebih terstruktur.

---

## Tech Stack

- **Java 17** + **Spring Boot 3.5**
- **Spring Data JPA** + **Hibernate**
- **PostgreSQL 16** (Docker untuk lokal, Neon untuk production)
- **Maven**
- **Lombok**
- **Spring Security** + **JWT (jjwt 0.11.5)**
- **Bucket4j** — rate limiting
- **springdoc-openapi 2.8.9** — Swagger UI

---

## Arsitektur

```
controller/   → Terima request, kembalikan response (HTTP layer)
service/      → Business logic + @Transactional
repository/   → Query database (JPA)
model/        → Entity (mapping tabel database)
dto/          → Request & Response object (pisah dari Entity)
exception/    → Custom exception + global error handler
security/     → JWT filter, rate limit filter, token util, security config
```

---

## Fitur

### Manajemen Barang

| Method | Endpoint                                | Deskripsi                                      |
| ------ | --------------------------------------- | ---------------------------------------------- |
| GET    | `/api/diecast?page=0&size=10&sortBy=id` | List barang (paginated)                        |
| GET    | `/api/diecast/{id}`                     | Detail satu barang                             |
| GET    | `/api/diecast/filter?statusParkir=true` | Filter by status parkir                        |
| GET    | `/api/diecast/search?nama=hotwheels`    | Search barang by nama                          |
| GET    | `/api/diecast/reseller`                 | Katalog reseller (tanpa harga modal, stok > 0) |
| POST   | `/api/diecast`                          | Tambah / restock barang(OWNER only)            |
| PUT    | `/api/diecast/{id}`                     | Update barang (OWNER only)                     |
| DELETE | `/api/diecast/{id}`                     | Hapus barang (OWNER only)                      |

**Business logic POST barang:**

- Jika nama barang sudah ada → update stok + hitung **weighted average modal**
- Jika barang baru → insert baru
- Otomatis catat **KELUAR MODAL** ke arus kas

### Transaksi Penjualan

| Method | Endpoint                                  | Deskripsi                                   |
| ------ | ----------------------------------------- | ------------------------------------------- |
| GET    | `/api/transaksi?page=0&size=10&sortBy=id` | Riwayat transaksi (paginated, terbaru dulu) |
| GET    | `/api/transaksi/{id}`                     | Detail transaksi                            |
| POST   | `/api/transaksi/jual`                     | Proses penjualan                            |
| POST   | `/api/transaksi/batal/{id}`               | Batalkan transaksi (OWNER only)             |

**Business logic POST jual:**

- Validasi stok cukup
- Snapshot harga modal saat transaksi
- Hitung komisi reseller (35%) + net profit owner
- Potong stok barang
- Otomatis catat 3 arus kas: MASUK MODAL + MASUK RESELLER + MASUK PROFIT

**Business logic batal transaksi:**

- Reverse 3 arus kas (KELUAR semua)
- Kembalikan stok barang
- Hapus data transaksi

### Booking

| Method | Endpoint                  | Deskripsi                     |
| ------ | ------------------------- | ----------------------------- |
| GET    | `/api/booking`            | List semua booking            |
| GET    | `/api/booking/{id}`       | Detail booking                |
| POST   | `/api/booking`            | Buat booking baru             |
| POST   | `/api/booking/lunas/{id}` | Proses pelunasan (OWNER only) |
| POST   | `/api/booking/batal/{id}` | Batalkan booking              |
| DELETE | `/api/booking/{id}`       | Hapus booking                 |

**Business logic booking:**

- Buat booking → potong stok (barang di-reserved)
- Pelunasan → catat transaksi + 3 arus kas + status COMPLETED
- Batal → kembalikan stok + status CANCELLED

### Arus Kas & Keuangan

| Method | Endpoint                       | Deskripsi                               |
| ------ | ------------------------------ | --------------------------------------- |
| GET    | `/api/arus-kas`                | Riwayat semua mutasi kas (OWNER only)   |
| GET    | `/api/arus-kas/dashboard`      | Dashboard saldo per dompet (OWNER only) |
| POST   | `/api/arus-kas/suntik`         | Suntik modal (OWNER only)               |
| POST   | `/api/arus-kas/reset/profit`   | Cairkan profit owner (OWNER only)       |
| POST   | `/api/arus-kas/reset/reseller` | Cairkan komisi reseller (OWNER only)    |
| GET    | `/api/arus-kas/{id}`           | Detail satu mutasi kas (OWNER only)     |
| DELETE | `/api/arus-kas/{id}`           | Hapus satu mutasi kas (OWNER only)      |

**Sistem dompet:**

- `MODAL` — dana belanja barang (masuk saat jual, keluar saat kulakan)
- `PROFIT` — keuntungan bersih owner
- `RESELLER` — komisi reseller (35% dari profit kotor)

**Dashboard response:**

```json
{
  "danaBelanjaModal": 341000,
  "profitSaatIni": 350000,
  "komisiSaatIni": 187500,
  "profitAllTime": 678448,
  "komisiAllTime": 315764,
  "totalOmset": 2314212,
  "roiPersen": 16.61
}
```

### Laporan Keuangan

| Method | Endpoint                                    | Deskripsi                                 |
| ------ | ------------------------------------------- | ----------------------------------------- |
| GET    | `/api/laporan/penjualan`                    | Laporan semua periode (OWNER only)        |
| GET    | `/api/laporan/penjualan?bulan=6&tahun=2026` | Laporan filter bulan & tahun (OWNER only) |

**Response laporan:**

```json
{
  "periode": "6/2026",
  "totalOmset": 1355000.0,
  "totalKomisi": 125500.0,
  "totalBersih": 234500.0,
  "totalModal": 915000.0
}
```

### Autentikasi & Role

| Method | Endpoint             | Deskripsi                                   |
| ------ | -------------------- | ------------------------------------------- |
| POST   | `/api/auth/register` | Register user baru (default role: RESELLER) |
| POST   | `/api/auth/login`    | Login → dapat JWT token + role              |

**Flow autentikasi:**

- Register → password di-hash dengan BCrypt → role otomatis RESELLER → simpan ke DB
- Login → verifikasi password → return JWT token (berlaku 24 jam) + role
- Semua endpoint selain `/api/auth/**` butuh token di header:

```
Authorization: Bearer eyJhbGc...
```

- Token tidak valid / tidak ada → 401 Unauthorized
- Lebih dari 10 request/menit ke `/api/auth/**` → 429 Too Many Requests

**Role-based access:**
| Role | Akses |
|---|---|
| OWNER | Semua endpoint |
| RESELLER | GET katalog reseller, POST transaksi/jual, POST booking |

Endpoint khusus OWNER:

- Semua endpoint `/api/arus-kas/**`
- Semua endpoint `/api/laporan/**`
- DELETE & PUT `/api/diecast/**`
- POST `/api/transaksi/batal/**`
- POST `/api/booking/lunas/**`
- GET `/api/diecast/**`

---

## Setup & Run (Lokal)

### Prerequisites

- Java 17+
- Docker Desktop (untuk PostgreSQL lokal)

### Langkah

1. Jalankan database:
   ```
   docker compose up -d
   ```
2. Jalankan aplikasi dengan profile `local`:
   ```
   ./mvnw spring-boot:run -Dspring-boot.run.profiles=local
   ```
   (Windows PowerShell: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"`)
3. Buka Swagger UI di `http://localhost:8080/swagger-ui.html`

### Membuat Akun OWNER (lokal)

Register lewat API selalu menghasilkan role RESELLER. Untuk jadi OWNER di
database lokal:

1. Register akun lewat Swagger (`POST /api/auth/register`)
2. Ubah role-nya lewat SQL:

```
docker exec -it diecast-db psql -U diecast -d diecast -c "UPDATE users SET role='OWNER' WHERE username='namaakun';"
```

3. Login ulang, role di response akan menjadi OWNER

### Pertama Kali Pakai

Database awal kosong. Alur: login sebagai OWNER, tambah barang lewat
`POST /api/diecast`, lalu coba jual lewat `POST /api/transaksi/jual`.

### Menjalankan Test

```
./mvnw test
```

Unit test service memakai mock. Test `contextLoads` butuh PostgreSQL lokal
jalan dan profile `local` aktif (`SPRING_PROFILES_ACTIVE=local`).

### Production

Set environment variable `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, dan `PORT`.

Untuk membuat nilai `JWT_SECRET` yang acak, jalankan ini sekali di PowerShell
lalu simpan hasilnya sebagai environment variable di server(Jangan dicommit ke github):

```
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

---

## API Documentation

![alt text](image.png)
![alt text](image-1.png)
![alt text](image-2.png)
![alt text](image-3.png)

---

## Error Handling

Semua error dikembalikan dalam format JSON konsisten:

```json
{
  "status": 404,
  "message": "Barang tidak ditemukan: 99",
  "timestamp": "2026-06-10T10:30:00"
}
```

| Status | Kondisi                                       |
| ------ | --------------------------------------------- |
| 200    | Request berhasil                              |
| 400    | Validasi input gagal / business rule violated |
| 401    | Token tidak ada atau tidak valid              |
| 403    | Role tidak punya akses ke endpoint ini        |
| 404    | Data tidak ditemukan                          |
| 429    | Terlalu banyak request (rate limit)           |

---

## Panduan Integrasi Frontend

### Base URL

```
http://localhost:8080                        (development)
```

### Alur Login

1. POST `/api/auth/login` dengan `{ username, password }`
2. Simpan `token` dan `role` dari response (localStorage / state)
3. Setiap request berikutnya tambah header:

```
Authorization: Bearer {token}
```

4. Kalau response 401 → hapus token, redirect ke halaman login

### Role-based UI

Cek `role` dari response login:

- `OWNER` → tampilkan menu dashboard, laporan, reset profit, semua manajemen
- `RESELLER` → tampilkan katalog (`/api/diecast/reseller`), form jual, form booking

### Response Pagination

Endpoint list barang dan transaksi return format:

```json
{
  "content": [...],
  "totalElements": 95,
  "totalPages": 10,
  "number": 0,
  "size": 10
}
```

Gunakan `content` untuk data, `totalPages` untuk navigasi halaman, `number` untuk halaman aktif.

### Request Body Contoh

**Login:**

```json
{ "username": "dudus", "password": "password123" }
```

**Tambah barang:**

```json
{
  "namaBarang": "Hot Wheels BMW",
  "hargaModalAvg": 50000,
  "hargaJualPerkiraan": 75000,
  "stok": 5
}
```

**Jual barang:**

```json
{ "barangId": 1, "jumlah": 1, "hargaJual": 75000 }
```

**Booking:**

```json
{
  "barangId": 1,
  "namaPembooking": "Budi",
  "hargaBooking": 70000,
  "jumlah": 1,
  "batasPembayaran": "2026-07-01"
}
```

### Status Codes yang Perlu Dihandle di Frontend

| Status  | Aksi Frontend                                         |
| ------- | ----------------------------------------------------- |
| 200/201 | Tampilkan data / success message                      |
| 400     | Tampilkan field `message` dari response sebagai error |
| 401     | Hapus token, redirect ke login                        |
| 403     | Tampilkan "Akses ditolak"                             |
| 404     | Tampilkan "Data tidak ditemukan"                      |
| 429     | Tampilkan "Terlalu banyak request, tunggu 1 menit"    |

---

## Catatan Teknis

- Semua operasi finansial menggunakan `@Transactional` — jika satu langkah gagal, seluruh operasi di-rollback otomatis
- Harga modal menggunakan **weighted average** — akurat saat ada restock dengan harga berbeda
- Snapshot harga modal disimpan per transaksi — histori profit tidak terpengaruh perubahan modal di masa depan
- Pencatatan mutasi kas masuk/keluar — setiap pergerakan uang tercatat masuk/keluar
- **DTO Pattern** — Entity tidak pernah di-expose langsung ke response. Request DTO memisahkan validasi input dari struktur database. Field sensitif seperti `hargaModalSnapshot` dan `netProfitOwner` tidak dikirim ke reseller
- **Dashboard keuangan** — saldo real-time per dompet, total omset, profit all-time, ROI otomatis terhitung
- **Role-based access** — role disimpan di JWT token, diverifikasi tiap request via Spring Security. OWNER akses penuh, RESELLER akses terbatas
- **Pagination** — endpoint list (`/api/diecast`, `/api/transaksi`) mendukung `?page=0&size=10&sortBy=id`, response berupa `Page<T>` dengan metadata `totalElements`, `totalPages`
- **Logging** — operasi penting (transaksi, booking, pembatalan) tercatat via `@Slf4j` untuk debugging dan audit
- **Laporan keuangan** — agregasi langsung dari tabel transaksi via JPQL, tanpa tabel baru. Support filter bulan/tahun via `EXTRACT(MONTH/YEAR)`
- **Rate limiting** — endpoint `/api/auth/**` dibatasi 10 request/menit per IP via Bucket4j, return 429 jika melebihi batas
- **Swagger UI** — dokumentasi endpoint otomatis, akses di `/swagger-ui.html`
- **Unit test** — logika uang di `TransaksiService` dan `BookingService` diuji dengan Mockito. Tes nominal pembatalan transaksi sempat menemukan bug (modal dicatat per unit, bukan total) yang kemudian diperbaiki.

---

## Roadmap

### ✅ Selesai

- [x] CRUD + Validasi + Exception Handler
- [x] Business Logic (Transaksi, Booking, ArusKas)
- [x] Spring Security + JWT Authentication
- [x] DTO Pattern
- [x] Role-based access (Owner vs Reseller)
- [x] Pagination & Logging
- [x] Laporan keuangan bulanan

### 🔧 Portfolio

- [x] Unit Testing (TransaksiService)
- [x] Unit Testing (BookingService)
- [x] API Documentation (Swagger/OpenAPI) — akses di `/swagger-ui.html`
- [x] Search barang by nama

### 🚀 Production Ready

- [x] Katalog reseller (hide hargaModal dari reseller)
- [x] Rate limiting (proteksi brute force login)
- [ ] Refresh token
- [x] Deploy
