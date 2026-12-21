# Inventaris dependensi Android yang diresolusi

BlockMC 0.0.1, Gradle 8.11.1. Dari hasil nyata
`./gradlew :app:dependencies --configuration debugRuntimeClasspath`;
modul/variant KMP, BOM dan manifest khusus debug **termasuk**.
Angka ini bukan jumlah pustaka jaringan atau binary native yang dimasukkan
ke APK. Baris kendala versi (`(c)`) tidak dihitung sebagai modul tersendiri;
pemilihan versi menggunakan sisi kanan `->`. Dependensi unit/UI test host
dan plugin build dicatat terpisah pada [manifest](SOURCE_MANIFEST.json).
Keterangan lisensi di bawah dibaca dari POM pinned, bukan tebakan dari nama.

| Grup | Artefak | Versi terpilih | Lisensi pada POM |
|---|---|---|---|
| androidx.activity | activity | 1.10.1 | The Apache Software License, Version 2.0 |
| androidx.activity | activity-compose | 1.10.1 | The Apache Software License, Version 2.0 |
| androidx.activity | activity-ktx | 1.10.1 | The Apache Software License, Version 2.0 |
| androidx.annotation | annotation | 1.9.1 | The Apache Software License, Version 2.0 |
| androidx.annotation | annotation-experimental | 1.4.1 | The Apache Software License, Version 2.0 |
| androidx.annotation | annotation-jvm | 1.9.1 | The Apache Software License, Version 2.0 |
| androidx.arch.core | core-common | 2.2.0 | The Apache Software License, Version 2.0 |
| androidx.arch.core | core-runtime | 2.2.0 | The Apache Software License, Version 2.0 |
| androidx.autofill | autofill | 1.0.0 | The Apache Software License, Version 2.0 |
| androidx.collection | collection | 1.5.0 | The Apache Software License, Version 2.0 |
| androidx.collection | collection-jvm | 1.5.0 | The Apache Software License, Version 2.0 |
| androidx.collection | collection-ktx | 1.5.0 | The Apache Software License, Version 2.0 |
| androidx.compose | compose-bom | 2025.05.01 | The Apache Software License, Version 2.0 |
| androidx.compose.animation | animation | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.animation | animation-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.animation | animation-core | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.animation | animation-core-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.foundation | foundation | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.foundation | foundation-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.foundation | foundation-layout | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.foundation | foundation-layout-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.material | material-icons-core | 1.7.8 | The Apache Software License, Version 2.0 |
| androidx.compose.material | material-icons-core-android | 1.7.8 | The Apache Software License, Version 2.0 |
| androidx.compose.material | material-ripple | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.material | material-ripple-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.material3 | material3 | 1.3.2 | The Apache Software License, Version 2.0 |
| androidx.compose.material3 | material3-android | 1.3.2 | The Apache Software License, Version 2.0 |
| androidx.compose.runtime | runtime | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.runtime | runtime-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.runtime | runtime-saveable | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.runtime | runtime-saveable-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-geometry | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-geometry-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-graphics | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-graphics-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-test-manifest | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-text | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-text-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-unit | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-unit-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-util | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.compose.ui | ui-util-android | 1.8.2 | The Apache Software License, Version 2.0 |
| androidx.concurrent | concurrent-futures | 1.1.0 | The Apache Software License, Version 2.0 |
| androidx.core | core | 1.13.1 | The Apache Software License, Version 2.0 |
| androidx.core | core-ktx | 1.13.1 | The Apache Software License, Version 2.0 |
| androidx.core | core-viewtree | 1.0.0 | The Apache Software License, Version 2.0 |
| androidx.customview | customview-poolingcontainer | 1.0.0 | The Apache Software License, Version 2.0 |
| androidx.emoji2 | emoji2 | 1.4.0 | The Apache Software License, Version 2.0 |
| androidx.graphics | graphics-path | 1.0.1 | The Apache Software License, Version 2.0 |
| androidx.interpolator | interpolator | 1.0.0 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-common | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-common-java8 | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-common-jvm | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-livedata-core | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-process | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime-android | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime-compose | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime-compose-android | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime-ktx | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-runtime-ktx-android | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-viewmodel | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-viewmodel-android | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-viewmodel-ktx | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.lifecycle | lifecycle-viewmodel-savedstate | 2.8.7 | The Apache Software License, Version 2.0 |
| androidx.profileinstaller | profileinstaller | 1.4.0 | The Apache Software License, Version 2.0 |
| androidx.savedstate | savedstate | 1.2.1 | The Apache Software License, Version 2.0 |
| androidx.savedstate | savedstate-ktx | 1.2.1 | The Apache Software License, Version 2.0 |
| androidx.startup | startup-runtime | 1.1.1 | The Apache Software License, Version 2.0 |
| androidx.tracing | tracing | 1.0.0 | The Apache Software License, Version 2.0 |
| androidx.versionedparcelable | versionedparcelable | 1.1.1 | The Apache Software License, Version 2.0 |
| com.google.guava | listenablefuture | 1.0 | The Apache Software License, Version 2.0 (warisan POM guava-parent:26.0-android) |
| org.jetbrains | annotations | 23.0.0 | The Apache Software License, Version 2.0 |
| org.jetbrains.kotlin | kotlin-stdlib | 2.1.21 | The Apache License, Version 2.0 |
| org.jetbrains.kotlin | kotlin-stdlib-common | 2.1.21 | The Apache License, Version 2.0 |
| org.jetbrains.kotlinx | kotlinx-coroutines-android | 1.9.0 | The Apache Software License, Version 2.0 |
| org.jetbrains.kotlinx | kotlinx-coroutines-bom | 1.9.0 | The Apache Software License, Version 2.0 |
| org.jetbrains.kotlinx | kotlinx-coroutines-core | 1.9.0 | The Apache Software License, Version 2.0 |
| org.jetbrains.kotlinx | kotlinx-coroutines-core-jvm | 1.9.0 | The Apache Software License, Version 2.0 |
| org.jspecify | jspecify | 1.0.0 | The Apache License, Version 2.0 |

Total: 82 koordinat modul unik pada debugRuntimeClasspath. Seluruh POM
menyatakan lisensi Apache-2.0 secara langsung atau melalui POM induk.
Komponen graphics-path:1.0.1 mempunyai library JNI empat ABI. Itu **bukan**
LevelDB native; engine world Kotlin tidak memakai library DB native.
