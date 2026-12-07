# Tinjauan keamanan ADSHIELD (Build 11)

Disusun memakai pendekatan di *Grim Prompter* (batas kepercayaan, STRIDE, bukti di kode). Ini **versi ringkas**:
runbook lengkapnya (laporan JSON per tahap, pembacaan seluruh repo secara read-only) **tidak** dijalankan.
Semua temuan di bawah dicek langsung pada kode dan `firestore.rules`. Tidak ada yang diuji dengan emulator.

## Batas kepercayaan
1. HP pengguna (tidak tepercaya): aplikasi, DataStore, SharedPreferences, VPN lokal.
2. Firebase Auth: identitas (email/sandi, Google).
3. Firestore + `firestore.rules`: satu-satunya penegak izin yang tepercaya.
4. Akun Owner (Google terverifikasi) dan staf (dokumen `staff/{uid}` yang hanya Owner bisa tulis).

## Temuan dan status
| # | Ancaman | Penanganan | Status |
|---|---|---|---|
| 1 | Pengguna mengubah paket/status/`proUntil` sendiri | Rules: user biasa hanya boleh `lastSeen`/`name` | Ditutup |
| 2 | Memanipulasi harga pembayaran | Rules membandingkan `amount` dengan `config/plans` | Ditutup |
| 3 | Mengulang persetujuan pembayaran | Update hanya dari status PENDING | Ditutup |
| 4 | Staf menyetujui pembayaran / memberi PRO ke akunnya sendiri | Rules: `uid` target harus beda dari staf (kecuali Owner) | Ditutup |
| 5 | Staf memberi role ke diri sendiri | Hanya Owner (email Google terverifikasi) yang bisa menulis `staff/*` | Ditutup |
| 6 | Mengubah jam HP untuk menambah jatah FREE | Semua waktu memakai `request.time` server, siklus 6 jam dipaksa rules | Ditutup |
| 7 | Mengedit/memulihkan catatan jatah lokal | Catatan ditandatangani HMAC Android Keystore + dikaitkan ke boot count | Ditutup |
| 8 | Membuat akun baru di HP yang sama untuk jatah baru | Kuota juga per perangkat (`devices/{hash}`), yang terbaru dihitung | Dikurangi (ANDROID_ID berubah saat factory reset) |
| 9 | Akun Owner dibajak | Tidak bisa dicegah dari aplikasi. Aktifkan verifikasi 2 langkah di akun Google Owner | **Risiko sisa** |
| 10 | APK ditandatangani kunci debug yang ada di repo publik | Siapa pun bisa membuat APK "update" dengan tanda tangan yang sama. Ganti ke kunci rilis privat sebelum dibagikan luas | **Risiko sisa** |
| 11 | API key di `google-services.json` terlihat publik | Batasi key ke paket + SHA-1 di Google Cloud Console. Izin data tetap dijaga rules | **Risiko sisa** |
| 12 | Banjir permintaan pembayaran PENDING / pembuatan akun massal | Rules tidak bisa membatasi laju. Perlu App Check / Cloud Functions | **Risiko sisa** |
| 13 | Bukti pembayaran (data pribadi) tersimpan tanpa batas waktu | Hanya pemilik dan staf keuangan yang bisa membaca. Belum ada penghapusan otomatis | **Risiko sisa** |
| 14 | Tidak ada "hapus akun" di server | Hanya profil lokal yang terhapus | **Belum dibuat** |

## Yang tidak dicakup
Logika VPN/DNS inti tidak diubah dan tidak ditinjau ulang. Aturan Firestore belum dites dengan emulator.
