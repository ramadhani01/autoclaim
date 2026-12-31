#!/usr/bin/env python3
"""Memeriksa pin layar penolakan laju (HTTP 429) di Pins.java terhadap base.apk Donghive, tanpa menjalankan aplikasi.

Pakai:  python3 tools/verify_ratelimit_pins.py path/ke/base.apk
Diperiksa: vv4.b(tx) metode instance void; mx turunan tx dengan konstruktor (String); konstruktor mx memuat 429 dan judul
"Terlalu Banyak Permintaan"; xa5.a membuat mx dan menyebut "GIVEAWAY_" dan "SPEED_TEST_" (dua awalan yang tidak memunculkan layar).
TIDAK diperiksa: apakah endpoint airdrop benar-benar membalas 429 dan apa error_code-nya (hanya terlihat di perangkat).
"""
import hashlib, os, re, sys, zipfile
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from dexlib import Dex, all_methods_code  # noqa: E402

PINS = os.path.join(HERE, '..', 'app', 'src', 'main', 'java', 'dev', 'wrench', 'donghiveclaim', 'Pins.java')
EXPECTED_SHA256 = '114992cd64008d4358b1e9a2f43a5f771a93145993f71efb3c78c6b9494c1d36'
ACC_STATIC = 0x8
fails = 0
def check(ok, msg):
    global fails
    print(('  ok   ' if ok else '  GAGAL ') + msg)
    if not ok: fails += 1

src = open(PINS, encoding='utf-8').read()
def pin(name): return re.search(r'%s\s*=\s*"([^"]+)"' % name, src).group(1)
BUS, BUS_M, BASE, DIALOG = pin('DIALOG_BUS'), pin('DIALOG_BUS_METHOD'), pin('DIALOG_BASE'), pin('RATE_LIMIT_DIALOG')

apk = sys.argv[1]
sha = hashlib.sha256(open(apk, 'rb').read()).hexdigest()
check(sha == EXPECTED_SHA256, 'sha256 base.apk = ' + sha)
z = zipfile.ZipFile(apk)
dexes = [Dex(z.read(n), n) for n in sorted(x for x in z.namelist() if re.fullmatch(r'classes\d*\.dex', x))]

def find_class(desc):
    for d in dexes:
        ci = d.class_index(desc)
        if ci is not None: return d, ci
    return None, None

d, ci = find_class('L%s;' % BUS)
check(d is not None, f'kelas {BUS} ada')
if d:
    cd = d.class_data(ci)
    want = f'L{BASE};'
    hits = [(fl) for idx, fl, co in cd['dm'] + cd['vm']
            if d.string(d.methods[idx][2]) == BUS_M and d.proto_sig(d.methods[idx][1]) == f'({want})V']
    check(len(hits) == 1, f'{BUS}.{BUS_M}({want})V ada tepat satu')
    check(len(hits) == 1 and not (hits[0] & ACC_STATIC), f'{BUS}.{BUS_M} metode instance (bukan static)')

d, ci = find_class('L%s;' % DIALOG)
check(d is not None, f'kelas {DIALOG} ada')
if d:
    check(d.type(d.classes[ci][2]) == f'L{BASE};', f'{DIALOG} turunan {BASE}')
    cd = d.class_data(ci)
    ctors = [co for idx, fl, co in cd['dm'] if d.string(d.methods[idx][2]) == '<init>' and d.proto_sig(d.methods[idx][1]) == '(Ljava/lang/String;)V']
    check(len(ctors) == 1, f'{DIALOG}.<init>(String) ada')
    if ctors:
        txt = ' '.join(t for _, _, _, t in d.disasm(ctors[0]))
        check('#429' in txt, f'konstruktor {DIALOG} memuat konstanta 429')
        check('Terlalu Banyak Permintaan' in txt, f'konstruktor {DIALOG} memuat judul "Terlalu Banyak Permintaan"')

# xa5.a: penghasil layar dan dua awalan pengecualian
found = False
for d in dexes:
    for cdesc, idx, fl, co in all_methods_code(d):
        if cdesc == 'Lxa5;' and d.string(d.methods[idx][2]) == 'a' and d.proto_sig(d.methods[idx][1]) == '(Lt09;)Lfg9;':
            found = True
            txt = ' '.join(t for _, _, _, t in d.disasm(co))
            check(f'L{DIALOG};-><init>' in txt, f'xa5.a membuat {DIALOG}')
            check('"GIVEAWAY_"' in txt and '"SPEED_TEST_"' in txt, 'xa5.a menyebut "GIVEAWAY_" dan "SPEED_TEST_"')
check(found, 'xa5.a(t09)fg9 ada')
sys.exit(1 if fails else 0)
