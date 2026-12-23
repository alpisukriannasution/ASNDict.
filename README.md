<div align="center">

<img src="design/ic_launcher_512.png" alt="Ikon ASN Dict." width="120" height="120">

# ASN Dict.

**Kamus Inggris–Indonesia dan Indonesia–Inggris luring untuk Android, bagian dari ASN Suite.**
Hasil muncul seketika saat mengetik, tanpa izin dan tanpa koneksi internet.

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Bahasa](https://img.shields.io/badge/bahasa-Java-ED8B00?logo=openjdk&logoColor=white)
![Min SDK](https://img.shields.io/badge/min%20SDK-API%2026%2B-3A3A40)
![Versi](https://img.shields.io/badge/versi-1.5.1%20Final-3A3A40)
![Lisensi](https://img.shields.io/badge/lisensi-hak%20cipta%20dicadangkan-lightgrey)

</div>

---

## Tentang Aplikasi

ASN Dict. adalah kamus dua arah yang seluruh datanya tersimpan di perangkat. Pencarian berjalan seketika, setiap kata dapat diucapkan melalui mesin text-to-speech perangkat, dan aplikasi tidak meminta izin apa pun. Cocok untuk pelajar, penerjemah, dan siapa pun yang butuh kamus cepat tanpa sinyal.

Aplikasi ini dikembangkan oleh Alpi Sukrian Nasution (ASN Project) sebagai *custom build* dari [Kamus-Inggris-Indonesia](https://github.com/abdularis/Kamus-Inggris-Indonesia) karya abdularis. Rincian atribusi ada di [LICENSES.md](LICENSES.md).

## Fitur Utama

- 🔎 **Pencarian dua arah**: ENG ↔ IND dengan tombol tukar bahasa; pencarian awalan saat mengetik, mendukung beberapa kata.
- ⚡ **Hasil terurut**: cocok persis, berawalan sama, lalu lainnya; yang lebih pendek lebih dulu. Maksimum 30 hasil, dan 200 pencarian terakhir disimpan di memori.
- 🌱 **Bentuk turunan**: kata seperti *running* ikut menampilkan entri kata dasarnya (ENG → IND).
- 🔊 **Pengucapan**: ketuk kata untuk mendengarnya (Inggris AS atau Indonesia).
- ⌨️ **Siap mengetik**: kolom pencarian langsung aktif dengan keyboard saat aplikasi dibuka.
- 🌑 **Tema gelap**: satu tampilan gelap dengan palet netral.
- 🎞️ **Gerak lembut**: *masked reveal* saat dibuka dan efek pudar ringan; nonaktif bila animasi perangkat dimatikan.
- 📱 **Adaptif**: tata letak menyesuaikan ponsel dan tablet.

## Tech Stack & Arsitektur

| Kategori | Teknologi |
|---|---|
| Bahasa | Java 8 (source/target) |
| UI | XML View, AppCompat (gelap), font Poppins (400 dan 600) |
| Arsitektur | Satu activity, tanpa framework tambahan |
| Database | SQLite FTS3 melalui SQLiteAssetHelper 2.0.1 |
| Asynchronous | Satu thread latar untuk pencarian; hasil basi dibuang dengan penghitung urutan |
| Build | Android Gradle Plugin 8.2.2, Gradle 8.5 |
| Uji | JUnit 4.13.2 |

```
DictionaryActivity ──► Dictionary (singleton) ──► DbHelper ──► data.db (SQLite FTS3)
        │                     └─ SearchHelper (query dan urutan)
        └─► WordAdapter ◄── SearchResultListener
              ├─ ResultFormatter / CustomTypefaceSpan   teks tebal
              └─ SpeakerIconSpan                        ikon speaker
Speaker ──► TextToSpeech
Motion  ──► efek pudar dan masked reveal
```

- **`ui`**: `DictionaryActivity`, `WordAdapter`.
- **`data`**: `Dictionary` menjalankan pencarian di thread latar; `SearchHelper` menyusun query FTS dan pengurutan; `DbHelper` menyalin database dari aset saat pertama dibuka (dibuka lebih awal di latar lewat `Dictionary.warmUp()`).
- **`util`**: `Speaker`, `ResultFormatter`, `CustomTypefaceSpan`, `SpeakerIconSpan`, `Motion`.

## Memulai

**Prasyarat**

- Android Studio terbaru yang mendukung Android Gradle Plugin 8.2.2
- JDK 17
- Android SDK Platform 34 (`ANDROID_HOME` atau `local.properties`)
- Untuk pengucapan: mesin text-to-speech dan data suara bahasa terkait di perangkat

**Menjalankan proyek**

1. Buka folder proyek di Android Studio dan tunggu sinkronisasi Gradle selesai. Aplikasi tidak memerlukan API key.
2. Pilih perangkat atau emulator, lalu jalankan **Run**.

Atau lewat terminal:

```bash
./gradlew clean assembleDebug     # app/build/outputs/apk/debug/ASN Dict. v1.5.1.apk
./gradlew testDebugUnitTest       # uji unit SearchHelper
python3 tools/check_db.py         # pemeriksa mutu database
```

| | |
|---|---|
| Application ID | `com.asnproject.asndict` |
| Versi | 1.5.1 Final (versionCode 7) |
| Min SDK / Target SDK | API 26 (Android 8.0) / API 34 |

APK ditandatangani dengan debug keystore bawaan Android; tipe `release` memakai keystore yang sama dengan minifikasi R8 dan penyusutan resource. Keystore rilis tidak disimpan di repositori. Workflow CI (`Build Debug APK`) berjalan pada *push* dan pemicu manual: memeriksa database, menjalankan uji unit, membangun APK, lalu mengunggah artifact.

## Struktur Proyek

<details>
<summary>Lihat Struktur Proyek</summary>

```
.github/workflows/build.yml
app/src/main/assets/databases/   data.db.gz
app/src/main/java/com/asnproject/asndict/{ui,data,util}
app/src/main/res/                layout, drawable, font, mipmap, values (tema gelap)
app/src/test/                    SearchHelperTest
design/                          ikon peluncur 512 px (tidak ikut build)
tools/                           skrip perawatan database (tidak ikut build)
```

</details>

## Perawatan Database

<details>
<summary>Lihat format dan skrip perawatan</summary>

`app/src/main/assets/databases/data.db.gz` adalah SQLite terkompres gzip:

- Tabel virtual FTS3 `data_en_id` dan `data_id_en`, masing-masing berkolom `word` dan `trans`.
- Tabel `forms` (`form`, `base`) yang memetakan bentuk turunan ke kata dasar.
- Dalam `trans`, contoh kalimat dan sub-entry diapit U+E000 dan U+E001 (dirender tebal).

| Skrip | Fungsi |
|---|---|
| `tools/check_db.py` | Memeriksa integritas SQLite, headword ganda, kata dasar yatim, struktur entri, dan salah ketik terdaftar. Opsi `--spell` menampilkan kandidat baru (perlu `hunspell-en-us`). |
| `tools/fix_typos.py` | Memperbaiki salah ketik dari `typo_fixes_headword.txt` dan `typo_fixes_text.txt`; entri ganda digabung tanpa menghilangkan arti. |
| `tools/clean_entries.py` | Merapikan koma ganda, arti bernomor yang identik, dan penanda contoh yang terpecah. |
| `tools/reorder_senses.py` | Menyusun urutan arti dari `tools/sense_priority_*.txt`. |

Semua skrip idempoten dan menulis kembali `data.db.gz`. Untuk salah ketik baru: tambahkan pasangan `salah benar` ke daftar, jalankan `fix_typos.py`, lalu `check_db.py`. Setelah mengubah database, naikkan `DB_VERSION` di `DbHelper` agar perangkat menyalin data terbaru.

</details>

## Lisensi

© 2026 Alpi Sukrian Nasution, ASN Project. Lisensi terbuka belum ditetapkan dan seluruh hak dicadangkan. Atribusi dan lisensi komponen pihak ketiga (AndroidX, SQLiteAssetHelper, font Poppins, dan lainnya) ada di [LICENSES.md](LICENSES.md).
