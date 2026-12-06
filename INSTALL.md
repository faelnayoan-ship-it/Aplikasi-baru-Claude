# Cara mendapatkan & memasang APK ADSHIELD

## 1. Build otomatis di GitHub
1. Upload seluruh isi folder ini ke repository GitHub (branch `main`).
2. Buka tab **Actions** > workflow **Build ADSHIELD APK** (jalan otomatis saat push, atau klik *Run workflow*).
3. Setelah hijau, buka run tersebut > bagian **Artifacts** > unduh **ADSHIELD-APK** (zip berisi `ADSHIELD-debug.apk`).
4. Opsional: buat tag `v1.1` (`git tag v1.1 && git push --tags`) agar APK muncul di **Releases**.
5. Opsional: tambah secret `GOOGLE_WEB_CLIENT_ID` (Settings > Secrets > Actions) untuk login Google.

## 2. Pasang di HP (Android 15 / POCO C71)
1. Pindahkan APK ke HP, buka dengan aplikasi File.
2. Izinkan "Pasang aplikasi tidak dikenal" untuk aplikasi File/Browser bila diminta.
3. Buka ADSHIELD > **MULAI PROTEKSI** > izinkan notifikasi dan izin VPN.

## 3. Uji di perangkat
1. Matikan Private DNS (Pengaturan Android > Jaringan > DNS Pribadi > Nonaktif).
2. Menu Pengaturan > Diagnostik Langsung > JALANKAN DIAGNOSTIK; semua baris harus PASS/WARN yang masuk akal.
3. Buka situs/app beriklan; cek Statistik dan Log Proteksi bertambah (angka berasal dari kueri DNS nyata).
4. Matikan proteksi: internet harus normal. Ganti WiFi <-> data seluler: VPN harus pulih.
5. Menu Aplikasi: pilih aplikasi yang difilter (Mode A/B), mulai ulang proteksi, pastikan hanya aplikasi itu yang terfilter.
