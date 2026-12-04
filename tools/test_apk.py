#!/usr/bin/env python3
"""Derlenmiş APK'nın yapısını denetler: ekranlar, izinler, yerel kütüphaneler, kaynaklar, imzalar.
Kullanım: tools/test_apk.py build/rx300_vNN.apk [--telefon]"""
import sys, zipfile, subprocess
from pyaxmlparser import APK

apk = sys.argv[1]; phone = '--telefon' in sys.argv
fail = 0
def ok(name, cond):
    global fail
    print(('  tamam  ' if cond else '  HATA   ') + name)
    fail += 0 if cond else 1

a = APK(apk); z = zipfile.ZipFile(apk); names = set(z.namelist())
print('APK:', apk, 'sürüm', a.get_androidversion_code())
acts = set(x.split('.')[-1] for x in a.get_activities())
for need in ['MainActivity', 'SpeedActivity', 'NereyeActivity', 'AppsActivity', 'RescueActivity', 'CanProbeActivity']:
    ok('ekran ' + need, need in acts)
perms = set(p.split('.')[-1] for p in a.get_permissions())
for need in ['ACCESS_FINE_LOCATION', 'RECORD_AUDIO', 'SYSTEM_ALERT_WINDOW', 'READ_EXTERNAL_STORAGE', 'BLUETOOTH']:
    ok('izin ' + need, need in perms)
ok('hedef SDK 29 (Android 10 ünite, v1 imza yeter)', str(a.get_target_sdk_version()) == '29')
for abi in (['armeabi-v7a', 'arm64-v8a'] if phone else ['armeabi-v7a']):
    for lib in ['libvosk.so', 'libjnidispatch.so']:
        ok(f'kütüphane {abi}/{lib}', f'lib/{abi}/{lib}' in names)
for d in ['ic_search', 'ic_speed', 'ic_park']:
    ok('ikon ' + d, any(n.endswith(d + '.png') for n in names))
ok('classes.dex', 'classes.dex' in names)
ok('v1 imza (META-INF)', any(n.startswith('META-INF/') and n.endswith(('.RSA', '.EC', '.DSA')) for n in names))
r = subprocess.run(['jarsigner', '-verify', apk], capture_output=True, text=True)
ok('jarsigner doğruluyor', 'jar verified' in r.stdout)
try:
    r = subprocess.run(['apksigtool', 'verify', apk], capture_output=True, text=True)
    ok('v2 imza doğrulanıyor', r.returncode == 0)
except FileNotFoundError:
    print('  atlandı: apksigtool yok (pip install apksigtool)')
ok('boyut < 10 MB', __import__('os').path.getsize(apk) < 10_000_000)
print('SONUÇ:', 'HATA' if fail else 'tamam', f'({fail} hata)')
sys.exit(1 if fail else 0)
