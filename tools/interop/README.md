# Uji interoperabilitas lokal, bukan benchmark/game roundtrip

Peralatan opsional untuk *developer host* (Linux, C++17, header/library zlib,
Python 3). Tidak dipakai app dan tidak dijalankan saat perangkat offline.
Gunakan direktori temporer baru untuk setiap input dan output. CLI C++
membuka database melalui API native; bahkan saat membaca, LevelDB bisa mengganti
WAL/manifest. **Jangan gunakan CLI pada world asli atau world yang masih dibuka.**

Dari root checkout BlockMC:

```sh
D="$(mktemp -d)"
git clone https://github.com/Amulet-Team/leveldb-mcpe "$D/native"
git -C "$D/native" checkout 4846fc72c7eda860b1bcf6efc58920a9273da928
python3 tools/interop/build_reference.py "$D/native" "$D/build"
python3 tools/interop/fixture.py "$D/build/reference" "$D/authored"
```

Penulis pembanding merupakan fork C++ LevelDB independen dari pembaca Kotlin
BlockMC. Generator asli (bukan Minecraft atau world pengguna) membuat terrain
v9, Data3D, satu pemain dengan item stone tujuh unit, chest, digp/actor babi,
serta record yang tidak dikenal. Chunk (-3,-5) berisi kolom lebih tinggi di
koordinat lokal (3,7), Y=-52. Sel lainnya Y=-60. Nilai biome fixture: 4.
Warna pada layar bukan data fixture; nilai asli diperiksa langsung.

- `authored/world/db`: SSTable dengan kompresi raw-zlib dan delapan record
  yang di-*compact* oleh native LevelDB.
- `authored/expected`: key hex dan value mentah masing-masing; file `keys`
  hanya indeks input. `player-count-eight.nbt` adalah byte yang diharapkan
  setelah perubahan Count 7→8. Seluruh sibling dan record lain harus identik.
- `authored/latest/db`: database kedua. Setelah membuka salinan, native writer
  memperbarui pemain dan menghapus satu record pengujian. Native reader harus
  melihat tujuh record dengan precedence WAL/tombstone yang benar.
- Membandingkan hasil Kotlin: copy direktori DB dari generasi hasil **uji**
  ke direktori sementara. Buat direktori kosong `dump`; jalankan
  `"$D/build/reference" dump "$D/copied-db" "$D/dump"`. Bandingkan tiap
  nama key, jumlah key dan byte value dengan expected kecuali satu field yang
  sengaja disunting. Jangan membandingkan hash seluruh file SST/WAL: metadata
  fisik dapat berubah ketika DB dibuka, walaupun isi logis identik.

Source pembanding BSD-3-Clause, zlib lisensi zlib. Tidak menjual atau
mendistribusikan compiler, pustaka native, log sistem, database game, atau
binary Minecraft bersama app.

**Real sample opsional** (tidak disertakan): [Microsoft Sample Parkour World,
revision asal](https://github.com/microsoft/minecraft-samples/tree/eb166cbd5568db6f48d3d92f45f9842d55313469/parkour_sample_world)
dilisensikan MIT. [Walkthrough pembuat](https://learn.microsoft.com/en-us/minecraft/creator/documents/parkourworldwalkthrough).
Pilih `SampleParkourWorld.mcworld`, cocokkan ukuran dan SHA-256 dengan
manifest proyek, lalu ekstrak di direktori uji. Setelah kompilasi kelas
app, `CompareSnapshot.java` memverifikasi himpunan key dan **seluruh byte**
setiap value terhadap direktori `dump` dari native reader, kemudian membaca
seluruh tile dalam empat mode. Memerlukan JDK17, classpath kelas engine/NBT
Kotlin hasil kompilasi proyek dan kotlin-stdlib. Hanya jumlah agregat yang
dicetak; tidak ada username, isi inventori, atau payload world yang dicatat.
Ini world berbeda era; tidak bisa menggantikan uji buka/save di game 26.71.

Untuk validasi **nilai peta**, bukan sekadar jumlah tile: buat TSV melalui
`python3 tools/interop/historical_surface.py "$D/dump" > "$D/parkour.tsv"`.
Berikan path TSV sebagai argumen ketiga pada `CompareSnapshot`. Decoder
fixture Python terpisah membaca palette NBT dan word storage v9 dari dump
C++; per kolom bandingkan chunk + koordinat lokal, blok teratas, tinggi Y
dan biome Data2D saat ini. Decoder ini hanya untuk revision Parkour yang
dipin, bukan library pembaca world atau pembanding grafis Minecraft.
