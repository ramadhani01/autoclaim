#!/usr/bin/env python3
"""Memeriksa pin auto scroll Chat Global di Pins.java terhadap base.apk Donghive (tanpa menjalankan aplikasi).

Pakai:  python3 tools/verify_scroll_pins.py path/ke/base.apk
Butuh:  Python 3 saja (dexlib.py ada di folder ini). Keluar kode 0 bila semua cocok, 1 bila ada yang gagal.
Yang diperiksa: kelas/metode ada dengan tanda tangan yang benar, d91.q memanggil d91.y, lambda isi pil memuat teks
"Pesan baru", dan callback klik pil memuat jalur launch + reset penghitung. Yang TIDAK diperiksa: perilaku saat dijalankan
(termasuk apakah klik pil benar-benar menggulir daftar).
"""
import hashlib, os, re, sys, zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from dexlib import Dex  # noqa: E402

PINS = os.path.join(HERE, '..', 'app', 'src', 'main', 'java', 'dev', 'wrench', 'donghiveclaim', 'Pins.java')
EXPECTED_SHA256 = '114992cd64008d4358b1e9a2f43a5f771a93145993f71efb3c78c6b9494c1d36'

def read_pins():
    src = open(PINS, encoding='utf-8').read()
    return dict(re.findall(r'static final String (\w+)\s*=\s*"([^"]*)";', src))

fails = 0
def check(ok, msg):
    global fails
    print(('  ok   ' if ok else '  GAGAL ') + msg)
    if not ok: fails += 1

def main(apk):
    P = read_pins()
    sha = hashlib.sha256(open(apk, 'rb').read()).hexdigest()
    check(sha == EXPECTED_SHA256, f'sha256 base.apk = {sha}' + ('' if sha == EXPECTED_SHA256 else f' (pin dibuat untuk {EXPECTED_SHA256})'))
    z = zipfile.ZipFile(apk)
    dexes = [Dex(z.read(n), n) for n in sorted(x for x in z.namelist() if re.fullmatch(r'classes\d*\.dex', x))]

    def cls(name):
        for d in dexes:
            ci = d.class_index('L%s;' % name)
            if ci is not None: return d, ci
        return None, None

    def methods(name, mname):
        d, ci = cls(name)
        if d is None: return []
        out = []
        cd = d.class_data(ci)
        for key in ('dm', 'vm'):
            for idx, fl, co in cd[key]:
                c, p, n = d.methods[idx]
                if d.string(n) == mname: out.append((d.proto_sig(p), fl, co, d))
        return out

    def texts(co, d):
        return [t for _, _, _, t in d.disasm(co)]

    print('Kelas')
    for key in ('SCROLL_SCREEN', 'SCROLL_SCREEN_VM', 'MODIFIER', 'AIRDROP_COMPOSER', 'AIRDROP_CLICK'):
        d, _ = cls(P[key]); check(d is not None, f'{key} = {P[key]} ada')

    print('\nPil "pesan baru" (composable)')
    want = f"(ZIJL{P['AIRDROP_CLICK']};L{P['MODIFIER']};L{P['AIRDROP_COMPOSER']};I)V"
    m = [x for x in methods(P['SCROLL_SCREEN'], P['PILL_COMPOSABLE_METHOD']) if x[0] == want and x[1] & 0x8]
    check(len(m) == 1, f"{P['SCROLL_SCREEN']}.{P['PILL_COMPOSABLE_METHOD']}{want} static, tepat satu")

    print('\nLayar chat global memanggil pil')
    qs = [x for x in methods(P['SCROLL_SCREEN'], P['SCROLL_SCREEN_METHOD']) if x[0].startswith('(L%s;' % P['SCROLL_SCREEN_VM']) and x[1] & 0x8 and x[2]]
    check(len(qs) == 1, f"{P['SCROLL_SCREEN']}.{P['SCROLL_SCREEN_METHOD']}(L{P['SCROLL_SCREEN_VM']};...) static, tepat satu")
    if qs:
        sig, fl, co, d = qs[0]
        calls = [t for t in texts(co, d) if f"L{P['SCROLL_SCREEN']};->{P['PILL_COMPOSABLE_METHOD']}(ZIJ" in t]
        check(len(calls) == 1, f'{P["SCROLL_SCREEN"]}.{P["SCROLL_SCREEN_METHOD"]} memanggil pil tepat sekali (ditemukan {len(calls)})')

    print('\nIsi pil (lambda nu4) memuat teks pil')
    d, ci = cls('nu4')
    check(d is not None, 'nu4 ada')
    if d:
        fs = [x for x in methods('nu4', 'f') if x[2]]
        strs = [t.split('"')[1] for x in fs for t in texts(x[2], x[3]) if t.startswith('const-string') and t.count('"') >= 2]
        check('Pesan baru' in strs and ' pesan baru' in strs, 'nu4.f memuat "Pesan baru" dan " pesan baru"')
        ctor = [x for x in methods('nu4', '<init>') if x[0] == f"(JL{P['AIRDROP_CLICK']};Lis4;I)V"]
        check(len(ctor) == 1, f"nu4.<init>(J, {P['AIRDROP_CLICK']}, is4, I): onClick pil bertipe {P['AIRDROP_CLICK']}")

    print('\nCallback klik pil (j0 kasus penggulir): launch + reset penghitung')
    jm = [x for x in methods('j0', 'a') if x[0] == '()Ljava/lang/Object;' and x[2]]
    check(len(jm) == 1, 'j0.a()Object ada')
    if jm:
        t = texts(jm[0][2], jm[0][3])
        check(any('Lrud;->T(Ln52;Le52;Lq52;Lqi4;I)Lqpa;' in x for x in t), 'j0.a memuat launch rud.T(n52,e52,q52,qi4,int)')
        check(any('Lru2;-><init>(Low5;Ln32;I)V' in x for x in t), 'j0.a membuat coroutine ru2(ow5, n32, int)')
        check(any('Lc08;->k(I)V' in x for x in t), 'j0.a mereset penghitung c08.k(int)')

    print('\nCatatan: bahwa ru2(ow5) menggulir daftar ke pesan terbaru adalah DUGAAN dari struktur, belum dilihat jalan.')
    print('\n%s' % ('SEMUA COCOK' if fails == 0 else f'{fails} PEMERIKSAAN GAGAL'))
    return 1 if fails else 0

if __name__ == '__main__':
    if len(sys.argv) != 2:
        print(__doc__); sys.exit(2)
    sys.exit(main(sys.argv[1]))
