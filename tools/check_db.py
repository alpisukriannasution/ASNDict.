#!/usr/bin/env python3
"""Periksa mutu database kamus; dipakai lokal dan di CI agar salah ketik tidak kembali.

Pemakaian:
    python3 tools/check_db.py [--db-gz app/src/main/assets/databases/data.db.gz] [--spell]

Pemeriksaan WAJIB (keluar dengan kode 1 bila gagal):
  1. Integritas SQLite (PRAGMA integrity_check).
  2. Tidak ada headword ganda (tanpa peduli huruf besar) di data_en_id maupun data_id_en.
  3. Setiap forms.base menunjuk ke headword data_en_id yang ada.
  4. Struktur entri rapi: tanpa koma ganda dan tanpa arti bernomor yang identik (clean_entries.py).
  5. Tidak ada salah ketik yang sudah terdaftar (tools/typo_fixes_headword.txt dan
     typo_fixes_text.txt) pada headword, tabel forms, frasa contoh EN, maupun data_id_en.

Pemeriksaan OPSIONAL --spell (hanya peringatan, tidak menggagalkan): headword huruf kecil yang
tidak dikenal kamus Hunspell en_US tetapi hanya berjarak satu huruf dari kata yang dikenal.
Daftar ini akan mengandung kata sah (ejaan Britania, kata serapan); tinjau lalu, bila memang salah
ketik, tambahkan ke typo_fixes_headword.txt dan jalankan tools/fix_typos.py.
Membutuhkan /usr/share/hunspell/en_US.{dic,aff} (paket hunspell-en-us).
"""
import argparse, collections, gzip, os, re, shutil, sqlite3, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from fix_typos import load_pairs, BS, BE  # noqa: E402
from clean_entries import clean  # noqa: E402

HUNSPELL = "/usr/share/hunspell/en_US"


def words(text):
    return re.findall(r"[a-z]+", text.lower())


def hunspell_words():
    """Ekspansi kamus Hunspell (satu lapis afiks) menjadi himpunan kata huruf kecil."""
    rules = collections.defaultdict(list)
    for line in open(HUNSPELL + ".aff", encoding="utf-8"):
        p = line.split()
        if len(p) >= 4 and p[0] in ("PFX", "SFX") and not (p[2] in ("Y", "N") and p[3].isdigit()):
            strip = "" if p[2] == "0" else p[2]
            add = "" if p[3].split("/")[0] == "0" else p[3].split("/")[0]
            cond = p[4] if len(p) > 4 else "."
            rx = re.compile(cond + "$" if p[0] == "SFX" else "^" + cond)
            rules[p[1]].append((p[0], strip, add, rx))
    out = set()
    for line in open(HUNSPELL + ".dic", encoding="utf-8", errors="ignore").read().splitlines()[1:]:
        w, _, fl = line.partition("/")
        w = w.strip()
        if not w:
            continue
        out.add(w.lower())
        for f in (fl.split() or [""])[0]:
            for typ, strip, add, rx in rules.get(f, []):
                if not rx.search(w):
                    continue
                if typ == "SFX":
                    if strip and not w.endswith(strip):
                        continue
                    out.add(((w[:len(w) - len(strip)] if strip else w) + add).lower())
                else:
                    out.add((add + (w[len(strip):] if strip else w)).lower())
    return out


