#!/usr/bin/env python3
"""
MainActivity'den bir üye bloğunu yeni bir sınıfa taşır, sonra javac hatalarına bakarak
referansları düzeltir ("a." ya da "<alan>." ekler, gerekirse private'ı kaldırır).
Davranış değişmez; sadece kodun yeri değişir.

Kullanım: extract.py <SınıfAdı> <alanAdı> <başlangıç satırı> <bitiş satırı> [hariç_baş-hariç_son ...]
"""
import re, subprocess, sys, os

SRC = 'src/tr/rx300/launcher'
MAIN = f'{SRC}/MainActivity.java'
CP = os.path.expanduser(os.environ.get('RX_TOOLS', '~/.rx-tools')) + '/android.jar:'build/aar/vosk/classes.jar:build/aar/jna/classes.jar'


def javac():
    os.makedirs('/tmp/exc', exist_ok=True)
    r = subprocess.run(['javac', '-source', '8', '-target', '8', '-nowarn', '-encoding', 'UTF-8', '-Xmaxerrs', '1000',
                        '-cp', CP, '-d', '/tmp/exc'] + [f'{SRC}/{f}' for f in os.listdir(SRC) if f.endswith('.java')],
                       capture_output=True, text=True, env={**os.environ, 'JAVA_TOOL_OPTIONS': '', '_JAVA_OPTIONS': ''})
    return r.stderr


def main():
    cls, field, a, b = sys.argv[1], sys.argv[2], int(sys.argv[3]), int(sys.argv[4])
    if a == 0:  # devam: sadece düzeltme döngüsü
        names = set(re.findall(r'^    (?:[\w<>\[\],.]+\s+)*?(\w+)\s*(?:\(|=|;|,)', open(f'{SRC}/{cls}.java').read(), re.M))
        return fixloop(cls, field, names)
    excl = [tuple(map(int, x.split('-'))) for x in sys.argv[5:]]
    lines = open(MAIN).read().split('\n')
    keep, moved = [], []
    for i, l in enumerate(lines, 1):
        if a <= i <= b and not any(x <= i <= y for x, y in excl):
            moved.append(l)
        else:
            keep.append(l)
    body = '\n'.join(moved)
    body = body.replace('MainActivity.this', 'a')
    body = re.sub(r'\bnew (\w[\w.]*)\(this\b', r'new \1(a', body)
    body = re.sub(r'(Toast\.makeText|Intent)\(this\b', r'\1(a', body)
    # yeni sınıfın kendi üye adları (MainActivity'de bunlara field. eklenecek)
    names = set(re.findall(r'^    (?:[\w<>\[\],.]+\s+)*?(\w+)\s*(?:\(|=|;|,)', body, re.M))
    names |= set(re.findall(r'^    (?:\w+\s+)*(?:class|interface)\s+(\w+)', body, re.M))
    names -= {'if', 'for', 'while', 'switch', 'return', 'new', 'final', 'static', 'private', 'public', 'void', 'int', 'boolean'}
    imports = [l for l in lines if l.startswith('import ')]
    out = f'''package tr.rx300.launcher;

{chr(10).join(imports)}

/** MainActivity'den ayrıldı (davranış aynı). */
final class {cls} {{
    final MainActivity a;

    {cls}(MainActivity a) {{
        this.a = a;
    }}

{body}
}}
'''
    open(f'{SRC}/{cls}.java', 'w').write(out)
    # MainActivity'ye alanı ekle: sınıf gövdesinin başına
    keep_s = '\n'.join(keep)
    i = keep_s.index('{', keep_s.index('public class MainActivity')) + 1
    keep_s = keep_s[:i] + f'\n    final {cls} {field} = new {cls}(this);' + keep_s[i:]
    open(MAIN, 'w').write(keep_s)

    fixloop(cls, field, names)


def fixloop(cls, field, names):
    for it in range(60):
        err = javac()
        if 'error' not in err:
            print(f'{cls}: derlendi ({it} tur)')
            return
        fixes = {}
        priv = set()
        blocks = re.split(r'\n(?=src/)', err)
        for blk in blocks:
            m = re.match(r'(src/[\w/]+\.java):(\d+): error: (.*)', blk)
            if not m:
                continue
            path, ln, msg = m.group(1), int(m.group(2)), m.group(3)
            bl = blk.split('\n')
            caret = next((x.index('^') for x in bl[1:4] if x.strip() == '^'), None)
            pm = re.search(r'(\w+)(?:\([^)]*\))? has private access in (\w+)', msg)
            if pm:
                priv.add((pm.group(2), pm.group(1)))
                continue
            if 'cannot be converted to Context' in msg and caret is not None:
                L = open(path).read().split('\n')
                t = L[ln - 1]
                if t[caret:caret + 4] == 'this':
                    L[ln - 1] = t[:caret] + 'a' + t[caret + 4:]
                    open(path, 'w').write('\n'.join(L))
                    fixes.setdefault(('', 0), set())
                continue
            if 'cannot find symbol' in msg and caret is not None:
                sym = re.search(r'symbol:\s+(?:variable|method|class) (\w+)', blk)
                if not sym:
                    continue
                s = sym.group(1)
                L0 = open(path).read().split('\n')[ln - 1]
                if caret < len(L0) and L0[caret] == '.':
                    # "x.uye" seçimi: üye taşındıysa "x.<alan>.uye" yap
                    if s in names:
                        fixes.setdefault((path, ln), set()).add((caret + 1, field + '.'))
                elif path.endswith('MainActivity.java'):
                    if s in names:
                        fixes.setdefault((path, ln), set()).add((caret, field + '.'))
                elif path.endswith(cls + '.java'):
                    fixes.setdefault((path, ln), set()).add((caret, 'a.'))
                elif s in names:
                    fixes.setdefault((path, ln), set()).add((caret, field + '.'))
        if not fixes and not priv:
            print(err[:3000])
            sys.exit(f'{cls}: otomatik düzeltilemedi')
        for (path, ln), ins in fixes.items():
            if not path:
                continue
            L = open(path).read().split('\n')
            t = L[ln - 1]
            for c, pre in sorted(ins, reverse=True):
                if t[c:c + len(pre)] != pre and not t[:c].endswith('.'):
                    t = t[:c] + pre + t[c:]
            L[ln - 1] = t
            open(path, 'w').write('\n'.join(L))
        for owner, p in priv:
            fp = f'{SRC}/{owner}.java'
            if not os.path.exists(fp):
                continue
            s = open(fp).read()
            s = re.sub(r'(\n\s+)private ((?:static |final |volatile )*[\w<>\[\],. ]+?\b%s\b)' % re.escape(p), r'\1\2', s)
            open(fp, 'w').write(s)
    sys.exit(f'{cls}: 60 turda bitmedi')


if __name__ == '__main__':
    main()
