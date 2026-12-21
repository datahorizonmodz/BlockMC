# Alur penyimpanan BlockMC 0.0.1

BlockMC bekerja pada **salinan lokal**. Tutup Minecraft sebelum menyalin folder:
SAF tidak dapat memaksa sebuah aplikasi lain membuat snapshot konsisten. Pilihan
terbaik adalah ekspor `.mcworld` dari permainan. Sumber perlu dapat dibaca,
bukan ditulis. BlockMC tidak memakai root, Shizuku, izin mengakses semua berkas
atau jalan pintas untuk folder Android yang dibatasi.

## Dari impor sampai ekspor

1. Pilih satu `.mcworld` lewat pemilih dokumen atau pilih satu folder world.
   Arsip bersarang satu folder dapat dinormalisasi bila isinya tepat satu world.
   Dua world ambigu tidak digabungkan. Mengimpor berkas yang sama dua kali
   menghasilkan dua salinan terpisah, bukan menimpa proyek.
2. Seluruh data disalin ke area sementara privat di luar backup sistem. Nama
   dan tipe entri, batas ukuran, CRC ZIP, tanda header `level.dat`, penunjuk
   `db/CURRENT` serta keberadaan manifest diperiksa. Ini **bukan** bukti bahwa
   Minecraft versi tertentu dapat membuka world. Format lebih lanjut diperiksa
   oleh pembaca LevelDB/NBT. Folder SAF diperiksa lagi untuk mendeteksi
   perubahan yang dilaporkan penyedia dokumen.
3. File lain seperti referensi resource pack dan entri yang tidak dikenali
   tidak dibuang. Baseline dan salinan kerja terpisah, dengan inventaris
   SHA-256 per file dan daftar folder. Setelah verifikasi ulang, satu rename
   mempublikasikan impor. Salinan baru menyimpan fingerprint locator sumber,
   bukan izin akses untuk membuka kembali atau menimpa sumber.
4. Edit memakai satu salinan staging baru, bukan database aktif. Callback editor
   selesai dan DB ditutup sebelum validasi serta pertukaran pointer secara
   atomik. Tersedia satu undo dan satu cadangan manual. Restore memakai salinan
   terverifikasi dari backup manual terakhir atau baseline jika tidak ada
   backup manual. Baseline awal tidak diganti. Perubahan yang dibatalkan tidak
   mempublikasikan generasi parsial. Pada pembukaan kembali, staging yang tidak
   terkomit dikumpulkan; data pengguna di luar BlockMC tidak dihapus.
5. Pilih **dokumen baru dan kosong** saat ekspor. BlockMC memvalidasi inventaris
   kerja, membangun ZIP dengan `level.dat` dan `db/` di akar, membuka ZIP ulang,
   memeriksa CRC+SHA-256 isi terhadap salinan, lalu menyalin ke tujuan dan
   membaca ulang untuk memverifikasi hash arsip. Tujuan nonkosong atau URI
   sumber ditolak. Penyedia yang tidak mendukung baca ulang dapat menggagalkan
   ekspor; pilih penyimpanan lokal yang mendukung baca/tulis. Pembatalan atau
   kegagalan penyedia eksternal dapat meninggalkan dokumen kosong/parsial;
   jangan impor hasil ekspor yang tidak dilaporkan berhasil. Tidak ada world
   asli yang ditimpa.

## Batas preview

Maksimum 32.000 entri, 40 segmen path, 512 MiB per file dan 2 GiB data per
world/arsip, dan 16 MiB untuk direktori pusat ZIP; batas advisory ruang bebas minimal 32 MiB. ZIP64, arsip split/enkripsi,
symlink, nama ambigu dan tipe khusus tidak diterima. Batas rasio kompresi
300:1 berlaku untuk entri di atas 1 MiB. Impor awal membutuhkan ruang untuk
baseline + salinan kerja + arsip sementara; edit/restore/backup menambah satu
salinan sementara selama operasi. Periksa sisa penyimpanan sebelum mengimpor
world besar. Hanya satu operasi pustaka privat aktif; tidak ada sinkronisasi
cloud. Android atau penyedia tetap dapat melaporkan ruang tersedia berubah
di tengah operasi; kegagalan tidak mempublikasikan staging.

Menu validasi bukan jaminan 26.71, perangkat fisik, atau edit skema yang belum
didukung. Pastikan game dapat membuka ekspor terpisah sebelum menghapus
backup pribadi Anda.

### Menjalankan uji round-trip arsip sendiri

Opsional, tentukan `BLOCKMC_FIXTURE_MCWORLD` sebagai path berkas lokal milik
Anda, lalu jalankan:

```sh
./gradlew --no-daemon :app:testDebugUnitTest --tests '*WorldArchiveRoundtripFixtureTest'
```

Tanpa variabel tersebut hanya pengujian fixture opsional ini yang dilewati.
Tes membaca sumber saja; backup/restore/ekspor dan reimpor menggunakan folder
sementara. Hasil pemeriksaan independen pada contoh historis Parkour resmi
(2022): semua delapan file, termasuk empat file LevelDB, tetap identik dengan
sumber berdasarkan SHA-256 setelah round-trip. CRC arsip lolos; arsip sumber
tetap identik. Ini bukan pengujian membuka ulang di Minecraft 26.71.
