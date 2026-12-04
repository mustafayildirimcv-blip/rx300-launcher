#!/usr/bin/env python3
"""zipalign (4 bayt) + APK Signature Scheme v2 imzası. Kullanım: apk_v2.py giriş.apk çıkış.apk key.p12 şifre"""
import struct, sys, hashlib, zlib
from cryptography.hazmat.primitives.serialization import pkcs12, Encoding, PublicFormat
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding

def find_eocd(b):
    i = b.rfind(b'PK\x05\x06')
    assert i >= 0
    return i

def align(data):
    eocd = find_eocd(data)
    n = struct.unpack_from('<H', data, eocd + 10)[0]
    cd_off = struct.unpack_from('<I', data, eocd + 16)[0]
    out = bytearray(); cd_new = bytearray(); p = cd_off
    for _ in range(n):
        (sig, vm, vn, fl, meth, t, d, crc, csz, usz, nl, el, cl, dsk, ia, ea, lho) = struct.unpack_from('<IHHHHHHIIIHHHHHII', data, p)
        name = data[p+46:p+46+nl]; cextra = data[p+46+nl:p+46+nl+el]; ccom = data[p+46+nl+el:p+46+nl+el+cl]
        # local header
        (lsig, lvn, lfl, lmeth, lt, ld, lcrc, lcsz, lusz, lnl, lel) = struct.unpack_from('<IHHHHHIIIHH', data, lho)
        lname = data[lho+30:lho+30+lnl]; lextra = data[lho+30+lnl:lho+30+lnl+lel]
        body = data[lho+30+lnl+lel: lho+30+lnl+lel+csz]
        has_dd = lfl & 8
        new_off = len(out)
        if meth == 0:
            al = 4096 if name.endswith(b'.so') else 4
            base = new_off + 30 + lnl
            lextra = b''
            pad = (-(base)) % al
            lextra = b'\x00' * pad
        hdr = struct.pack('<IHHHHHIIIHH', lsig, lvn, lfl, lmeth, lt, ld, lcrc, lcsz, lusz, lnl, len(lextra))
        out += hdr + lname + lextra + body
        if has_dd:
            q = lho + 30 + lnl + (lel if True else 0) + csz
            # veri tanımlayıcı (imzalı ya da imzasız)
            dd_len = 16 if struct.unpack_from('<I', data, q)[0] == 0x08074b50 else 12
            out += data[q:q+dd_len]
        cd_new += struct.pack('<IHHHHHHIIIHHHHHII', sig, vm, vn, fl, meth, t, d, crc, csz, usz, nl, el, cl, dsk, ia, ea, new_off) + name + cextra + ccom
        p += 46 + nl + el + cl
    cd_start = len(out)
    eocd_b = bytearray(data[eocd:])
    struct.pack_into('<I', eocd_b, 12, len(cd_new)); struct.pack_into('<I', eocd_b, 16, cd_start)
    return bytes(out), bytes(cd_new), bytes(eocd_b)

def lp(b): return struct.pack('<I', len(b)) + b

def digest(sections):
    chunks = []
    for s in sections:
        for i in range(0, len(s), 1 << 20):
            c = s[i:i + (1 << 20)]
            chunks.append(hashlib.sha256(b'\xa5' + struct.pack('<I', len(c)) + c).digest())
    return hashlib.sha256(b'\x5a' + struct.pack('<I', len(chunks)) + b''.join(chunks)).digest()

def main(src, dst, p12, pw):
    key, cert, _ = pkcs12.load_key_and_certificates(open(p12, 'rb').read(), pw.encode())
    entries, cd, eocd = align(open(src, 'rb').read())
    dg = digest([entries, cd, eocd])
    ALG = 0x0103
    signed = lp(lp(struct.pack('<I', ALG) + lp(dg))) + lp(lp(cert.public_bytes(Encoding.DER))) + lp(b'')
    sig = key.sign(signed, padding.PKCS1v15(), hashes.SHA256())
    signer = lp(signed) + lp(lp(struct.pack('<I', ALG) + lp(sig))) + lp(key.public_key().public_bytes(Encoding.DER, PublicFormat.SubjectPublicKeyInfo))
    val = lp(lp(signer))
    pair = struct.pack('<Q', 4 + len(val)) + struct.pack('<I', 0x7109871a) + val
    size = len(pair) + 8 + 16
    block = struct.pack('<Q', size) + pair + struct.pack('<Q', size) + b'APK Sig Block 42'
    eocd2 = bytearray(eocd); struct.pack_into('<I', eocd2, 16, len(entries) + len(block))
    open(dst, 'wb').write(entries + block + cd + bytes(eocd2))
    print('v2 imzalı:', dst)

if __name__ == '__main__':
    main(*sys.argv[1:5])
