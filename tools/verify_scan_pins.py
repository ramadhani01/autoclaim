#!/usr/bin/env python3
"""Memeriksa pin pemindai daftar pesan (airdrop tanpa kartu tampil) di Pins.java terhadap base.apk Donghive, tanpa menjalankan aplikasi.

Pakai:  python3 tools/verify_scan_pins.py path/ke/base.apk
Diperiksa: sv4.p bertipe pqa dan pqa.getValue(); ev4.a List, S/T/U Map, V Set dan urutan toString airdropStates/Results/Notes/claimingAirdropIds;
uv4.a(i81)h51 static; ci(int,Object,Object) turunan ai4 dan kasus 14 di ci.a() memuat check-cast sv4, check-cast h51, new-instance gv4;
kv4.g membuat gv4 dengan mode 4 untuk id yang belum ada di ev4.S (aplikasi memuat status tanpa menunggu kartu).
TIDAK diperiksa: perilaku saat jalan (apakah daftar pesan terisi saat layar chat tidak di posisi kartu, apakah view model tetap hidup).
"""
import hashlib, os, re, struct, sys, zipfile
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
def ipin(name): return int(re.search(r'%s\s*=\s*(\d+)' % name, src).group(1))
VM, VM_STATE, FLOW, STATE = pin('CHAT_VM'), pin('CHAT_VM_STATE'), pin('CHAT_STATE_FLOW'), pin('CHAT_STATE')
MSGS, ST, RES, NOTES, CLAIMING = pin('CS_MESSAGES'), pin('CS_AIRDROP_STATES'), pin('CS_AIRDROP_RESULTS'), pin('CS_AIRDROP_NOTES'), pin('CS_CLAIMING')
MESSAGE, EXTR, EXTR_M, CLICK, CASE = pin('MESSAGE'), pin('AIRDROP_EXTRACTOR'), pin('AIRDROP_EXTRACTOR_METHOD'), pin('AIRDROP_CLICK_IMPL'), ipin('AIRDROP_CLICK_CASE')
EMBED, CLICKI = pin('AIRDROP_EMBED'), pin('AIRDROP_CLICK')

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
def ifields(d, ci): return {d.string(d.fields[i][2]): d.type(d.fields[i][1]) for i, _ in d.class_data(ci)['if']}

# sv4.p : pqa ; pqa.getValue()
d, ci = find_class('L%s;' % VM)
check(d is not None, f'kelas {VM} ada')
if d: check(ifields(d, ci).get(VM_STATE) == f'L{FLOW};', f'{VM}.{VM_STATE} bertipe {FLOW}: {ifields(d, ci).get(VM_STATE)}')
d, ci = find_class('L%s;' % FLOW)
check(d is not None, f'kelas {FLOW} ada')
if d:
    cd = d.class_data(ci)
    ms = [d.proto_sig(d.methods[i][1]) for i, fl, co in cd['dm'] + cd['vm'] if d.string(d.methods[i][2]) == 'getValue']
    check('()Ljava/lang/Object;' in ms, f'{FLOW}.getValue()Object ada')

# ev4
d, ci = find_class('L%s;' % STATE)
check(d is not None, f'kelas {STATE} ada')
if d:
    f = ifields(d, ci)
    check(f.get(MSGS) == 'Ljava/util/List;', f'{STATE}.{MSGS} List: {f.get(MSGS)}')
    for nm in (ST, RES, NOTES): check(f.get(nm) == 'Ljava/util/Map;', f'{STATE}.{nm} Map: {f.get(nm)}')
    check(f.get(CLAIMING) == 'Ljava/util/Set;', f'{STATE}.{CLAIMING} Set: {f.get(CLAIMING)}')
    ts = [co for i, fl, co in d.class_data(ci)['vm'] if d.string(d.methods[i][2]) == 'toString']
    order = []
    for co in ts:
        pend = None
        for _, _, _, t in d.disasm(co):
            m = re.search(r'const-string v\d+, "(, )?(airdropStates|airdropResults|airdropNotes|claimingAirdropIds)=', t)
            if m: pend = m.group(2)
            m2 = re.search(r'iget-object v\d+, v\d+, L%s;->(\w+):' % STATE, t)
            if m2 and pend:
                order.append((pend, m2.group(1))); pend = None
    want = [('airdropStates', ST), ('airdropResults', RES), ('airdropNotes', NOTES), ('claimingAirdropIds', CLAIMING)]
    check(order == want, f'urutan toString {order} (diharapkan {want})')

# uv4.a(i81)h51 static
d, ci = find_class('L%s;' % EXTR)
check(d is not None, f'kelas {EXTR} ada')
if d:
    hits = [fl for i, fl, co in d.class_data(ci)['dm'] + d.class_data(ci)['vm']
            if d.string(d.methods[i][2]) == EXTR_M and d.proto_sig(d.methods[i][1]) == f'(L{MESSAGE};)L{EMBED};']
    check(len(hits) == 1 and bool(hits[0] & ACC_STATIC), f'{EXTR}.{EXTR_M}(L{MESSAGE};)L{EMBED}; static')
    txt = ' '.join(t for cdesc, idx, fl, co in all_methods_code(d) if cdesc == 'L%s;' % EXTR and d.string(d.methods[idx][2]) == EXTR_M for _, _, _, t in d.disasm(co))
    check('"chat_airdrop"' in txt, f'{EXTR}.{EXTR_M} membaca lampiran "chat_airdrop"')

