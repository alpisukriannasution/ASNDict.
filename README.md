# ASN Dict.

Kamus Inggris–Indonesia dan Indonesia–Inggris luring untuk Android, bagian dari **ASN Suite**.

| | |
|---|---|
| Versi | 1.4 (Final), versionCode 5 |
| Pengembang | Alpi Sukrian Nasution, ASN Project |
| Application ID | `com.asnproject.asndict` |
| Android | minimum 8.0 (API 26); compileSdk dan targetSdk 34 |
| Berkas APK | `ASN Dict. v1.4.apk` |

ASN Dict. berjalan sepenuhnya di perangkat, tanpa izin dan tanpa koneksi internet. Hasil muncul seketika saat mengetik, dan setiap kata dapat diucapkan melalui mesin text-to-speech perangkat.

## Fitur

- Pencarian dua arah (ENG ↔ IND) dengan tombol tukar bahasa; pencarian awalan saat mengetik, mendukung beberapa kata.
- Urutan hasil: cocok persis, berawalan sama, lalu lainnya; yang lebih pendek lebih dulu. Maksimum 30 hasil; 200 pencarian terakhir disimpan di memori.
- Bentuk turunan (mis. *running*) ikut menampilkan entri kata dasarnya (ENG → IND).
- Pengucapan dengan mengetuk kata (Inggris AS atau Indonesia).
- Kolom pencarian langsung aktif dengan keyboard saat aplikasi dibuka.
- Antarmuka tema gelap tanpa efek ripple; umpan balik sentuh berupa animasi singkat yang lembut. Tata letak adaptif ponsel dan tablet.

## Arsitektur

Satu activity, Java, tanpa framework tambahan.

```
DictionaryActivity ──► Dictionary (singleton) ──► DbHelper ──► data.db (SQLite FTS3)
        │                     └─ SearchHelper (query dan urutan)
        └─► WordAdapter ◄── SearchResultListener
              ├─ ResultFormatter / CustomTypefaceSpan   teks tebal
              └─ SpeakerIconSpan                        ikon speaker
Speaker ──► TextToSpeech
```

- **`ui`**: `DictionaryActivity`, `WordAdapter`.
- **`data`**: `Dictionary` menjalankan pencarian pada satu thread latar dan membuang hasil basi dengan penghitung urutan; `SearchHelper` menyusun query FTS dan pengurutan; `DbHelper` menyalin database dari aset saat pertama dibuka (dibuka lebih awal di latar lewat `Dictionary.warmUp()`).
- **`util`**: `Speaker`, `ResultFormatter`, `CustomTypefaceSpan`, `SpeakerIconSpan`.

### Format database

`app/src/main/assets/databases/data.db.gz` (SQLite dikompres gzip):

- Tabel virtual FTS3 `data_en_id` dan `data_id_en`, masing-masing berkolom `word` dan `trans`.
- Tabel `forms` (`form`, `base`) yang memetakan bentuk turunan ke kata dasar.
- Dalam `trans`, contoh kalimat dan sub-entry diapit U+E000 dan U+E001 (dirender tebal).

## Build

Prasyarat: JDK 17 dan Android SDK Platform 34 (`ANDROID_HOME` atau `local.properties`). Pengucapan memerlukan mesin text-to-speech dan data suara bahasa terkait di perangkat.

```bash
./gradlew clean assembleDebug     # app/build/outputs/apk/debug/ASN Dict. v1.4.apk
./gradlew testDebugUnitTest       # uji unit SearchHelper
python3 tools/check_db.py         # pemeriksa mutu database
```

APK ditandatangani dengan debug keystore bawaan Android; tipe `release` memakai keystore yang sama tanpa minifikasi. Keystore rilis tidak disimpan di repositori.

Workflow CI (`Build Debug APK`) berjalan pada *push* dan pemicu manual: memeriksa database, menjalankan uji unit, membangun APK, lalu mengunggah artifact **ASN Dict. v1.4 (debug)**.

## Struktur proyek

```
.github/workflows/build.yml
app/src/main/assets/databases/   data.db.gz
app/src/main/java/com/asnproject/asndict/{ui,data,util}
app/src/main/res/
app/src/test/                    SearchHelperTest
design/                          sumber SVG ikon peluncur (tidak ikut build)
tools/                           skrip perawatan database (tidak ikut build)
```

## Perawatan database

| Skrip | Fungsi |
|---|---|
| `tools/check_db.py` | Memeriksa integritas SQLite, headword ganda, kata dasar yatim, struktur entri, dan salah ketik terdaftar. Opsi `--spell` menampilkan kandidat baru (perlu `hunspell-en-us`). |
| `tools/fix_typos.py` | Memperbaiki salah ketik dari `typo_fixes_headword.txt` dan `typo_fixes_text.txt`; entri ganda digabung tanpa menghilangkan arti. |
| `tools/clean_entries.py` | Merapikan koma ganda, arti bernomor yang identik, dan penanda contoh yang terpecah. |
| `tools/reorder_senses.py` | Menyusun urutan arti dari `tools/sense_priority_*.txt`. |

Semua skrip idempoten dan menulis kembali `data.db.gz`. Untuk salah ketik baru: tambahkan pasangan `salah benar` ke daftar, jalankan `fix_typos.py`, lalu `check_db.py`. Setelah mengubah database, naikkan `DB_VERSION` di `DbHelper` agar perangkat menyalin data terbaru.

## Teknologi

| Komponen | Versi |
|---|---|
| Java (source/target) | 8 |
| Android Gradle Plugin | 8.2.2 |
| Gradle (wrapper) | 8.5 |
| `androidx.appcompat:appcompat` | 1.6.1 |
| `com.readystatesoftware.sqliteasset:sqliteassethelper` | 2.0.1 |
| `junit:junit` (uji) | 4.13.2 |
| Font Manrope (Regular, SemiBold, Bold) | 4.505 |

## Lisensi

ASN Dict. dikembangkan sebagai *custom build* dari [Kamus-Inggris-Indonesia](https://github.com/abdularis/Kamus-Inggris-Indonesia) oleh abdularis. Karya baru (antarmuka, ikon, skrip, dokumentasi) © 2026 Alpi Sukrian Nasution, ASN Project; lisensi terbuka belum ditetapkan dan seluruh hak dicadangkan. Rincian atribusi dan lisensi komponen pihak ketiga ada di [LICENSES.md](LICENSES.md).
