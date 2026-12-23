"""Utilitas parsing 'sense' bernomor pada kolom trans kamus (dipakai oleh reorder_senses.py)."""
import re

BS, BE = "", ""


def split_main(trans):
    """Pisahkan bagian utama (sebelum sub-entry bertanda BS) dari sisa teks."""
    i = trans.find(BS)
    # sub-entry tanpa penanda (mis. 'casing selubung.') tidak dikenali; hanya ambil
    # bagian bernomor yang berurutan dari awal.
    return (trans, "") if i < 0 else (trans[:i], trans[i:])


def parse_senses(main):
    """Kembalikan (senses, tail) bila `main` berformat '1 a. 2 b. 3 c.'; selain itu None.

    Nomor harus berurutan 1..n. Teks setelah sense terakhir yang bukan bagian
    sense (mis. sub-entri tak bertanda atau contoh kalimat) tidak dipindahkan:
    ia ikut sense terakhir kecuali dipisah oleh pola tertentu di pemanggil.
    """
    if not main.startswith("1 "):
        return None
    senses, pos, n = [], 0, 1
    starts = [0]
    while True:
        m = re.compile(r"(?<=[.;)\]]) %d (?=\S)" % (n + 1)).search(main, pos + 2)
        if not m:
            break
        starts.append(m.start() + 1)
        pos = m.start() + 1
        n += 1
    if n < 2:
        return None
    for a, b in zip(starts, starts[1:] + [len(main)]):
        seg = main[a:b].strip()
        seg = re.sub(r"^\d+ ", "", seg)
        senses.append(seg)
    return senses


def join_senses(senses):
    return " ".join("%d %s" % (i + 1, s) for i, s in enumerate(senses))
