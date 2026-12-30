#!/usr/bin/env python3
"""Memeriksa pin AIRDROP_* di Pins.java terhadap base.apk Donghive (tanpa menjalankan aplikasi).

Pakai:  python3 tools/verify_airdrop_pins.py path/ke/base.apk
Butuh:  Python 3 saja (dexlib.py ada di folder ini). Keluar kode 0 bila semua cocok, 1 bila ada yang gagal.
Yang diperiksa: kelas/field/metode ada dengan tipe yang benar, dan jangkar teks di toString (ChatAirdrop...)
yang mengikat nama R8 ke arti aslinya. Yang TIDAK diperiksa: perilaku saat dijalankan.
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
    pins = read_pins()
    need = [k for k in pins if k.startswith('AIRDROP_')] + ['PACKAGE', 'CLOCK', 'CLOCK_METHOD']
    sha = hashlib.sha256(open(apk, 'rb').read()).hexdigest()
    check(sha == EXPECTED_SHA256, f'sha256 base.apk = {sha}' + ('' if sha == EXPECTED_SHA256 else f' (pin dibuat untuk {EXPECTED_SHA256})'))
    z = zipfile.ZipFile(apk)
    dexes = [Dex(z.read(n), n) for n in sorted(x for x in z.namelist() if re.fullmatch(r'classes\d*\.dex', x))]
    print('dex:', [d.name for d in dexes])

    def cls(name):
        for d in dexes:
            ci = d.class_index('L%s;' % name)
            if ci is not None: return d, ci
        return None, None

    def field_type(name, fname):
        d, ci = cls(name)
        if d is None: return None
        cd = d.class_data(ci)
        for idx, _ in cd['sf'] + cd['if']:
            c, t, n = d.fields[idx]
            if d.string(n) == fname: return d.type(t)
        return None

    def method_proto(name, mname, static=None):
        d, ci = cls(name)
        if d is None: return []
        out = []
        cd = d.class_data(ci)
        for key in ('dm', 'vm'):
            for idx, fl, co in cd[key]:
                c, p, n = d.methods[idx]
                if d.string(n) == mname and (static is None or bool(fl & 0x8) == static):
                    out.append((d.proto_sig(p), fl, co, d, idx))
        return out

    def tostring_text(name):
        for sig, fl, co, d, idx in method_proto(name, 'toString'):
            if sig == '()Ljava/lang/String;' and co: return d.disasm(co)
        return []

    P = pins
    print('\nKelas')
    for key in ('AIRDROP_COMPOSABLE', 'AIRDROP_COMPOSER', 'AIRDROP_CLICK', 'AIRDROP_EMBED', 'AIRDROP_STATE', 'AIRDROP_RESULT', 'CLOCK'):
        d, _ = cls(P[key]); check(d is not None, f'{key} = {P[key]} ada')

    print('\nComposable kartu airdrop')
    want = f"(L{P['AIRDROP_EMBED']};L{P['AIRDROP_STATE']};L{P['AIRDROP_RESULT']};Ljava/lang/String;ZL{P['AIRDROP_CLICK']};L{P['AIRDROP_COMPOSER']};I)V"
    m = [x for x in method_proto(P['AIRDROP_COMPOSABLE'], P['AIRDROP_COMPOSABLE_METHOD'], static=True) if x[0] == want]
    check(len(m) == 1, f'{P["AIRDROP_COMPOSABLE"]}.{P["AIRDROP_COMPOSABLE_METHOD"]}{want} static, tepat satu')

    print('\nCallback klik')
    d, ci = cls(P['AIRDROP_CLICK'])
    check(d is not None and bool(d.classes[ci][1] & 0x200), f'{P["AIRDROP_CLICK"]} interface')
    check(any(x[0] == '()Ljava/lang/Object;' for x in method_proto(P['AIRDROP_CLICK'], P['AIRDROP_CLICK_METHOD'])), f'{P["AIRDROP_CLICK"]}.{P["AIRDROP_CLICK_METHOD"]}()Object')

    print('\nField')
    S, I, Z = 'Ljava/lang/String;', 'I', 'Z'
    for cl, fl, ty in (('AIRDROP_EMBED', 'AIRDROP_EMBED_ID', S), ('AIRDROP_EMBED', 'AIRDROP_EMBED_OPENS_AT', S), ('AIRDROP_EMBED', 'AIRDROP_EMBED_CLOSES_AT', S),
                       ('AIRDROP_STATE', 'AIRDROP_STATE_STATUS', S), ('AIRDROP_STATE', 'AIRDROP_STATE_ELIGIBLE', Z),
                       ('AIRDROP_STATE', 'AIRDROP_STATE_CLAIMED_BY_ME', Z), ('AIRDROP_STATE', 'AIRDROP_STATE_MY_EXP', I)):
        got = field_type(P[cl], P[fl]); check(got == ty, f'{P[cl]}.{P[fl]} bertipe {got} (harus {ty})  [{fl}]')

    print('\nJam aplikasi')
    ck = method_proto(P['CLOCK'], P['CLOCK_METHOD'], static=True)
    check(any(x[0] == '()J' for x in ck), f'{P["CLOCK"]}.{P["CLOCK_METHOD"]}() static long')

    print('\nJangkar arti (toString) dan urutan field')
    def anchors(name, texts, order=None):
        dis = tostring_text(name)
        strings = [t.split('"')[1] for _, _, _, t in dis if t.startswith('const-string') and t.count('"') >= 2]
        for a in texts: check(a in strings, f'{name}.toString memuat "{a}"')
        if order:
            seq = [t.split('->')[1].split(':')[0] for _, _, _, t in dis if t.startswith('iget') and t.split(',')[-1].strip().startswith('L%s;->' % name)]
            check(seq == order, f'{name}.toString membaca field berurutan {seq} (harus {order})')
    anchors(P['AIRDROP_EMBED'], ['ChatAirdropEmbed(airdropId=', ', opensAt=', ', closesAt='], [P['AIRDROP_EMBED_ID'], P['AIRDROP_EMBED_OPENS_AT'], P['AIRDROP_EMBED_CLOSES_AT']])
    anchors(P['AIRDROP_STATE'], ['ChatAirdropState(status=', ', eligible=', ', claimedByMe=', ', myExp='],
            [P['AIRDROP_STATE_STATUS'], P['AIRDROP_STATE_ELIGIBLE'], P['AIRDROP_STATE_CLAIMED_BY_ME'], P['AIRDROP_STATE_MY_EXP']])
    anchors(P['AIRDROP_RESULT'], ['ChatAirdropResult(airdropId=', ', poolExp=', ', winners='])

    print('\nBukti jalur klaim (informasi, bukan pin)')
    strings_all = {}
    for d in dexes:
        for i in range(d.string_ids_size):
            strings_all.setdefault(d.string(i), 0)
    for s in ('api/v1/chat/global/airdrop/{id}/claim', ' EXP dari airdrop', 'Airdrop EXP turun!', 'closed'):
        check(s in strings_all, f'string "{s}" ada di dex')

    print('\n%s' % ('SEMUA COCOK' if fails == 0 else f'{fails} PEMERIKSAAN GAGAL'))
    return 1 if fails else 0

if __name__ == '__main__':
    if len(sys.argv) != 2:
        print(__doc__); sys.exit(2)
    sys.exit(main(sys.argv[1]))
