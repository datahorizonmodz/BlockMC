# Catatan verifikasi BlockMC 0.0.1 (VC1)

Tanggal audit: **21 Desember 2026**. Target Android 16/API 36, Bedrock 26.71.
Tidak ada klaim kompatibilitas universal; tes struktur disk/host berbeda dari
keberhasilan membuka world di aplikasi Minecraft. **Jangan gunakan satu-satunya
salinan world untuk pengujian.**

## Bukti yang dapat diulangi

1. Paket spesifikasi: 50.894 byte; CRC 15/15 dan SHA256SUMS 14/14. Tiga sumber
   Git diambil ulang pada commit yang tercantum dalam [manifest](SOURCE_MANIFEST.json).
2. **World publik historis:** [Sample Parkour World buatan Microsoft](https://github.com/microsoft/minecraft-samples/tree/eb166cbd5568db6f48d3d92f45f9842d55313469/parkour_sample_world),
   Juni 2022, MIT; 59.514 byte, SHA-256
   `a5af6482a0fad3044696818ef54779f38bf205b6c2b2131830b1722c8dfe8129`.
   Arsip tidak dikemas di proyek. Pengujian memakai salinan sementara.
   Header/StorageVersion 8, `lastOpenedWithVersion=[1,17,41,1,0]` dan
   `MinimumCompatibleClientVersion=[1,17,40,0,0]` tercatat di metadata world;
   ini **bukan** world yang terakhir dibuka dengan Bedrock 26.71.
   - Salinan melalui core impor → backup → restore → ekspor → impor kembali.
     Pemeriksaan terpisah CRC ZIP + SHA-256 setiap file: **8/8** identik
     termasuk keempat berkas database, dan arsip asal tidak berubah.
   - Operasi edit terpisah pada salinan world historis: inspeksi 95 tag root,
     ubah nama → ekspor → impor kembali. Hanya `level.dat` dan `levelname.txt`
     yang berubah. Penggantian balik/undo menghasilkan byte awal dan hash
     arsip asli tetap sama. Ini bukan pengujian menjalankan Minecraft.
   - [CompareSnapshot](../tools/interop/CompareSnapshot.java) membandingkan
     pembaca Kotlin dengan iterator Amulet-Team C++: **483/483 key dan semua
     byte value cocok**. File berisi 119 subchunk v9. Atlas mengindeks 92
     koordinat chunk dan 42 marker dari data tersimpan. Dari 23.552 sel
     potensial, masing-masing mode surface, height, biome permukaan, dan
     irisan Y=0 mengembalikan data untuk **20.480 sel**. Sisa 3.072 tidak
     diubah menjadi terrain palsu. Decoder fixture Python terpisah membaca langsung
     NBT palette + word storage dari hasil native. **20.480/20.480** kolom cocok
     per koordinat, nama blok teratas, tinggi Y serta ID biome Data2D terhadap
     hasil Kotlin. Pengujian diulang terhadap kelas `:app:compileDebugKotlin`
     aktual (Kotlin 2.1.21/JDK 21), dengan hasil sama. Bukti ini membandingkan
     *data*, bukan screenshot game.
3. **Fixture sintetis, pembanding independen:** [prosedur dan source generator](../tools/interop/README.md).
   Native LevelDB C++ membuat SSTable raw-zlib berisi delapan record dan WAL
   aktif. Native tulis/baca ulang: 8/8. Pada salinan kedua, update WAL dan
   delete/tombstone menghasilkan 7/7 record yang benar. Perubahan oleh Kotlin
   pada salinan staging (inventory Count 7→8): pembacaan kembali oleh native
   mempertahankan **8 key, tujuh value lain identik, hanya satu byte berubah
   dari total 171 byte pada record pemain**. Byte utuh cocok dengan expected
   yang ditulis independen. Engine world dalam APK tidak menautkan LevelDB native; artefak native khusus grafis AndroidX dibedakan di bawah.
4. Uji host dan Android dipisahkan pada tabel berikut. Perintah build/test
   yang tersedia: [BUILD](BUILD.md). Audit source memeriksa pemisahan sumber
   picker, generasi privat dan dokumen ekspor. Verifikasi hasil pengujian
   mengacu ke **batas yang disebut**, bukan semua kemungkinan perangkat/world.

## Matriks hasil

| ID | Status dan batas evidence |
|---|---|
| B01 / B02 | Hasil toolchain dan Gradle dicatat di bagian **Build & UI**. Uji JVM terarah terpisah: 9 tes engine, 11 tes editor NBT dan 7 tes storage berhasil (JUnit 4.13.2). |
| B03 / B04 / B05 | Manifest sumber menetapkan target36 pada Gradle, menghapus INTERNET dari merge dan menolak app backup. Tiga manifest hasil merge/package pra-APK menunjukkan min29/target36; hanya permission privat `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` yang dideklarasikan sebagai uses-permission. Tidak ada INTERNET ataupun izin storage luas. Tidak ada JNI buatan proyek. Graf debug berhasil diresolusi (82 modul). AAR AndroidX Graphics Path 1.0.1 memuat empat ABI; ketiga segmen PT_LOAD pada masing-masing ELF memiliki p_align=16.384. Ini pemeriksaan komponen, bukan uji APK terinstal atau runtime HP 16 KB. Hasil inspeksi APK/ELF dan perangkat dipisahkan pada bagian **Build & UI**. |
| B06 | PASS pemeriksaan scope: pencarian terarah pada file calon commit tidak menemukan private-key header, pola token GitHub/Google/AWS, jalur workspace privat, berkas signing, APK atau arsip world pengguna. Pemeriksaan pola bukan bukti formal ketiadaan segala jenis rahasia. Fixture biner di `src/test/resources` adalah **buatan generator**, bukan arsip game. |
| I01 / I02 | PARTIAL: core arsip resmi berfungsi. Picker, izin/dismiss provider nyata dan import folder di Android fisik NOT RUN. |
| I03 | PASS (host): validasi nama/tipe entri, quota, konflik root, struktur arsip dan kegagalan tidak menghasilkan world terpublikasi. |
| I04 | PARTIAL: rollback setelah cancellation/failure dan budget ruang diuji host; power loss nyata dan provider gagal di tengah penulisan perangkat NOT RUN. |
| D01 | PASS terbatas format fixture: kesetaraan seluruh 483 KV nyata serta SST/WAL/tombstone sintetis. Varian LevelDB yang tak dipahami ditolak. Bukan dukungan penuh semua legacy. |
| D02 | PASS untuk contoh v8/v9, X/Z/Y negatif, Nether/End sintetis dan v9 world publik. Format historis/baru lain tidak disertifikasi. |
| D03 | PASS terbatas: Data3D terkode pada fixture independen dan biome historis pada Parkour, sel tanpa informasi tidak diasumsikan. |
| D04 | PASS terbatas fixture: aktor melalui digp, chest/block entity, posisi pemain. Tidak mengklaim semua actor/struktur tersedia. |
| D05 / E02 / E03 | PASS untuk edit allowlist yang diuji: preview stale/range tak valid ditolak, field tak terpilih terjaga, Count 7→8 diverifikasi C++. |
| E01 / E04 | PARTIAL: fixture player/slots, tree typed dan batas parser diuji host; bukan editor skema bebas. UI/equipment nyata di game terbaru NOT RUN. |
| E05 | PASS pada host: generasi salinan, undo/backup/restore dan kegagalan sebelum commit; integritas file ekspor diperiksa. Kehilangan daya fisik NOT RUN. |
| M01 / M02 | PARTIAL: seluruh tile di empat mode dibaca, pivot/koordinat/coverage diuji; akurasi visual dibanding game target dan gestur Infinix NOT RUN. |
| M03 | PARTIAL: sumber marker teramati dan koordinat diuji. Tidak ada locator struktur spekulatif; verifikasi struktur per-versi pada world nyata terbaru NOT RUN. |
| M04 | PARTIAL: batas indeks, cache dan cancellation diuji pada fixture kecil. World multi-GB, jank, thermal dan peak RAM pada perangkat belum dibenchmark. |
| X01 | PASS pada dua tingkat host: arsip berakar benar dan 8 file Parkour cocok setelah roundtrip. |
| X02 / X03 | **NOT RUN:** impor hasil edit ke Minecraft Bedrock 26.71 di perangkat nyata, login dunia, simpan, keluar dan buka lagi. Cross-reader bukan pengganti ini. |
| U01 / U02 / U03 / U04 | Pengujian fisik Android 16, Infinix, TalkBack, font scale, performa dan airplane mode fisik **NOT RUN**. Status pengujian UI host pada bagian Build & UI. |
| R01 | PASS audit source: lima berkas ikon/foreground/mask dicocokkan SHA-256 dengan inventaris aset, dua pemberitahuan offline identik dengan naskah utama. Tiga pin kode, submodule, lisensi AGPL-3.0-or-later, original vectors, atribusi upstream, notices dan full AGPL disertakan. |
| R02 | PASS konfigurasi lokal: YAML berhasil diparse, tepat satu workflow dengan 3 script dan artifact; tanpa triggering/publishing; tidak menghubungkan Codemagic, menjalankan build cloud, membeli menit, atau menguji layanan tersebut. |
| R03 | Ref GitHub yang diterbitkan diverifikasi secara terpisah setelah commit. Dokumen ini tidak menyisipkan hash commit-nya sendiri. |

## Build & UI

Audit token tema statis: rasio kontras sRGB untuk body utama terhadap
background adalah 16,48:1 (gelap) dan 14,29:1 (terang). Untuk pasangan
surfaceVariant/onSurfaceVariant: 7,55:1 dan 6,90:1. Ini bukan tes seluruh
keadaan komponen, TalkBack, font besar, atau bukti keterbacaan di HP.

Inspeksi langsung APK debug: `aapt dump badging` menunjukkan package
`io.github.datahorizonmodz.blockmc`, versi 0.0.1/VC1, min29/target36.
Hanya izin receiver privat; tidak ada INTERNET atau izin storage luas.
Verifikasi tanda tangan debug APK v2 dan `zipalign -c -P 16 4` berhasil.
Empat library grafis AndroidX dari empat ABI, tidak ada database/fixture world
di APK, dan dua naskah lisensi yang dikemas identik dengan sumber.
Build lokal `:app:assembleDebug` dan `:app:assembleDebugAndroidTest` lolos.
APK aplikasi dari source yang telah diperbaiki: **25.439.901 byte**, SHA-256
`b155991f556e4ce1085103381bc75211ba6876fbc124ad7f63b5047a3635d47c`.
Inspeksi CRC atas 155 entri APK berhasil; tanda tangan hanya debug. Hash ini
mengidentifikasi salinan hasil build lokal, bukan janji identitas biner setelah
dibangun ulang dengan kunci debug berbeda.
Ini verifikasi artefak, bukan eksekusi pada perangkat dengan page size 16 KB.

Run integrasi pertama: 34 dari 35 tes lolos, 1 gagal menunggu Compose idle saat
preview edit (`AtlasAndEditorUiTest`), tanpa test dilewati. Run tersebut
mencakup Robolectric Android 16, SAF dengan test provider, fixture arsip
publik, cache atlas, decoder, local resource pack serta editor NBT. Setelah form
diubah agar input dan konfirmasi tidak saling berebut fokus, rerun pada source
akhir meluluskan **35/35 tes** (0 gagal, 0 error, 0 dilewati). Preview tidak
mengubah file sebelum disetujui; simpan dan undo pada salinan lulus.

**Hasil build akhir:** keempat task `:app:testDebugUnitTest`,
`:app:assembleDebug`, `:app:assembleDebugAndroidTest`, `:app:lintDebug`
selesai dengan exit 0 (82 task Gradle, 16 dieksekusi, 66 up-to-date).
Lint: **0 error, 18 warning** (15 saran UseKtx; masing-masing 1
DataExtractionRules, ObsoleteSdkInt dan MonochromeLauncherIcon). Build
menyediakan ikon monochrome untuk v33+, dan data world menggunakan ruang
privat di luar backup. APK instrumentation berhasil dikompilasi, **tidak**
dijalankan pada perangkat: 2.351.575 byte; SHA-256
`bcc5a7e16e0175e67889502f805ff12b589af7e8cf24683a53e63a2fa6caaeb1`.

Perintah pengujian: [BUILD](BUILD.md). Status perangkat fisik dan game target tetap NOT RUN.

### Bukti visual Atlas, host Android API 36

[**Buka tangkapan Atlas 393 × 852**](qa/BlockMC-Atlas-Parkour-Robolectric-API36.png).
Ini tangkapan UI Compose yang berjalan di Robolectric API 36 (native graphics),
bukan desain ulang, screenshot dari game, atau layar HP. Sampel Parkour hanya
dipakai untuk memperoleh sel terrain asli; pada jendela tangkapan, 70/70 chunk
calon telah diperiksa dan daerah di luar data terlihat berarsir. Tes menunggu
data terdekode dan memeriksa piksel terrain sebelum menyimpan PNG. Sumber data:
Microsoft Corporation, sampel Parkour historis berlisensi [MIT](licenses/MICROSOFT-SAMPLE-MIT.txt).
Gambar tidak memuat data world pengguna; world, ikon dan tekstur game tidak didistribusikan.

## Pemeriksaan berikutnya di dunia percobaan

1. Android 16: pasang APK debug sesuai package, nyalakan mode pesawat, tes
   picker file/folder, input, tombol Back, tema, rotasi dan font scale.
2. Buat/export world uji **26.71** yang bebas data pribadi. Simpan satu salinan
   asal; catat hash/versi. Masukkan tanda di koordinat negatif, kunjungi
   Nether/End, simpan chest, mob, item ber-enchant dan area yang belum dijelajahi.
3. Bandingkan layer/koordinat hasil app dengan game. Bedakan region belum
   tersimpan/tidak dikenali dari biome atau blok yang benar-benar terbaca.
   Uji pada ponsel dengan memori terbatas dan world sedang/besar.
4. Lakukan **satu** edit yang didukung, ekspor ke file baru, lalu buka world
   hasil di game; periksa spawn, hitungan item, area lama, kecocokan add-on,
   simpan/keluar/buka kembali. Uji undo/restore pada salinan. Jangan berbagi
   file/database akun pribadi ke repo atau melaporkan seed/record pribadi.
5. Tandai PASS hanya untuk versi app, versi game, world dan perangkat yang
   benar-benar diuji. Pencocokan biner host bukan hasil uji GPU, Android SAF
   nyata, kehilangan daya, kecepatan frame, atau jaminan kebal korupsi.
