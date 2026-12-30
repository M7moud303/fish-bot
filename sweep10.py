import io, os, re

base = 'app/src/main/java/com/fishbot/ui'
pat = re.compile(r'"([^"\n]*\$\{[^}]*\}[^"\n]*)"')
words = ['مرة', 'مرات', 'خطوة', 'خطوات', 'ثانية', 'ثواني', 'دقيقة', 'دقائق', 'حدث', 'أحداث']
for root, d, fs in os.walk(base):
    for f in fs:
        if not f.endswith('.kt'):
            continue
        p = os.path.join(root, f)
        t = io.open(p, encoding='utf-8', errors='ignore').read()
        for m in pat.finditer(t):
            s = m.group(1)
            if not any(w in s for w in words):
                continue
            # skip ones that already go through the counting rules
            if re.search(r'Counts\.|Steps\.|StopWhy\.stepNumber|minutes\(', s):
                continue
            line = t[:m.start()].count('\n') + 1
            print(f.split('/')[-1] + ':' + str(line), s[:120])