def edits1(w):
    L = "abcdefghijklmnopqrstuvwxyz"
    sp = [(w[:i], w[i:]) for i in range(len(w) + 1)]
    return (set([a + b[1:] for a, b in sp if b] + [a + b[1] + b[0] + b[2:] for a, b in sp if len(b) > 1]
                + [a + x + b[1:] for a, b in sp if b for x in L] + [a + x + b for a, b in sp for x in L]) - {w})


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--db-gz", default=os.path.join(HERE, "..", "app/src/main/assets/databases/data.db.gz"))
    ap.add_argument("--spell", action="store_true", help="tampilkan juga kandidat salah ketik baru (peringatan)")
    a = ap.parse_args()

    tmp = tempfile.mkdtemp()
    db = os.path.join(tmp, "data.db")
    with gzip.open(a.db_gz, "rb") as fi, open(db, "wb") as fo:
        shutil.copyfileobj(fi, fo)
    con = sqlite3.connect(db)
    errors = []

    r = con.execute("PRAGMA integrity_check").fetchone()[0]
    if r != "ok":
        errors.append("integrity_check: " + r)

    for table in ("data_en_id", "data_id_en"):
        cnt = collections.Counter(w.lower() for (w,) in con.execute("SELECT word FROM %s" % table))
        for w, n in cnt.items():
            if n > 1:
                errors.append("%s: headword ganda '%s' (%d kali)" % (table, w, n))

    heads = {w.lower() for (w,) in con.execute("SELECT word FROM data_en_id")}
    for form, base in con.execute("SELECT form, base FROM forms"):
        if base.lower() not in heads:
            errors.append("forms: '%s' menunjuk ke kata dasar '%s' yang bukan headword" % (form, base))

    for table in ("data_en_id", "data_id_en"):
        for word, trans in con.execute("SELECT word, trans FROM %s" % table):
            if clean(trans) != trans:
                errors.append("%s: entri '%s' belum dirapikan (jalankan tools/clean_entries.py)" % (table, word))

    hw_pairs = load_pairs(os.path.join(HERE, "typo_fixes_headword.txt"))
    tx_pairs = {**load_pairs(os.path.join(HERE, "typo_fixes_text.txt")), **hw_pairs}
    for wrong, right in hw_pairs.items():
        if wrong in heads:
            errors.append("headword salah ketik masih ada: '%s' (seharusnya '%s')" % (wrong, right))
    for form, base in con.execute("SELECT form, base FROM forms"):
        for w, right in hw_pairs.items():
            fl = form.lower()
            if base.lower() == w or fl == w or (not right.startswith(w) and fl.startswith(w)):
                errors.append("forms masih memuat salah ketik '%s': %s -> %s" % (w, form, base))
                break
    for word, trans in con.execute("SELECT word, trans FROM data_en_id"):
        bold = " ".join(re.findall(BS + r"(.*?)" + BE, trans, flags=re.S))
        for t in set(words(bold)) & tx_pairs.keys():
            errors.append("contoh '%s' memuat salah ketik '%s' (seharusnya '%s')" % (word, t, tx_pairs[t]))
    for word, trans in con.execute("SELECT word, trans FROM data_id_en"):
        for t in set(words(trans)) & tx_pairs.keys():
            errors.append("terjemahan '%s' memuat salah ketik '%s' (seharusnya '%s')" % (word, t, tx_pairs[t]))

    n_en = con.execute("SELECT count(*) FROM data_en_id").fetchone()[0]
    n_id = con.execute("SELECT count(*) FROM data_id_en").fetchone()[0]
    n_fm = con.execute("SELECT count(*) FROM forms").fetchone()[0]
    print("entri: %d ENG->IND, %d IND->ENG, %d forms" % (n_en, n_id, n_fm))

    if a.spell:
        if not os.path.exists(HUNSPELL + ".dic"):
            print("--spell dilewati: %s.dic tidak ditemukan" % HUNSPELL)
        else:
            known = hunspell_words()
            sus = []
            for (w,) in con.execute("SELECT word FROM data_en_id"):
                if re.fullmatch(r"[a-z]{5,}", w) and w not in known:
                    fix = sorted(e for e in edits1(w) if e in known)
                    if fix:
                        sus.append((w, fix[:3]))
            print("PERINGATAN: %d headword tak dikenal Hunspell tetapi 1 huruf dari kata dikenal "
                  "(banyak yang sah: ejaan Britania, kata serapan):" % len(sus))
            for w, fix in sus:
                print("  %s -> %s" % (w, ", ".join(fix)))

    shutil.rmtree(tmp)
    if errors:
        print("GAGAL: %d masalah" % len(errors))
        for e in errors[:50]:
            print("  -", e)
        if len(errors) > 50:
            print("  ... dan %d lainnya" % (len(errors) - 50))
        sys.exit(1)
    print("OK: database lolos semua pemeriksaan wajib")


if __name__ == "__main__":
    main()
