# Hak cipta dan asal bahan

**BlockMC** © 2026 BlockMC contributors. Aplikasi dan source baru berlisensi
**AGPL-3.0-or-later**; lihat [LICENSE](LICENSE). Jika mendistribusikan APK
atau versi modifikasi, pertahankan atribusi dan sediakan corresponding source
serta instruksi build sesuai lisensi. Tidak ada aset, logo, tekstur atau
perangkat lunak permainan milik Mojang/Microsoft di dalam aplikasi ini.

**Blocktopograph** © 2016 Proto Lambda dan para kontributor. BlockMC
mengadaptasi pemetaan kunci/tag chunk serta pengindeksan storage palet X-Z-Y
dari `ChunkTag`, `WorldData` dan `V1_2_13_TerrainSubChunk`
([source upstream](https://github.com/ezmeo/blocktopograph/tree/23bb1e0dfb5c9e271d9a71e0267857fc9ce36de5)).
Kontributor dan pemelihara mencakup Proto Lambda, MithrilMania, MeowCat,
flagmaggot, rukiroki, serta kontributor fork. [Daftar asli](docs/licenses/BLOCKTOPOGRAPH-CONTRIBUTORS.md)
dipertahankan tanpa modifikasi. Blok antarmuka, editor, renderer dan ikon
BlockMC bukan salinan screenshot atau paket tekstur dari fork ini.
Lihat [audit referensi](docs/UPSTREAM.md) untuk dua fork lain.

| Komponen | Hak cipta/pemelihara dan lisensi | Penggunaan |
|---|---|---|
| Gradle Wrapper, Gradle | Gradle, Inc. / Gradle authors; Apache-2.0 | Skrip dan JAR Wrapper di repository; distribusi build dipin dengan checksum |
| Android Gradle Plugin, AndroidX Activity/Compose UI/Foundation/Material3, AndroidX Test | Android Open Source Project / AndroidX contributors; Apache-2.0 | Toolchain dan UI; SAF menggunakan API Android platform. AndroidX Test dan Compose test hanya pengujian |
| Kotlin, Compose Compiler plugin, kotlinx.coroutines | JetBrains dan kontributor; Apache-2.0 | Kotlin compiler, stdlib, coroutine lokal |
| Guava ListenableFuture, JSpecify, JetBrains Annotations | Google Guava / JSpecify / JetBrains contributors; Apache-2.0 | Dependensi transitif Android; versi dan POM di inventaris resolusi |
| Robolectric 4.16.1 | Robolectric contributors; MIT | Pengujian UI host, tidak dikirim dalam APK |
| JUnit 4.13.2 | Kent Beck, Erich Gamma, David Saff, Kris Vasudevan dan kontributor; EPL-1.0 | Hanya test host; bukan dependensi app rilis |
| Amulet-Team/leveldb-mcpe | The LevelDB Authors; BSD-3-Clause | **Hanya** implementasi pembanding pengujian host yang dibangun terpisah; tidak dikirim dalam APK |
| zlib | Jean-loup Gailly, Mark Adler; Zlib | Pustaka sistem untuk pembanding C++; tidak divendor dari upstream |

[Apache License 2.0](docs/licenses/APACHE-2.0.txt) disertakan. Metadata lisensi
distribusi transitif tetap melekat pada artefak dari Maven Central/Google
Maven. Untuk meninjau grafik resolusi versi aktual, jalankan
`./gradlew :app:dependencies --configuration releaseRuntimeClasspath`.
[Resolusi aktual 82 modul saat validasi debug](docs/RESOLVED_DEPENDENCIES.md) mencakup juga AndroidX Graphics Path.
Inventaris sumber yang dipin: [SOURCE_MANIFEST.json](docs/SOURCE_MANIFEST.json).
Minecraft dan Bedrock adalah merek pemilik masing-masing. BlockMC adalah
alat pihak ketiga, tidak disetujui, disponsori, atau diterbitkan Mojang atau Microsoft.
