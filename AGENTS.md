# Bekerja di BlockMC

- Repo ini hanya untuk BlockMC. Target Android API 36, Kotlin/Compose; identitas
  aplikasi dan versi tunggal pada `app/build.gradle.kts`.
- App offline tanpa INTERNET, analytics, server, login, root, Shizuku atau
  akses menyeluruh penyimpanan. Jangan menambahkan otomasi cloud atau signing release.
- Original hanya untuk impor. Operasi edit wajib memegang transaksi generasi
  staging, expected-before, pemeriksaan struktur, dan rollback. Jangan menulis
  file asal picker. Jangan menebak tag/profil versi, struktur, item atau biome.
- Tetap bounded untuk decoding, jumlah entri, indexing, prefetch dan cache.
  Jangan membaca database/file, menjalankan kompresi atau decode besar di UI thread.
- Gunakan hanya fixture yang dibuat sendiri atau punya izin jelas. Jangan commit
  world pengguna, APK, keystore, cache, credential atau resource game.
- Jalankan `./gradlew testDebugUnitTest lintDebug assembleDebug` dari root;
  uji perangkat dan game terpisah. Laporkan gate yang belum dijalankan.
- Pertahankan lisensi AGPL dan atribusi. Dokumentasikan sumber, pin, status,
  serta kompatibilitas baru di docs/SOURCE_MANIFEST.json dan docs/QA_REPORT.md.
