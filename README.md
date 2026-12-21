# BlockMC · 0.0.1

Atlas dan editor **salinan world Minecraft Bedrock** untuk Android. Buka
world milikmu, jelajahi chunk yang sudah tersimpan, lihat inventori atau
metadata, lalu ekspor **salinan baru**. Semua pemrosesan dilakukan di perangkat.
Tidak butuh akun, internet, root atau Shizuku. Ini bukan produk resmi
Minecraft, Mojang atau Microsoft.

**Status kompatibilitas:** target Bedrock 26.71 dan Android 16, bukan jaminan
semua world dapat dibuka, disunting atau diimpor kembali di game. Gunakan
world percobaan lebih dulu. Lihat [matriks pengujian](docs/QA_REPORT.md)
untuk membedakan pengujian host, perangkat, dan bukti dari Minecraft.

## Cara pakai

1. Keluar dari world di Minecraft. Ekspor world percobaan menjadi `.mcworld`
   ke lokasi yang bisa dipilih. Di BlockMC pilih **Impor .mcworld**; atau pilih
   **Folder** untuk salinan folder world yang memuat `level.dat` dan `db/`.
   Picker Android tidak memberikan akses bebas ke folder data aplikasi lain.
2. Ketuk world di pustaka. **Buka peta world** untuk pan/zoom, pindah dimensi
   dan layer, atau ketuk sel untuk membaca koordinat dan menyimpan titik.
   Wilayah yang belum tersimpan atau tidak dipahami bukan terrain air/kosong.
   Luas biome hanya mencakup data teramati; ini bukan prediksi seluruh seed.
3. **Pemain & inventori** dan **Pohon NBT** membaca record lokal. Perubahan
   yang diizinkan menampilkan nilai lama dan baru. Pilih **Cadangkan** sebelum
   menguji edit; **Urungkan/Pulihkan** bekerja pada salinan di pustaka. Data
   yang belum dikenali tidak diberi tombol tulis.
4. **Ekspor .mcworld** ke **dokumen baru**. Jika tujuan tidak kosong, pilih
   nama baru. Jangan hapus arsip asli. Impor file ekspor sebagai world terpisah
   di Minecraft lalu periksa area, inventori, dan data lain sebelum menggunakan
   hasil edit. Backup privat BlockMC ikut hilang bila data aplikasinya dihapus.
5. Buka **Pengaturan** untuk tema Sistem/Terang/Gelap, Kurangi gerak,
   diagnostik lokal dan atribusi. Tidak ada laporan yang diunggah.

## Batas yang disengaja

- Atlas hanya merender chunk/subchunk yang didukung dari data dunia tersimpan.
  Peta tidak membuat terrain, memprediksi struktur dari seed, atau menebak data
  saat format tidak dimengerti. Palet default asli, bukan texture pack Minecraft.
  Untuk resource pack lokal yang disertakan oleh pemilik world, lihat [format
  dan batas pembacaan palet](docs/UI.md).
- Penampil NBT little-endian mempertahankan tag asing yang valid. Tulis
  terbatas pada field/version yang lolos validasi; tidak menulis ulang seluruh
  pohon. Nama world, kesulitan, GameType dan jumlah stack tertentu merupakan
  operasi berbeda. Menurunkan level Unbreaking yang sudah ada pada item dan
  skema tertentu juga didukung; lihat [batas editor](docs/NBT-EDITOR.md).
  Jika izin tulis tidak ditawarkan, record itu hanya dibaca.
- Daftar enchantment, equipment, offhand/ender chest dan wadah yang dapat
  dibaca bukan editor semua item/struktur/schema. Chest/block entity hanya diinspeksi;
  deteksi umum struktur terbangun (misalnya desa) tidak diimplementasikan.
  Arsip terenkripsi dan format
  ZIP/LevelDB tidak didukung ditolak, bukan dicoba diperbaiki.
- Salinan privat, rollback dan ekspor butuh ruang tambahan. Budget implementasi
  dasar membatasi 32.000 entri, 512 MiB per berkas dan 2 GiB total ekstraksi.
  Saat mendekati batas, gunakan world lebih kecil; file asli tidak ditimpa.

## Build lokal

Pakai JDK 21 (bytecode aplikasi menargetkan Java 17), Android SDK Platform 36 dan Build Tools 35.0.0. Atur
`ANDROID_HOME` atau `local.properties` lokal. Unduhan Gradle pertama butuh
koneksi untuk *build* saja; Android app bukan client jaringan.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
# Opsional dengan perangkat/emulator uji terhubung
./gradlew :app:connectedDebugAndroidTest
```

APK debug: `app/build/outputs/apk/debug/app-debug.apk`. Tidak ada key rilis
di repo. Workflow `blockmc-android-debug` dalam [codemagic.yaml](codemagic.yaml)
disiapkan **manual saja**, tanpa trigger otomatis/publishing. Memasukkan file
ini tidak menghubungkan akun atau menjalankan build. Pemilik memeriksa kuota
gratis sebelum menjalankannya; build lokal tidak memerlukan layanan CI.

## Untuk pengembang

- [Asal kode dan keputusan fork](docs/UPSTREAM.md) · [Manifest](docs/SOURCE_MANIFEST.json) · [Aset](docs/ASSETS.json)
- [Prosedur perbandingan dua implementasi LevelDB](tools/interop/README.md)
- [Hasil QA dan skenario tes perangkat](docs/QA_REPORT.md)
- [Lisensi AGPL](LICENSE) · [Atribusi](THIRD_PARTY_NOTICES.md)

Resource asli, pengujian, build yang dipin, dan source perubahan tersedia di
repository ini. Tidak ada world privat, resource pack game, atau APK dalam git.
