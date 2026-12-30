# v2026.12.30
"""patterns.py APP: every pattern in made/APP that can be told as it stands goes into made/APP/patterns.kt, a little program
that tries each and says which an iPhone's Kotlin can't read. One that it can't would close the app as it opens."""
import glob
import os
import re
import sys

KNOWN = {'S', 'RegexOption', 'setOf', 'IGNORE_CASE', 'MULTILINE', 'DOT_MATCHES_ALL', 'trimIndent', 'Regex', 'escape'}


def string_end(t, i):
    if t.startswith('"""', i):
        j = t.index('"""', i + 3) + 3
        while t[j:j + 1] == '"':
            j += 1
        return j
    j = i + 1
    while t[j] != '"':
        if t[j] == '\\':
            j += 2
        elif t.startswith('${', j):
            deep, j = 1, j + 2
            while deep:
                if t[j] == '"':
                    j = string_end(t, j)
                    continue
                deep += (t[j] == '{') - (t[j] == '}')
                j += 1
        else:
            j += 1
    return j + 1


def close(t, i):
    deep = 0
    while True:
        c = t[i]
        if c == '"':
            i = string_end(t, i)
            continue
        if t.startswith('//', i):
            i = t.index('\n', i)
            continue
        if c == "'":
            i = t.index("'", i + (3 if t[i + 1] == '\\' else 2)) + 1
            continue
        deep += (c in '([{') - (c in ')]}')
        i += 1
        if deep == 0:
            return i


def names(e):
    """The names an expression asks for, in its own code and inside its strings."""
    out, inside, i = '', [], 0
    while i < len(e):
        if e[i] == '"':
            j = string_end(e, i)
            inside += [a or b for a, b in re.findall(r'(?<!\\)\$(?:\{([^}]*)\}|([A-Za-z_]\w*))', e[i:j])]
            out, i = out + ' S ', j
        else:
            out, i = out + e[i], i + 1
    return [w for w in re.findall(r'[A-Za-z_]\w*', out) if w not in KNOWN] + inside


def told(t):
    """The strings a file keeps under a name, those named once only."""
    own, twice = {}, set()
    for m in re.finditer(r'\bval (\w+)(?:: String)?\s*=\s*', t):
        if m[1] in own:
            twice.add(m[1])
        i = j = m.end()
        if t[i:i + 1] != '"':
            twice.add(m[1])
            continue
        while True:
            j = string_end(t, j)
            more = re.match(r'\s*\+\s*(?=")', t[j:])
            if not more:
                break
            j += more.end()
        # Put together with something else as the app runs: not told here.
        if re.match(r'\s*[+.]', t[j:]):
            twice.add(m[1])
        own[m[1]] = t[i:j]
    return {k: v for k, v in own.items() if k not in twice}


app = sys.argv[1]
tries = []
for f in sorted(glob.glob(f'made/{app}/kotlin/**/*.kt', recursive=True)):
    t = open(f, encoding='utf8').read()
    own = told(t)
    for m in re.finditer(r'(?<!fun )(?<!class )\bRegex\(', t):
        e = t[m.start():close(t, m.end() - 1)]
        need, todo = {}, names(e)
        while todo:
            w = todo.pop()
            if w in need:
                continue
            if w not in own:
                break
            need[w] = own[w]
            todo += names(own[w])
        else:
            first = ' '.join(f'val {k}: String by lazy {{ {v} }};' for k, v in need.items())
            line = t.count('\n', 0, m.start()) + 1
            tries.append(f'    look("{os.path.basename(f)}:{line}") {{ {first} {e} }}\n')

with open(f'made/{app}/patterns.kt', 'w', encoding='utf8') as o:
    o.write('import kotlin.system.exitProcess\n\nvar bad = 0\n\nfun look(at: String, make: () -> Regex) {\n'
            '    try {\n        make()\n    } catch (e: Throwable) {\n        bad++\n        println("::error::$at: ${e.message}")\n    }\n}\n')
    groups = [tries[i:i + 60] for i in range(0, len(tries), 60)]
    for n, g in enumerate(groups):
        o.write(f'\nfun some{n}() {{\n' + ''.join(g) + '}\n')
    o.write('\nfun main() {\n' + ''.join(f'    some{n}()\n' for n in range(len(groups))) +
            f'    println("{len(tries)} patterns tried, $bad an iPhone can\'t read")\n    if (bad > 0) exitProcess(1)\n}}\n')
