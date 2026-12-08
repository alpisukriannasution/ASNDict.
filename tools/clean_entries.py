#!/usr/bin/env python3
"""Rapikan struktur entri database kamus (idempoten).

Pemakaian:
    python3 tools/clean_entries.py [--db-gz app/src/main/assets/databases/data.db.gz] [--dry-run] [-v]

Perbaikan yang diterapkan pada kolom `trans` kedua tabel:
  1. Koma ganda (",,") menjadi satu koma.
  2. Penanda contoh yang terpecah pada sejumlah entri (MANUAL) dipulihkan.
  3. Arti bernomor yang identik dengan arti sebelumnya dibuang, lalu penomoran disusun ulang.
     Arti dengan keterangan dalam kurung dibiarkan karena maknanya dapat berbeda. Entri yang
     memiliki arti bernomor setelah sub-entry (U+E000..U+E001) tidak disentuh agar penomoran
     tidak rusak. Bila tersisa satu arti, nomor "1" dihapus.
"""
import argparse, gzip, os, re, shutil, sqlite3, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import senses as S  # noqa: E402

BS = "\ue000"
_MARK = re.compile(r"(?<=[.;)\]\ue001]) \d+ (?=\S)")


# Entri ENG -> IND yang penanda contohnya terpecah pada data asal. « » mewakili U+E000 / U+E001.
MANUAL = {
    "admixture": "1 campuran. «an admixture of oil and water» campuran minyak dan air. 2 adonan.",
    "adultery": "1 zina(h), perzina(h). 2 perselingkuhan. «to commit adultery» berzina, menggendaki, bermukah.",
    "Anglo-Saxon": "Anglo-Saxon. a) bahasa Inggris kuno. b) seorang turunan Inggris, Anglo-Saxon.",
    "apogee": "1 titik terjauh dari bumi dalam peredaran suatu satelit. 2 puncak. «The Majapahit Era reached its apogee at the time of Gajah Mada» Zaman Mojopahit mencapai puncaknya pada waktu Gajah Mada.",
    "azure": "biru (langit). «an azure sky» langit biru.",
    "belong": "mestinya. «to belong» 1 termasuk. 2 kepunyaanmu. «belongings» harta milik, barang-barang. «personal belongings» barang-barang pribadi.",
    "century": "1 abad. 2 kurun. «the 20th century» abad ke-20.",
    "confidence": "kepercayaan. «in (strict) confidence» sangat rahasia, dengan rahasia, di bawah empat mata. «confidence game» penipuan oleh seorang. «confidence man» penipu yang membujuk korbannya supaya menaruh kepercayaan padanya.",
    "cumulative": "1 kumulatif. 2 bertimbun, bertumpuk. «The effect of overwork can be dangerous» Akibat yang bertimbun dari terlalu banyak bekerja dapat membahayakan.",
    "current": "1 arus. 2 (zaman) sekarang, mutakhir. a) alat/neraca pengukur arus listrik. b) jumlah uang yang ada di bank sekarang. 2 (sekarang) ini. «the bill for the current month» rekening untuk bulan ini. 3 sedang beredar.",
    "emergency": "keadaan darurat. «in (case of) an emergency» dalam keadaan darurat. «emergency room» tempat memberi pertolongan pertama, kamar darurat (di rumah sakit).",
    "exacerbate": "membuat lebih buruk. «The medicine only exacerbated the pain» Obat itu hanya menambah rasa sakitnya saja.",
    "fashion": "1 cara, kebiasaan, basa-basi. 2 mode. 3 menciptakan/membuat. 4 fesyen. «fashion-conscious» memperhatikan mode. «fashion designer» pencipta mode. «fashion plate» a) gambar pola pakaian menurut mode terakhir. b) orang yang mengikuti mode terbaru.",
    "flapper": "seorang gadis modern zaman 1920-an.",
    "fortyish": "sekitar 40-an tahun.",
    "grass": "1 rumput. a) menghalaukan ternak ke padang rumput. b) mempensiunkan, memberhentikan. 2 marijuana, ganja. «grass widow» janda, seorang wanita yang sudah diceraikan. «grass widower» seorang lelaki yang sudah bercerai, duda.",
    "grimace": "geringsing (muka). «to (make a) grimace» meringis, menyeringai.",
    "liverwurst": "sosis yang mengandung cincangan hati.",
    "paramount": "yang tertinggi, yang terpenting. «of paramount importance» yang terpenting, yang pokok sekali.",
    "pose": "1 sikap (badan). 2 sikap, perlaga(k)-laga(k). 3 bersikap (badan), berpose. 4 asana, pose. 5 mengajukan (a question). 6 merupakan.",
    "reaper": "1 mesin pemungut/penuai. 2 pembabat. «The (Grim) Reaper» Malaikat maut.",
    "respectful": "hormat. «to be respectful towards» hormat kepada, menghormati. «respectfully» dengan hormat.",
    "rickshaw": "becak, angkong, langca, langcia, langc(i).",
}


def key(sense):
    s = re.sub(r"\s+", " ", re.sub(r"\W+", " ", sense.lower())).strip()
    return s


def dedupe_senses(trans):
    main, tail = S.split_main(trans)
    if tail and _MARK.search(tail):
        return trans
    ss = S.parse_senses(main)
    if not ss:
        return trans
    seen, kept = set(), []
    for s in ss:
        k = key(s)
        if k and k in seen and "(" not in s:
            continue
        seen.add(k)
        kept.append(s)
    if len(kept) == len(ss):
        return trans
    trailing = main[len(main.rstrip()):]
    new_main = kept[0] if len(kept) == 1 else S.join_senses(kept)
    return new_main + trailing + tail


def clean(trans):
    t = re.sub(r",\s*,", ",", trans)
    return dedupe_senses(t)


def process(con, table, verbose):
    n = 0
    manual = {w: t.replace("«", BS).replace("»", "\ue001") for w, t in MANUAL.items()} if table == "data_en_id" else {}
    for docid, word, trans in con.execute("SELECT docid, word, trans FROM %s" % table).fetchall():
        new = manual.get(word) or clean(trans)
        if new != trans:
            con.execute("UPDATE %s SET trans=? WHERE docid=?" % table, (new, docid))
            n += 1
            if verbose:
                print("%s\n  - %s\n  + %s" % (word, trans[:160].replace(BS, "«"), new[:160].replace(BS, "«")))
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--db-gz", default=os.path.join(HERE, "..", "app/src/main/assets/databases/data.db.gz"))
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("-v", "--verbose", action="store_true")
    a = ap.parse_args()

    tmp = tempfile.mkdtemp()
    db = os.path.join(tmp, "data.db")
    with gzip.open(a.db_gz, "rb") as fi, open(db, "wb") as fo:
        shutil.copyfileobj(fi, fo)
    con = sqlite3.connect(db)
    for table in ("data_en_id", "data_id_en"):
        print("%s: %d entri dirapikan" % (table, process(con, table, a.verbose)))
    con.commit()
    con.execute("INSERT INTO data_en_id(data_en_id) VALUES('optimize')")
    con.execute("INSERT INTO data_id_en(data_id_en) VALUES('optimize')")
    con.commit()
    con.execute("VACUUM")
    con.close()
    if not a.dry_run:
        with open(db, "rb") as fi, open(a.db_gz, "wb") as raw:
            with gzip.GzipFile(filename="data.db", mode="wb", fileobj=raw, compresslevel=9, mtime=0) as fo:
                shutil.copyfileobj(fi, fo)
        print("ditulis:", os.path.abspath(a.db_gz))
    shutil.rmtree(tmp)


if __name__ == "__main__":
    main()
