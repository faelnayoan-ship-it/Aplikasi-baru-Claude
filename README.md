# ADSHIELD (VPN DNS) v1.1

Pemblokir iklan & tracker lokal berbasis VpnService (Android, Jetpack Compose).

## Yang baru di v1.1
- GUI baru: latar aurora, kartu kaca (glass), tombol gradien, emblem perisai beranimasi, navigasi pill melayang.
- 6 tema warna (Pengaturan > Tampilan): Royal Violet (default), Emerald Night, Ocean Blue, Sunset Gold, Rose Quartz, Neon Cyan. Berubah langsung.
- 11 bahasa (Pengaturan > Bahasa, atau chip bahasa di Beranda): Indonesia, English, Jawa, Español, Français, Português, العربية (RTL), हिन्दी, 中文, 日本語, 한국어. Teks berubah langsung tanpa restart.
- Akun: Daftar, Masuk (email + kata sandi), Masuk dengan Google, Keluar, Ganti akun, Hapus akun, Mode tamu.

## Mengaktifkan "Lanjutkan dengan Google"
1. Google Cloud Console > APIs & Services > Credentials.
2. Buat OAuth client ID tipe **Android** (package `com.aistudio.adshield.vpmxrk` + SHA-1 keystore Anda).
3. Buat OAuth client ID tipe **Web application**, salin Client ID-nya.
4. Salin `.env.example` menjadi `.env`, lalu isi `GOOGLE_WEB_CLIENT_ID=<web client id>`.
5. Build ulang. Tanpa langkah ini tombol Google menampilkan pesan "belum dikonfigurasi".

## Menambah / memperbaiki terjemahan
Teks sumber = bahasa Inggris. Tiap bahasa ada di `app/src/main/java/com/example/ui/strings/Tr*.kt`
(pasangan `"English" to "Terjemahan"`). Teks yang belum diterjemahkan otomatis tampil dalam bahasa Inggris.
Di kode, gunakan `strings.t("English text")` atau `strings.t("Hello, {0}", nama)`.

## Catatan keamanan akun
Akun memakai Firebase Authentication (Email/Password dan Google). Profil (email, nama, paket) dan kuota FREE disimpan di Cloud Firestore; paket dan status hanya bisa diubah Owner lewat aturan keamanan Firestore (`firestore.rules`). Kata sandi dikelola Firebase, tidak disimpan di aplikasi. Domain dan riwayat penelusuran tidak dikirim ke server.

## Build
Buka di Android Studio (Open), Sync Gradle, jalankan. Hapus baris `signingConfig = signingConfigs.getByName("debugConfig")` bila diminta README lama.


## Role dan Owner Panel
- **Owner**: akun Google `faelnayoan@gmail.com` (email harus terverifikasi). Akses penuh dan perlindungan tanpa batas waktu.
- **ADMIN** dan **FINANCE**: diberikan Owner lewat Owner Panel > Staf & Role (disimpan di `staff/{uid}`).
  ADMIN mengelola pengguna dan pembayaran; FINANCE hanya memeriksa pembayaran.
- Aturan keamanan ada di `firestore.rules` (salinan di `app/src/main/assets/firestore.rules`).
  Setiap kali file ini berubah, publikasikan ulang di Firebase Console > Firestore > Rules.
  Di aplikasi: Owner Panel > Pengaturan > **Salin aturan Firestore**.
- Tinjauan keamanan: `SECURITY_REVIEW.md`.
