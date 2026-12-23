#!/usr/bin/env python3
"""Susun ulang urutan arti pada database kamus berdasarkan daftar prioritas.

Pemakaian:
    python3 tools/reorder_senses.py [--db-gz app/src/main/assets/databases/data.db.gz] [--dry-run]

Membaca tools/sense_priority_en_id.txt dan tools/sense_priority_id_en.txt, memindahkan arti
yang paling umum ke posisi pertama, menomori ulang, lalu menulis kembali data.db.gz.
Hanya kolom `trans` entri yang tercantum dalam daftar yang berubah; bagian sub-entry
(bertanda U+E000..U+E001) dan teks setelah arti terakhir tidak disentuh.
"""
import argparse, gzip, os, re, shutil, sqlite3, sys, tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import senses as S  # noqa: E402


def load_priority(path):
    out = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            word, _, kws = line.partition(":")
            out[word.strip()] = [k.strip().lower() for k in kws.split("|") if k.strip()]
    return out


def glosses(sense):
    s = re.sub(r"\([^)]*\)", " ", sense)
    s = re.sub(r"\s+", " ", s)
    out = []
    for g in re.split(r"[,;]", s):
        g = g.strip(" .").lower()
        if g:
            out.append(g)
    return out


def match_tier(gl, kw):
    """0 = gloss persis sama, 1 = berawalan kunci (diikuti bukan huruf), None = tidak cocok."""
    best = None
    for g in gl:
        if g == kw:
            return 0
        if g.startswith(kw) and not g[len(kw)].isalpha():
            best = 1
    return best


def split_last(sense):
    """Pisahkan arti terakhir dari teks sesudahnya (mis. sub-entry tak bertanda)."""
    depth = 0
    for i, ch in enumerate(sense):
        if ch == "(":
            depth += 1
        elif ch == ")":
            depth = max(0, depth - 1)
        elif ch == "." and depth == 0 and i + 1 < len(sense) and sense[i + 1] == " ":
            m = re.search(r"([A-Za-z]+)$", sense[:i])
            if m and len(m.group(1)) >= 4:
                return sense[: i + 1], sense[i + 2:]
    return sense, ""


def reorder(trans, keywords, report):
    main, rest = S.split_main(trans)
    ss = S.parse_senses(main)
    if not ss:
        report.append("tidak berformat arti bernomor")
        return trans
    trailing_ws = main[len(main.rstrip()):]
    last, tail = split_last(ss[-1])
    ss[-1] = last

    # buang arti yang sama persis (set gloss identik dan tanpa keterangan kurung)
    seen, kept = set(), []
    for s in ss:
        key = frozenset(glosses(s))
        if key and key in seen and "(" not in s:
            continue
        seen.add(key)
        kept.append(s)

    gl = [glosses(s) for s in kept]
    placed, order = set(), []
    for kw in keywords:
        hit = any(match_tier(g, kw) is not None for g in gl)
        for tier in (0, 1):
            for i, g in enumerate(gl):
                if i not in placed and match_tier(g, kw) == tier:
                    placed.add(i)
                    order.append(i)
        if not hit:
            report.append("kunci tidak cocok: " + kw)
    order += [i for i in range(len(kept)) if i not in placed]
    new_main = S.join_senses([kept[i] for i in order])
    if tail:
        new_main += " " + tail
    return new_main + trailing_ws + rest


def process(con, table, priority, verbose):
    changed = 0
    problems = []
    for word, kws in priority.items():
        rows = con.execute("SELECT docid, trans FROM %s WHERE word = ?" % table, (word,)).fetchall()
        if not rows:
            problems.append("%s: entri tidak ditemukan" % word)
            continue
        for docid, trans in rows:
            report = []
            new = reorder(trans, kws, report)
            problems += ["%s: %s" % (word, r) for r in report]
            if new != trans:
                con.execute("UPDATE %s SET trans = ? WHERE docid = ?" % table, (new, docid))
                changed += 1
                if verbose:
                    print("%s\n  - %s\n  + %s" % (word, trans[:150], new[:150]))
    return changed, problems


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
    total = 0
    for table, fn in (("data_en_id", "sense_priority_en_id.txt"), ("data_id_en", "sense_priority_id_en.txt")):
        n, problems = process(con, table, load_priority(os.path.join(HERE, fn)), a.verbose)
        total += n
        print("%s: %d entri diubah" % (table, n))
        for p in problems:
            print("  PERINGATAN", p)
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
