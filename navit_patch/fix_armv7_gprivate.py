"""Navit armeabi-v7a libnavit.so: g_private_get/set pthread_once hatası (Android 10 32-bit'te SIGSEGV 0x8).
Init fonksiyonu parametre bekliyor ama pthread_once parametresiz çağırıyor. Yerine bayraklı 'ensure' yazılır.
Kullanım: fix_armv7_gprivate.py giriş.so çıkış.so   (BuildId 05b2681c… için; ofsetler doğrulanır)"""
import sys, hashlib
d = bytearray(open(sys.argv[1], 'rb').read())
assert hashlib.md5(d).hexdigest() == '63278c22a04373ab3eb757dd50ea671e', 'farklı libnavit.so'
new = bytes.fromhex('10b5044600f00cf82068bde810400ef023bc000000000000000000000000000010b50446606828b92046002112f088eb0120606010bd')  # armv7_gprivate.s derlenmiş hali
d[0xbbea0:0xbbea0 + len(new)] = new
for off in (0xbbeea, 0xbbeee, 0xbbef0):
    d[off:off + 2] = b'\x00\xbf'
d[0xbbef2:0xbbef6] = bytes.fromhex('fff7e5ff')
open(sys.argv[2], 'wb').write(d)
