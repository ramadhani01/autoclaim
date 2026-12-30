import struct, re, sys

def uleb(b, o):
    r = 0; s = 0
    while True:
        x = b[o]; o += 1
        r |= (x & 0x7f) << s
        if not x & 0x80: return r, o
        s += 7

def sleb(b, o):
    r = 0; s = 0
    while True:
        x = b[o]; o += 1
        r |= (x & 0x7f) << s; s += 7
        if not x & 0x80:
            if x & 0x40: r -= 1 << s
            return r, o

def mutf8(b, o):
    e = b.index(0, o)
    raw = b[o:e]
    try: return raw.decode('utf-8')
    except Exception: return raw.decode('utf-8', 'replace')

# opcode table: op -> (name, fmt, ref)   ref in {None,'s','t','f','m'}
OPS = {}
def _o(op, name, fmt, ref=None): OPS[op] = (name, fmt, ref)
_o(0x00,'nop','10x'); _o(0x01,'move','12x'); _o(0x02,'move/from16','22x'); _o(0x03,'move/16','32x')
_o(0x04,'move-wide','12x'); _o(0x05,'move-wide/from16','22x'); _o(0x06,'move-wide/16','32x')
_o(0x07,'move-object','12x'); _o(0x08,'move-object/from16','22x'); _o(0x09,'move-object/16','32x')
_o(0x0a,'move-result','11x'); _o(0x0b,'move-result-wide','11x'); _o(0x0c,'move-result-object','11x')
_o(0x0d,'move-exception','11x'); _o(0x0e,'return-void','10x'); _o(0x0f,'return','11x')
_o(0x10,'return-wide','11x'); _o(0x11,'return-object','11x')
_o(0x12,'const/4','11n'); _o(0x13,'const/16','21s'); _o(0x14,'const','31i'); _o(0x15,'const/high16','21h')
_o(0x16,'const-wide/16','21s'); _o(0x17,'const-wide/32','31i'); _o(0x18,'const-wide','51l'); _o(0x19,'const-wide/high16','21h')
_o(0x1a,'const-string','21c','s'); _o(0x1b,'const-string/jumbo','31c','s'); _o(0x1c,'const-class','21c','t')
_o(0x1d,'monitor-enter','11x'); _o(0x1e,'monitor-exit','11x'); _o(0x1f,'check-cast','21c','t')
_o(0x20,'instance-of','22c','t'); _o(0x21,'array-length','12x'); _o(0x22,'new-instance','21c','t')
_o(0x23,'new-array','22c','t'); _o(0x24,'filled-new-array','35c','t'); _o(0x25,'filled-new-array/range','3rc','t')
_o(0x26,'fill-array-data','31t'); _o(0x27,'throw','11x'); _o(0x28,'goto','10t'); _o(0x29,'goto/16','20t'); _o(0x2a,'goto/32','30t')
_o(0x2b,'packed-switch','31t'); _o(0x2c,'sparse-switch','31t')
for i,n in enumerate(['cmpl-float','cmpg-float','cmpl-double','cmpg-double','cmp-long']): _o(0x2d+i,n,'23x')
for i,n in enumerate(['if-eq','if-ne','if-lt','if-ge','if-gt','if-le']): _o(0x32+i,n,'22t')
for i,n in enumerate(['if-eqz','if-nez','if-ltz','if-gez','if-gtz','if-lez']): _o(0x38+i,n,'21t')
sfx = ['','-wide','-object','-boolean','-byte','-char','-short']
for i,s in enumerate(sfx): _o(0x44+i,'aget'+s,'23x')
for i,s in enumerate(sfx): _o(0x4b+i,'aput'+s,'23x')
for i,s in enumerate(sfx): _o(0x52+i,'iget'+s,'22c','f')
for i,s in enumerate(sfx): _o(0x59+i,'iput'+s,'22c','f')
for i,s in enumerate(sfx): _o(0x60+i,'sget'+s,'21c','f')
for i,s in enumerate(sfx): _o(0x67+i,'sput'+s,'21c','f')
for i,n in enumerate(['virtual','super','direct','static','interface']):
    _o(0x6e+i,'invoke-'+n,'35c','m'); _o(0x74+i,'invoke-'+n+'/range','3rc','m')
un = ['neg-int','not-int','neg-long','not-long','neg-float','neg-double','int-to-long','int-to-float','int-to-double',
      'long-to-int','long-to-float','long-to-double','float-to-int','float-to-long','float-to-double','double-to-int',
      'double-to-long','double-to-float','int-to-byte','int-to-char','int-to-short']
for i,n in enumerate(un): _o(0x7b+i,n,'12x')
bin_int = ['add','sub','mul','div','rem','and','or','xor','shl','shr','ushr']
bases = [('int',bin_int),('long',bin_int),('float',['add','sub','mul','div','rem']),('double',['add','sub','mul','div','rem'])]
op = 0x90
for t,l in bases:
    for n in l: _o(op,f'{n}-{t}','23x'); op += 1
op = 0xb0
for t,l in bases:
    for n in l: _o(op,f'{n}-{t}/2addr','12x'); op += 1