# giveaway: uv4.d(i81)uo4 static membaca lampiran "giveaway"; ev4.I Map; g11.g memanggil uv4.d (aplikasi memuat status giveaway dari daftar pesan)
GEXTR, GEXTR_M, ITEM = pin('GIVEAWAY_EXTRACTOR'), pin('GIVEAWAY_EXTRACTOR_METHOD'), pin('ITEM')
d, ci = find_class('L%s;' % GEXTR)
if d:
    cd = d.class_data(ci)
    hits = [fl for i, fl, co in cd['dm'] + cd['vm'] if d.string(d.methods[i][2]) == GEXTR_M and d.proto_sig(d.methods[i][1]) == f'(L{MESSAGE};)L{ITEM};']
    check(len(hits) == 1 and bool(hits[0] & ACC_STATIC), f'{GEXTR}.{GEXTR_M}(L{MESSAGE};)L{ITEM}; static')
    txt = ' '.join(t for cdesc, idx, fl, co in all_methods_code(d) if cdesc == 'L%s;' % GEXTR and d.string(d.methods[idx][2]) == GEXTR_M for _, _, _, t in d.disasm(co))
    check('"giveaway"' in txt, f'{GEXTR}.{GEXTR_M} membaca lampiran "giveaway"')
d, ci = find_class('L%s;' % STATE)
if d: check(ifields(d, ci).get('I') == 'Ljava/util/Map;', f'{STATE}.I Map (status giveaway): {ifields(d, ci).get("I")}')
d, ci = find_class('Lg11;')
gtxt = ''
if d:
    gtxt = ' '.join(t for cdesc, idx, fl, co in all_methods_code(d) if cdesc == 'Lg11;' and d.string(d.methods[idx][2]) == 'g' for _, _, _, t in d.disasm(co))
check(f'L{GEXTR};->{GEXTR_M}(L{MESSAGE};)L{ITEM};' in gtxt, 'g11.g memanggil uv4.d (aplikasi mengumpulkan id giveaway dari daftar pesan)')
check(f'L{EXTR};->{EXTR_M}(L{MESSAGE};)L{EMBED};' in gtxt, 'g11.g memanggil uv4.a (aplikasi mengumpulkan id airdrop dari daftar pesan)')

# ci
d, ci = find_class('L%s;' % CLICK)
check(d is not None, f'kelas {CLICK} ada')
if d:
    c = d.classes[ci]; off = c[3]; ifs = []
    if off:
        n = struct.unpack_from('<I', d.d, off)[0]
        ifs = [d.type(struct.unpack_from('<H', d.d, off + 4 + 2 * i)[0]) for i in range(n)]
    check(f'L{CLICKI};' in ifs, f'{CLICK} mengimplementasi {CLICKI}: {ifs}')
    ctors = [d.proto_sig(d.methods[i][1]) for i, fl, co in d.class_data(ci)['dm'] if d.string(d.methods[i][2]) == '<init>']
    check('(ILjava/lang/Object;Ljava/lang/Object;)V' in ctors, f'{CLICK}.<init>(int,Object,Object) ada')
    for cdesc, idx, fl, co in all_methods_code(d):
        if cdesc == 'L%s;' % CLICK and d.string(d.methods[idx][2]) == 'a' and d.proto_sig(d.methods[idx][1]) == '()Ljava/lang/Object;':
            regs, ins, outs, size, base = d.code(co)
            units = struct.unpack_from('<%dH' % size, d.d, base)
            pc = next(p for p in range(size) if (units[p] & 0xff) == 0x2b)
            off = units[pc + 2] << 16 | units[pc + 1]
            if off >= 1 << 31: off -= 1 << 32
            pp = pc + off
            n = units[pp + 1]; first = units[pp + 3] << 16 | units[pp + 2]
            tgt = {}
            for k in range(n):
                t = units[pp + 4 + 2 * k + 1] << 16 | units[pp + 4 + 2 * k]
                if t >= 1 << 31: t -= 1 << 32
                tgt[first + k] = pc + t
            dis = d.disasm(co)
            start = tgt[CASE]
            window = [t for p, _, _, t in dis if start <= p < start + 0x30]
            wtxt = ' '.join(window)
            check('check-cast' in wtxt and 'Lsv4;' in wtxt and f'L{EMBED};' in wtxt, f'kasus {CASE} di {CLICK}.a() melempar ke sv4 dan {EMBED}')
            check('new-instance' in wtxt and 'Lgv4;' in wtxt, f'kasus {CASE} membuat gv4 (peluncur klaim)')
            check('Lev4;->V:Ljava/util/Set;' in wtxt, f'kasus {CASE} memeriksa ev4.V (claimingAirdropIds)')

# kv4.g : aplikasi memuat status semua id di daftar pesan
d, ci = find_class('Lkv4;')
found = False
if d:
    for cdesc, idx, fl, co in all_methods_code(d):
        if cdesc == 'Lkv4;' and d.string(d.methods[idx][2]) == 'g':
            txt = ' '.join(t for _, _, _, t in d.disasm(co))
            found = True
            check(f'L{STATE};->{ST}:Ljava/util/Map;' in txt and 'Lgv4;-><init>' in txt and '#4' in txt, 'kv4.g: id dikurangi kunci ev4.S lalu gv4 mode 4 (muat status)')
check(found, 'kv4.g ada')
sys.exit(1 if fails else 0)
