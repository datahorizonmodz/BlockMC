# Audit fondasi: pilihan, penolakan, dan batas pembuktian

Paket pengembangan (bukan source app) diperiksa per entri: CRC 15/15;
SHA256SUMS 14/14. Paket 50.894 byte, SHA-256
`69373a855907b7dd618c15b9b4a534a3c5dc883073fdf014381ccf09d93bacf2`.
Paket memuat riset historis, bukan world uji 26.71. Audit berikut
mengambil ulang pohon Git dan 42 file relevan dari tiga revision tetap. Konten sumber cocok dengan
object ID Git per file (19/12/11 pada ketiga fork). Hasil
skrining 115 repository dalam bahan awal **bukan** pengujian runtime 115 aplikasi.

* [ezmeo/blocktopograph @ 23bb1e0](https://github.com/ezmeo/blocktopograph/tree/23bb1e0dfb5c9e271d9a71e0267857fc9ce36de5):
  608 entri pohon. Fork Java lama tetapi berguna untuk kontrak tag/kunci dan
  urutan voxel. `V1_2_13_TerrainSubChunk` membedakan v8 (count) dan v9
  (count + indeks Y); BlockMC mengimplementasikan sendiri pembacaan
  terukur pada Kotlin, validasi field, transaksi berbasis salinan, dan UI.
  Modul Android upstream menonaktifkan task AndroidTest; klaim versi pada
  README/versionName bukan hasil tes. Referensi Firebase terkomentar pada
  build upstream tidak diaktifkan kembali. Tidak mengimpor seluruh build,
  JNI lama, font, ikon, sumber daya permainan atau texture submodule.
* [junkers123/blocktopograph @ a1727a9](https://github.com/junkers123/blocktopograph/tree/a1727a9511b2f3acb6dac5a979a7a407d134a1f6):
  1.330 entri. `WorldImporter` dan `WorldExporter` dipelajari untuk aliran
  import/export; tidak disalin. Di BlockMC, picker Android memberi akses
  atas berkas yang dipilih, salinan privat dikelola per generasi, sumber
  tidak ditimpa. Tidak menggunakan Shizuku ataupun direktori Minecraft hidup.
* [2190303755/blocktopograph @ d33b3d7](https://github.com/2190303755/blocktopograph/tree/d33b3d7e0d921734ca4de1b5878427afb1083df4):
  1.685 entri; referensi perbedaan `Chunk.kt`, `SubChunk.kt`,
  `SatelliteLayer.kt`, Compose dan model map. Tidak mengadopsi seluruh
  grafik dependensi (antara lain HiveMC LevelDB, Shizuku, MapCompose, Coil)
  atau SDK37 dari fork ini. App menargetkan API36.
* Submodule native fondasi pertama dipin ke **Amulet-Team/leveldb-mcpe**
  `4846fc72c7eda860b1bcf6efc58920a9273da928`; fork storage menunjuk
  `8fb637be077c3747cae1a8aecff1a14570d39921`. Pembanding host menggunakan
  pin pertama saja. Submodule Mojang/bedrock-samples
  `8f675ac1018d3c170a8cc1027421275c7867ad2b` tidak dikemas. Pohon ketiga
  tidak memiliki gitlink. Tidak ditemukan `.mcworld`, `level.dat` atau tabel
  `.ldb` dalam ketiga checkout ini.

**Target permainan, bukan sertifikat kompatibilitas.** Pada 21 Desember 2026,
indeks [Release Changelogs Mojang](https://feedback.minecraft.net/hc/en-us/sections/360001186971-Release-Changelogs)
mencantumkan [Bedrock Edition 26.71 Hotfix](https://feedback.minecraft.net/hc/en-us/articles/51139845580557-Minecraft-Bedrock-Edition-26-71-Hotfix-Changelog)
(15 Desember). Tidak mengasumsikan setiap world memakai header/palet seragam.
Hasil host, kemampuan parser, dan pengujian di game dipisahkan di [QA](QA_REPORT.md).


**Identity:** `io.github.datahorizonmodz.blockmc` berbeda dari applicationId
upstream. Halaman listing publik Google Play untuk ID persis ini membalas
HTTP 404 saat audit. Ini **bukan** jaminan reservasi package name di Play
Console, dan tidak dilakukan pendaftaran, publish, atau release signing.