for i,n in enumerate(['add','rsub','mul','div','rem','and','or','xor']): _o(0xd0+i,n+'-int/lit16','22s')
for i,n in enumerate(['add','rsub','mul','div','rem','and','or','xor','shl','shr','ushr']): _o(0xd8+i,n+'-int/lit8','22b')
_o(0xfa,'invoke-polymorphic','45cc','m'); _o(0xfb,'invoke-polymorphic/range','4rc','m')
_o(0xfc,'invoke-custom','35c'); _o(0xfd,'invoke-custom/range','3rc'); _o(0xfe,'const-method-handle','21c'); _o(0xff,'const-method-type','21c')

FMT_LEN = {'10x':1,'12x':1,'11n':1,'11x':1,'10t':1,'20t':2,'22x':2,'21t':2,'21s':2,'21h':2,'21c':2,'23x':2,'22b':2,
           '22t':2,'22s':2,'22c':2,'30t':3,'32x':3,'31i':3,'31t':3,'31c':3,'35c':3,'3rc':3,'45cc':4,'4rc':4,'51l':5}

class Dex:
    def __init__(self, data, name=''):
        self.d = data; self.name = name
        b = data
        (self.string_ids_size, self.string_ids_off, self.type_ids_size, self.type_ids_off,
         self.proto_ids_size, self.proto_ids_off, self.field_ids_size, self.field_ids_off,
         self.method_ids_size, self.method_ids_off, self.class_defs_size, self.class_defs_off) = struct.unpack_from('<12I', b, 0x38)
        self._strings = {}
        self.type_str = [struct.unpack_from('<I', b, self.type_ids_off + 4*i)[0] for i in range(self.type_ids_size)]
        self.protos = []
        for i in range(self.proto_ids_size):
            sh, ret, po = struct.unpack_from('<3I', b, self.proto_ids_off + 12*i)
            params = []
            if po:
                n = struct.unpack_from('<I', b, po)[0]
                params = list(struct.unpack_from('<%dH' % n, b, po+4))
            self.protos.append((sh, ret, params))
        self.fields = [struct.unpack_from('<HHI', b, self.field_ids_off + 8*i) for i in range(self.field_ids_size)]
        self.methods = [struct.unpack_from('<HHI', b, self.method_ids_off + 8*i) for i in range(self.method_ids_size)]
        self.classes = [struct.unpack_from('<8I', b, self.class_defs_off + 32*i) for i in range(self.class_defs_size)]

    def string(self, i):
        s = self._strings.get(i)
        if s is None:
            off = struct.unpack_from('<I', self.d, self.string_ids_off + 4*i)[0]
            _, o = uleb(self.d, off)
            s = mutf8(self.d, o); self._strings[i] = s
        return s
    def all_strings(self):
        return [self.string(i) for i in range(self.string_ids_size)]
    def type(self, i): return self.string(self.type_str[i])
    def proto_sig(self, i):
        sh, ret, params = self.protos[i]
        return '(' + ''.join(self.type(p) for p in params) + ')' + self.type(ret)
    def field(self, i):
        c, t, n = self.fields[i]
        return f'{self.type(c)}->{self.string(n)}:{self.type(t)}'
    def method(self, i):
        c, p, n = self.methods[i]
        return f'{self.type(c)}->{self.string(n)}{self.proto_sig(p)}'

    def class_data(self, ci):
        """returns dict with static_fields, instance_fields, direct_methods, virtual_methods (lists of (idx, flags, code_off))"""
        cd = self.classes[ci]
        off = cd[6]
        out = {'sf': [], 'if': [], 'dm': [], 'vm': []}
        if not off: return out
        b = self.d
        sfs, off = uleb(b, off); ifs, off = uleb(b, off); dms, off = uleb(b, off); vms, off = uleb(b, off)
        for key, n in (('sf', sfs), ('if', ifs)):
            idx = 0
            for _ in range(n):
                dlt, off = uleb(b, off); fl, off = uleb(b, off); idx += dlt
                out[key].append((idx, fl))
        for key, n in (('dm', dms), ('vm', vms)):
            idx = 0
            for _ in range(n):
                dlt, off = uleb(b, off); fl, off = uleb(b, off); co, off = uleb(b, off); idx += dlt
                out[key].append((idx, fl, co))
        return out

    def class_index(self, desc):
        for i, c in enumerate(self.classes):
            if self.type(c[0]) == desc: return i
        return None

    def code(self, code_off):
        b = self.d
        regs, ins, outs, tries, dbg, size = struct.unpack_from('<4HIi', b, code_off) if False else struct.unpack_from('<HHHHII', b, code_off)
        return regs, ins, outs, size, code_off + 16

    def disasm(self, code_off):
        regs, ins, outs, size, base = self.code(code_off)
        b = self.d
        units = struct.unpack_from('<%dH' % size, b, base)
        res = []
        i = 0
        while i < size:
            u = units[i]; opc = u & 0xff
            if u in (0x0100, 0x0200, 0x0300) and (opc == 0):
                # payload pseudo-instruction
                if u == 0x0100:
                    n = units[i+1]; ln = 4 + n*2
                elif u == 0x0200:
                    n = units[i+1]; ln = 2 + n*4
                else:
                    w = units[i+1]; n = units[i+2] | (units[i+3] << 16); ln = 4 + (n*w + 1)//2
                res.append((i, 'payload', ln, f'payload {u:#06x}'))
                i += ln; continue
            if opc not in OPS:
                res.append((i, '?', 1, f'?{opc:#x}')); i += 1; continue
            name, fmt, ref = OPS[opc]
            ln = FMT_LEN[fmt]
            ins_u = units[i:i+ln]
            res.append((i, name, ln, self._fmt(name, fmt, ref, ins_u, i)))
            i += ln
        return res

    def _fmt(self, name, fmt, ref, u, pc):
        def refstr(idx):
            try:
                if ref == 's': return '"' + self.string(idx).replace('\n', '\\n') + '"'
                if ref == 't': return self.type(idx)
                if ref == 'f': return self.field(idx)
                if ref == 'm': return self.method(idx)
            except Exception: return f'?{idx}'
            return f'@{idx}'
        a = (u[0] >> 8)
        if fmt == '10x': return name
        if fmt == '12x': return f'{name} v{a & 0xf}, v{a >> 4}'
        if fmt == '11n':
            lit = a >> 4
            if lit > 7: lit -= 16
            return f'{name} v{a & 0xf}, #{lit}'
        if fmt == '11x': return f'{name} v{a}'
        if fmt == '10t':
            off = a - 256 if a > 127 else a
            return f'{name} :{pc+off:04x}'
        if fmt == '20t':
            off = u[1] - 65536 if u[1] > 32767 else u[1]; return f'{name} :{pc+off:04x}'
        if fmt == '22x': return f'{name} v{a}, v{u[1]}'
        if fmt == '21t':
            off = u[1] - 65536 if u[1] > 32767 else u[1]; return f'{name} v{a}, :{pc+off:04x}'
        if fmt == '21s':
            lit = u[1] - 65536 if u[1] > 32767 else u[1]; return f'{name} v{a}, #{lit}'
        if fmt == '21h': return f'{name} v{a}, #{u[1]:#x}0000'
        if fmt == '21c': return f'{name} v{a}, {refstr(u[1])}'
        if fmt == '23x': return f'{name} v{a}, v{u[1] & 0xff}, v{u[1] >> 8}'
        if fmt == '22b':
            lit = u[1] >> 8
            if lit > 127: lit -= 256
            return f'{name} v{a}, v{u[1] & 0xff}, #{lit}'
        if fmt == '22t':
            off = u[1] - 65536 if u[1] > 32767 else u[1]; return f'{name} v{a & 0xf}, v{a >> 4}, :{pc+off:04x}'
        if fmt == '22s':
            lit = u[1] - 65536 if u[1] > 32767 else u[1]; return f'{name} v{a & 0xf}, v{a >> 4}, #{lit}'
        if fmt == '22c': return f'{name} v{a & 0xf}, v{a >> 4}, {refstr(u[1])}'
        if fmt == '30t':
            off = u[1] | (u[2] << 16)
            if off >= 1 << 31: off -= 1 << 32
            return f'{name} :{pc+off:04x}'
        if fmt == '32x': return f'{name} v{u[1]}, v{u[2]}'
        if fmt == '31i':
            lit = u[1] | (u[2] << 16)
            if lit >= 1 << 31: lit -= 1 << 32
            return f'{name} v{a}, #{lit}'
        if fmt == '31t':
            off = u[1] | (u[2] << 16)
            if off >= 1 << 31: off -= 1 << 32
            return f'{name} v{a}, :{pc+off:04x}'
        if fmt == '31c': return f'{name} v{a}, {refstr(u[1] | (u[2] << 16))}'
        if fmt == '35c':
            cnt = a >> 4; g = a & 0xf
            regs = [u[2] & 0xf, (u[2] >> 4) & 0xf, (u[2] >> 8) & 0xf, (u[2] >> 12) & 0xf, g][:cnt]
            return f'{name} {{{", ".join("v%d" % r for r in regs)}}}, {refstr(u[1])}'
        if fmt == '3rc':
            first = u[2]; return f'{name} {{v{first}..v{first + a - 1}}}, {refstr(u[1])}'
        if fmt == '51l':
            lit = u[1] | (u[2] << 16) | (u[3] << 32) | (u[4] << 48); return f'{name} v{a}, #{lit}'
        return name + ' ' + fmt

def load_dexes(paths):
    out = []
    for p in paths:
        data = open(p, 'rb').read()
        out.append(Dex(data, p))
    return out

def all_methods_code(dex):
    """yield (class_desc, method_idx, flags, code_off) for every method with code"""
    for ci in range(dex.class_defs_size):
        cd = dex.class_data(ci)
        cdesc = dex.type(dex.classes[ci][0])
        for key in ('dm', 'vm'):
            for idx, fl, co in cd[key]:
                if co: yield cdesc, idx, fl, co

def method_refs(dex, code_off):
    """cheap scan: returns set of (kind, idx) referenced"""
    r = []
    for pc, name, ln, text in dex.disasm(code_off):
        r.append((pc, name, text))
    return r
