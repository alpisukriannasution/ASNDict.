#!/usr/bin/env python3
"""Perbaiki salah ketik pada database kamus berdasarkan daftar koreksi.

Pemakaian:
    python3 tools/fix_typos.py [--db-gz app/src/main/assets/databases/data.db.gz] [--dry-run] [-v]

Membaca tools/typo_fixes_headword.txt dan tools/typo_fixes_text.txt, lalu:

1. HEADWORD (data_en_id.word). Untuk tiap pasangan "salah benar":
   - jika belum ada entri "benar": headword diganti nama;
   - jika sudah ada entri "benar" (duplikat): kedua entri digabung tanpa kehilangan arti
     (lihat merge_entries) dan entri salah dihapus, sehingga tidak ada headword ganda.
   Tabel `forms` ikut disesuaikan (bentuk turunan dan kata dasar).
2. TEKS. Salah ketik pada frasa contoh bahasa Inggris (bagian bertanda U+E000..U+E001) di
   data_en_id.trans dan pada seluruh data_id_en.trans diganti per kata utuh.

Skrip ini idempoten: dijalankan lagi pada database yang sudah diperbaiki tidak mengubah apa pun.
Hanya teks yang cocok dengan daftar yang disentuh; arti Indonesia tidak diubah selain pada
penggabungan entri duplikat.
"""
import argparse, gzip, os, re, shutil, sqlite3, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import senses as S  # noqa: E402

BS, BE = "\ue000", "\ue001"


def load_pairs(path):
    out = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            wrong, right = line.split()
            out[wrong.lower()] = right.lower()
    return out


def sub_word(text, wrong, right):
    """Ganti `wrong` sebagai kata utuh (tanpa peduli huruf besar), pertahankan kapitalisasi."""
    def repl(m):
        s = m.group(0)
        if s.isupper() and len(s) > 1:
            return right.upper()
        if s[0].isupper():
            return right[0].upper() + right[1:]
        return right
    return re.sub(r"(?<![A-Za-z])" + re.escape(wrong) + r"(?![A-Za-z])", repl, text, flags=re.I)


def fix_text(text, pairs, only_bold):
    """Terapkan semua pasangan pada `text`; bila only_bold, hanya di dalam U+E000..U+E001."""
    def apply(s):
        for w, r in pairs.items():
            if w in s.lower():
                s = sub_word(s, w, r)
        return s
    if not only_bold:
        return apply(text)
    return re.sub(BS + r"(.*?)" + BE, lambda m: BS + apply(m.group(1)) + BE, text, flags=re.S)


def tokens(text):
    return set(re.findall(r"[a-z]+", re.sub(BS + r".*?" + BE, " ", text.lower())))


_NUM = r"(?<=[.;)\]" + BE + r"]) %d (?=\S)"


def normalize_numbering(t):
    """Perbaiki cacat penomoran data asal: "1." di awal, atau "1 " yang hilang sebelum " 2 "."""
    t = t.strip()
    t = re.sub(r"^1\. ", "1 ", t)
    if not t.startswith("1 ") and re.search(_NUM % 2, t):
        t = "1 " + t
    return t


def split_numbered(t):
    """Kembalikan daftar arti bernomor berurutan 1..n (tiap arti memuat contohnya), atau None."""
    if not t.startswith("1 "):
        return None
    starts, pos, n = [0], 0, 1
    while True:
        m = re.compile(_NUM % (n + 1)).search(t, pos + 2)
        if not m:
            break
        starts.append(m.start() + 1)
        pos = m.start() + 1
        n += 1
    if n < 2:
        return None
    segs = [t[a:b].strip() for a, b in zip(starts, starts[1:] + [len(t)])]
    return [re.sub(r"^\d+ ", "", s) for s in segs]


def split_glosses(s):
    return [g.strip() for g in re.split(r",\s+", s.strip().rstrip(".").strip()) if g.strip()]


def first_sentence_end(t):
    depth = 0
    for i, ch in enumerate(t):
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth = max(0, depth - 1)
        elif ch == BS:
            return None
        elif ch == "." and depth == 0 and t[i + 1:i + 2] == " ":
            return i
    return None


def add_glosses_to_first_sense(t, glosses):
    """Sisipkan sinonim tambahan pada arti pertama entri bernomor `t` ("1 ...")."""
    i = first_sentence_end(t)
    if i is None:
        i = len(t.rstrip(". "))
    return t[:i] + ", " + ", ".join(glosses) + t[i:]


def merge_entries(c_trans, t_trans):
    """Gabungkan terjemahan entri benar (C) dan entri salah-ketik (T) tanpa kehilangan arti.

    - bila seluruh kata T sudah ada di C, hasilnya C; bila seluruh kata C ada di T, hasilnya T;
    - sinonim (gloss) yang belum ada ditambahkan, bukan diulang;
    - arti yang berbeda dipisah sebagai arti bernomor; contoh (U+E000..U+E001) tetap menempel
      pada artinya.
    """
    c, t = normalize_numbering(c_trans), normalize_numbering(t_trans)
    tc, tt = tokens(c), tokens(t)
    if tt <= tc:
        return c
    if tc <= tt:
        return t
    cn, tn = split_numbered(c), split_numbered(t)
    c_ex, t_ex = BS in c, BS in t

    def extra_glosses(src, target_tokens, target_text):
        have = {g.lower() for g in split_glosses(target_text)}
        return [g for g in split_glosses(src)
                if g.lower() not in have and not set(re.findall(r"[a-z]+", g.lower())) <= target_tokens]

    if not cn and not tn:
        if not c_ex:                       # sinonim: C + gloss baru dari T, contoh T tetap
            t_main, t_rest = S.split_main(t)
            extra = extra_glosses(t_main, tc, c)
            main = ", ".join(split_glosses(c) + extra) + "."
            return (main + (" " + t_rest if t_rest else "")).strip()
        return "1 " + c + " 2 " + t        # arti berbeda
    if cn and tn:                          # tambahkan arti T yang belum termuat
        extras = [s for s in tn if not tokens(s) <= tc]
        out = c
        for k, s in enumerate(extras, len(cn) + 1):
            out += " %d %s" % (k, s)
        return out
    if cn:                                 # C bernomor, T tidak
        if not t_ex:
            extra = extra_glosses(t, tc, cn[0])
            return add_glosses_to_first_sense(c, extra) if extra else c
        return c + " %d %s" % (len(cn) + 1, t)
    # T bernomor, C tidak: arti C (sudah dikurasi) tampil pertama, arti T dinomori ulang di belakangnya
    extras = [x for x in tn if not tokens(x) <= tc]
    out = "1 " + c
    for k, x in enumerate(extras, 2):
        out += " %d %s" % (k, x)
    return out


