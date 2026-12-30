#!/usr/bin/env python3
"""Memeriksa pin hb7 (galat server) di Pins.java terhadap base.apk Donghive, tanpa menjalankan aplikasi.

Pakai:  python3 tools/verify_cooldown_pins.py path/ke/base.apk
Diperiksa: kelas ada, konstruktor (Integer,Integer,String,String,String), field a..e bertipe benar, toString memuat "retryAfterSeconds=".
TIDAK diperiksa: errorCode/teks pesan cooldown giveaway sebenarnya dari server (hanya contoh dari tangkapan layar pengguna).
"""
import hashlib, os, re, sys, zipfile
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from dexlib import Dex  # noqa: E402

PINS = os.path.join(HERE, '..', 'app', 'src', 'main', 'java', 'dev', 'wrench', 'donghiveclaim', 'Pins.java')
EXPECTED_SHA256 = '114992cd64008d4358b1e9a2f43a5f771a93145993f71efb3c78c6b9494c1d36'
fails = 0
def check(ok, msg):
    global fails
    print(('  ok   ' if ok else '  GAGAL ') + msg)
    if not ok: fails += 1

apk = sys.argv[1]
name = re.search(r'SERVER_ERROR\s*=\s*"([^"]+)"', open(PINS, encoding='utf-8').read()).group(1)
sha = hashlib.sha256(open(apk, 'rb').read()).hexdigest()
check(sha == EXPECTED_SHA256, 'sha256 base.apk = ' + sha)
z = zipfile.ZipFile(apk)
found = False
for n in sorted(x for x in z.namelist() if re.fullmatch(r'classes\d*\.dex', x)):
    d = Dex(z.read(n), n)
    ci = d.class_index('L%s;' % name)
    if ci is None: continue
    found = True
    cd = d.class_data(ci)
    want = '(Ljava/lang/Integer;Ljava/lang/Integer;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V'
    ctors = [d.proto_sig(d.methods[i][1]) for i, _, co in cd['dm'] if d.string(d.methods[i][2]) == '<init>']
    check(want in ctors, f'{name}.<init>{want} ada')
    fields = {d.string(d.fields[i][2]): d.type(d.fields[i][1]) for i, _ in cd['if']}
    check(fields.get('a') == 'Ljava/lang/String;' and fields.get('b') == 'Ljava/lang/Integer;' and fields.get('c') == 'Ljava/lang/Integer;',
          f'field a=message(String) b=code(Integer) c=retryAfterSeconds(Integer): {fields}')
    ts = [co for i, _, co in cd['vm'] if d.string(d.methods[i][2]) == 'toString']
    txt = ' '.join(t for co in ts for _, _, _, t in d.disasm(co))
    check('retryAfterSeconds=' in txt, 'toString memuat "retryAfterSeconds="')
check(found, f'kelas {name} ada')
sys.exit(1 if fails else 0)
