#!/usr/bin/env python3
"""NavitGraphics.draw_text başına RxHook çağrısı ekler. Kullanım: patch_smali.py <apktool çıktı klasörü>"""
import re, sys, pathlib
root = pathlib.Path(sys.argv[1])
cands = [p for p in root.rglob('NavitGraphics.smali')]
assert cands, 'NavitGraphics.smali bulunamadı'
f = cands[0]
s = f.read_text()
if 'RxHook' in s:
    print('zaten yamalı'); sys.exit(0)
m = re.search(r'\.method [^\n]*draw_text\((Landroid/graphics/Paint;[^)]*)\)V\n', s)
assert m, 'draw_text bulunamadı'
sig = m.group(1)
# parametre sırasına göre String'in p numarası (long/double yok, hepsi tek register)
params = re.findall(r'L[^;]+;|\[?[ZBSCIF]', sig)
idx = [i for i, t in enumerate(params) if t == 'Ljava/lang/String;'][0]
preg = 'p%d' % (idx + 1)
body_start = m.end()
loc = re.compile(r'(\s*)\.(locals|registers) (\d+)\n').match(s, body_start)
assert loc, '.locals satırı bulunamadı'
kind, n = loc.group(2), int(loc.group(3))
if kind == 'locals' and n < 1:
    new_decl = loc.group(1) + '.locals 1\n'
elif kind == 'registers':
    new_decl = loc.group(1) + '.registers %d\n' % (n + 1)
else:
    new_decl = loc.group(0)
hook = ('\n    invoke-static {%s}, Lorg/navitproject/navit/RxHook;->hook(Ljava/lang/String;)Z\n'
        '    move-result v0\n    if-eqz v0, :rx_go\n    return-void\n    :rx_go\n') % preg
# .param / .annotation bloklarını atla, ilk komutun önüne ekle
pos = loc.end()
depth = 0
while True:
    nl = s.index('\n', pos)
    line = s[pos:nl].strip()
    if depth > 0:
        if line.startswith('.end param'):
            depth -= 1
        pos = nl + 1
        continue
    if line == '' or line.startswith('.param') and not s[pos:nl].rstrip().endswith('"') and False:
        pos = nl + 1
        continue
    if line.startswith('.param'):
        # tek satırlık .param ya da blok başlangıcı (.end param ile biter)
        nxt = s[nl + 1:s.index('\n', nl + 1)].strip()
        if nxt.startswith('.annotation'):
            depth = 1
        pos = nl + 1
        continue
    break
s = s[:loc.start()] + new_decl + s[loc.end():pos] + hook + s[pos:]
f.write_text(s)
print('yamalandı:', f, 'metin parametresi', preg)
# registerReceiver(BroadcastReceiver, IntentFilter) -> RxHook.reg(Context, ...) (Android 14+ çökmesi)
old = 'Landroid/content/Context;->registerReceiver(Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)Landroid/content/Intent;'
rx = re.compile(r'invoke-virtual \{(\w+), (\w+), (\w+)\}, L[^;]+;->registerReceiver\(Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;\)Landroid/content/Intent;')
n = 0
for sf in root.rglob('*.smali'):
    t = sf.read_text()
    t2, k = rx.subn(lambda m: 'invoke-static {%s, %s, %s}, Lorg/navitproject/navit/RxHook;->reg(Landroid/content/Context;Landroid/content/BroadcastReceiver;Landroid/content/IntentFilter;)Landroid/content/Intent;' % m.groups(), t)
    if k:
        sf.write_text(t2); n += k
print('registerReceiver düzeltildi:', n)

# onPause'da çizimi durdurma (CMD_BLOCK): ünitede Navit penceresi görünürken donmasın,
# seyir sayfası açıkken de dönüş bilgisi akmaya devam etsin
nv = [p for p in root.rglob('Navit.smali') if p.parent.name == 'navit'][0]
t = nv.read_text()
i = t.index('.method public onPause()V'); j = t.index('.end method', i)
body = t[i:j]
blk = re.compile(r'\n\s*sget-object (v\d+), Lorg/navitproject/navit/NavitCallbackHandler\$CmdType;->CMD_BLOCK:[^\n]*\n\s*invoke-static \{\1\}, Lorg/navitproject/navit/NavitCallbackHandler;->sendCommand\([^\n]*\n')
body2, k = blk.subn('\n', body)
t = t[:i] + body2 + t[j:]
nv.write_text(t)
print('onPause CMD_BLOCK kaldırıldı:', k)

# Ünite serbest pencere: başlık çubuğunu gizle (onCreate sonunda RxHook.noCaption(this))
t = nv.read_text()
i = t.index('.method public onCreate(Landroid/os/Bundle;)V'); j = t.index('.end method', i)
body = t[i:j]
k = body.rindex('return-void')
body = body[:k] + 'invoke-static {p0}, Lorg/navitproject/navit/RxHook;->noCaption(Landroid/app/Activity;)V\n\n    ' + body[k:]
t = t[:i] + body + t[j:]
nv.write_text(t)
print('noCaption eklendi')

# Klima paneli: launcher'ın bildirdiği alt boşluğu Navit'in padding'ine ekle (araç panelin arkasında kalmasın)
gf = [p for p in root.rglob('NavitGraphics.smali') if p.parent.name == 'navit'][0]
t = gf.read_text()
old = '    iget v8, p0, Lorg/navitproject/navit/NavitGraphics;->mPaddingBottom:I\n\n    move-object v2, p0\n\n    invoke-direct/range {v2 .. v8}, Lorg/navitproject/navit/NavitGraphics;->paddingChangedCallback(JIIII)V'
assert old in t, 'padding çağrısı bulunamadı'
t = t.replace(old, old.replace('    move-object v2, p0', '    invoke-static {v8}, Lorg/navitproject/navit/RxHook;->bottom(I)I\n\n    move-result v8\n\n    move-object v2, p0'))
old2 = '.method setPaddingChangedCallback(J)V\n    .locals 0\n'
assert old2 in t
t = t.replace(old2, old2 + '\n    invoke-static {p0}, Lorg/navitproject/navit/RxHook;->gfx(Ljava/lang/Object;)V\n')
gf.write_text(t)
print('alt boşluk kancası eklendi')