def fix_forms(con, wrong, right):
    """Sesuaikan tabel forms (form -> base) dengan koreksi `wrong` -> `right`.

    - base yang sama dengan `wrong` dipindah ke `right`;
    - form yang persis `wrong` menjadi `right`;
    - form berawalan `wrong` ikut diganti HANYA bila `wrong` bukan awalan dari `right`
      (salah ketik pengganti huruf). Untuk salah ketik berupa potongan kata (mis. entrus ->
      entrust) bentuk turunan dibiarkan, sebab "entrusted" adalah kata sah.
    """
    truncated = right.startswith(wrong)
    cond = "lower(base)=? OR lower(form)=?"
    args = [wrong, wrong]
    if not truncated:
        cond += " OR lower(form) LIKE ?"
        args.append(wrong + "%")
    for rid, form, base in con.execute("SELECT rowid, form, base FROM forms WHERE " + cond, args).fetchall():
        fl = form.lower()
        if fl == wrong:
            nform = right
        elif not truncated and fl.startswith(wrong):
            nform = right + form[len(wrong):]
        else:
            nform = form
        nbase = right if base.lower() == wrong else base
        if (nform, nbase) == (form, base):
            continue
        dup = con.execute("SELECT 1 FROM forms WHERE form=? AND base=? AND rowid<>?", (nform, nbase, rid)).fetchone()
        if dup or nform == nbase:
            con.execute("DELETE FROM forms WHERE rowid=?", (rid,))
        else:
            con.execute("UPDATE forms SET form=?, base=? WHERE rowid=?", (nform, nbase, rid))


def fix_headwords(con, pairs, text_pairs, verbose):
    renamed = merged = dropped = 0
    for wrong, right in pairs.items():
        t = con.execute("SELECT docid, word, trans FROM data_en_id WHERE lower(word)=?", (wrong,)).fetchone()
        if not t:
            continue
        tid, _, ttrans = t
        ttrans = fix_text(ttrans, {wrong: right, **text_pairs}, only_bold=False)
        c = con.execute("SELECT docid, trans FROM data_en_id WHERE lower(word)=? AND docid<>?", (right, tid)).fetchone()
        if not c:
            con.execute("UPDATE data_en_id SET word=?, trans=? WHERE docid=?", (right, ttrans, tid))
            renamed += 1
            if verbose:
                print("ganti nama: %s -> %s" % (wrong, right))
        else:
            cid, ctrans = c
            new = merge_entries(ctrans, ttrans)
            if new != ctrans:
                con.execute("UPDATE data_en_id SET trans=? WHERE docid=?", (new, cid))
                merged += 1
                if verbose:
                    print("gabung   : %s -> %s\n    %s" % (wrong, right, new[:140].replace(BS, "«").replace(BE, "»")))
            else:
                dropped += 1
                if verbose:
                    print("duplikat : %s sama/termuat di %s (dihapus)" % (wrong, right))
            con.execute("DELETE FROM data_en_id WHERE docid=?", (tid,))
        fix_forms(con, wrong, right)
    return renamed, merged, dropped


def fix_texts(con, pairs, verbose):
    n = 0
    for table, only_bold in (("data_en_id", True), ("data_id_en", False)):
        for docid, trans in con.execute("SELECT docid, trans FROM %s" % table).fetchall():
            new = fix_text(trans, pairs, only_bold)
            if new != trans:
                con.execute("UPDATE %s SET trans=? WHERE docid=?" % table, (new, docid))
                n += 1
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--db-gz", default=os.path.join(HERE, "..", "app/src/main/assets/databases/data.db.gz"))
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("-v", "--verbose", action="store_true")
    a = ap.parse_args()

    hw = load_pairs(os.path.join(HERE, "typo_fixes_headword.txt"))
    tx = load_pairs(os.path.join(HERE, "typo_fixes_text.txt"))
    tx_all = {**tx, **hw}

    tmp = tempfile.mkdtemp()
    db = os.path.join(tmp, "data.db")
    with gzip.open(a.db_gz, "rb") as fi, open(db, "wb") as fo:
        shutil.copyfileobj(fi, fo)
    con = sqlite3.connect(db)
    renamed, merged, dropped = fix_headwords(con, hw, tx, a.verbose)
    n_text = fix_texts(con, tx_all, a.verbose)
    con.commit()
    print("headword: %d diganti nama, %d digabung ke entri yang sudah ada, %d duplikat dihapus"
          % (renamed, merged, dropped))
    print("teks    : %d entri diperbaiki" % n_text)
    for t in ("data_en_id", "data_id_en", "forms"):
        print("%s: %d baris" % (t, con.execute("SELECT count(*) FROM %s" % t).fetchone()[0]))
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
