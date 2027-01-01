#!/usr/bin/env python3
# v2027.01.01
"""port.py APP SOURCE

Makes a Kue app's own code ready to build for the iPhone. APP is the app's short name (kuecar) and SOURCE a copy of its
branch. The result goes in made/APP: the code, its drawings, fonts and files, and the Xcode project's settings.

The app's code is used as it is. What an iPhone does another way is replaced by the files in apps/all and apps/APP, and
the few lines that name something only Android has are changed by the rules here and by the edits in apps/APP/app.py.
"""
import json, os, re, shutil, sys
import xml.etree.ElementTree as ET
import drawings

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHARED_SKIP = {'Updates.kt', 'KueUpdate.kt', 'UpdateOffer.kt', 'KuePanelProvider.kt'}
IMPORTS = {
    'androidx.compose.ui.text.font.Font': 'kue.base.Font',
    'androidx.compose.foundation.isSystemInDarkTheme': 'kue.base.isSystemInDarkTheme',
    'android.view.ViewGroup.LayoutParams.MATCH_PARENT': 'android.view.ViewGroup.LayoutParams.Companion.MATCH_PARENT',
    'androidx.compose.ui.graphics.nativeCanvas': 'android.graphics.nativeCanvas',
    'androidx.compose.ui.window.Dialog': 'kue.base.Dialog',
    'androidx.compose.ui.window.Popup': 'kue.base.Popup',
    'kotlin.concurrent.thread': 'kue.base.thread',
    'kotlin.io.use': None,
    'com.google.gson.reflect.TypeToken': 'com.google.gson.reflect.*',
    'androidx.lifecycle.lifecycleScope': 'androidx.lifecycle.lifecycleScope',
}


# Words that name Android, in every app.
WORDS = [
    ('"Android " +', '"iOS " +'),
    ("Android's own backup", "The iPhone's own backup"),
    ("by The iPhone's own backup", "by the iPhone's own backup"),
    ("in The iPhone's own backup", "in the iPhone's own backup"),
    ("so The iPhone's own backup", "so the iPhone's own backup"),
    (re.compile(r'java\.lang\.Long\.bitCount\(([^()]*)\)'), r'(\1).countOneBits()'),
    (re.compile(r'java\.lang\.Long\.toString\((.+?), (\d+)\)'), r'(\1).toString(\2)'),
    (re.compile(r'\.getParcelableExtra<(\w+)>\(([^()]*)\)'), r'.getParcelableExtra(\2, \1::class.java)'),
    # The number of the version comes with the app here, so it isn't known as the code is built.
    (re.compile(r'\bconst val (\w+) = BuildConfig\.VERSION'), r'val \1 = BuildConfig.VERSION'),
    ('object : LinkedHashMap<', 'object : java.util.ForgettingMap<'),
    ("Fingerprint, face or your phone's PIN", "Face ID, Touch ID or your passcode"),
    ("Lock with fingerprint, face or PIN", "Lock with Face ID, Touch ID or passcode"),
    ("Your phone's own PIN always works too.", "Your passcode always works too."),
    ("Set up a fingerprint, face or screen lock on the phone first", "Set a passcode on the iPhone first"),
    # The App Store brings new versions, so a search of the settings finds nothing about fetching them.
    (re.compile(r'\n *KueSettings\.Place\("help", "Help and about", "Version and updates", "(?:Check for updates|Auto update)"\),'), ''),
]


def cut(start, end):
    """An edit: everything from START up to END, which stays, goes."""
    return re.compile(re.escape(start) + '.*?(?=' + re.escape(end) + ')', re.S)


def drop(*names):
    """Edits: the lines that ask for these by their whole names go."""
    return [(re.compile(r'import ' + re.escape(n) + r'\n'), '') for n in names]


def reach(text, at):
    """Where the function, object or class whose line starts at AT ends."""
    gap = len(text[at:]) - len(text[at:].lstrip(' '))
    i = at + gap
    while True:
        c = text[i]
        if c in '(<[' and (c != '<' or re.match(r'<[\w ,:<>?.*]+>', text[i:])):
            i = closing(text, i) + 1
        elif c == '{':
            return text.index('\n', closing(text, i)) + 1
        elif c == '=' or c == '\n':
            break
        else:
            i += 1
    # An expression: it runs on over the lines set deeper than its own, and those that only close or carry it on.
    while i < len(text):
        c = text[i]
        if c in '([{':
            i = closing(text, i)
        elif c == '"':
            i = past(text, i)
        elif text.startswith('//', i):
            i = text.index('\n', i) - 1
        elif c == '\n':
            line = text[i + 1:text.find('\n', i + 1) if '\n' in text[i + 1:] else len(text)]
            deep = len(line) - len(line.lstrip(' '))
            if not line.strip() or deep < gap or deep == gap and line.strip()[0] not in '.?)}]':
                return i + 1
        i += 1
    return i


def past(text, at):
    """The last mark of the words in quotes that start at AT."""
    if text.startswith('"""', at):
        return text.index('"""', at + 3) + 2
    i = at + 1
    while text[i] != '"':
        if text[i] == '\\':
            i += 1
        elif text.startswith('${', i):
            i = closing(text, i + 1)
        i += 1
    return i


def start(text, at):
    """The start of the line at AT, or of the notes and marks that stand over it."""
    at = text.rindex('\n', 0, at) + 1
    while True:
        above = text.rfind('\n', 0, at - 1) + 1
        line = text[above:at].strip()
        if line.startswith('@') or line.startswith('//'):
            at = above
        elif line.endswith('*/'):
            at = text.rindex('\n', 0, text.rindex('/*', 0, at)) + 1
        else:
            return at


def named(text, name):
    """Where the line of the object, class, function or value called NAME starts: the outermost, when there are more.
    "Inside.name" looks in the object or class called Inside alone."""
    low, high = 0, len(text)
    if '.' in name:
        inside, name = name.split('.')
        low = named(text, inside)
        high = reach(text, low)
    kinds = r'(?:(?:internal|private|data|override|suspend|open|const|lateinit|inline|abstract) )*(?:object|class|interface|fun|val|var)'
    all = list(re.finditer(r'(?m)^( *)' + kinds + r'\s+(?:[\w.<>?]+\.)?' + re.escape(name) + r'\b', text))
    all = [m for m in all if low <= m.start() < high]
    if not all:
        sys.exit(f'nothing called {name}')
    return min(all, key=lambda m: len(m.group(1))).start()


def without(*names):
    """An edit: the objects, classes and functions of these names go, with their notes."""
    def go(text):
        for n in names:
            at = named(text, n)
            text = text[:start(text, at + 1)] + text[reach(text, at):].lstrip('\n')
        return text
    return go


def instead(name, new):
    """An edit: the object, class or function of this name is NEW instead; its notes stay."""
    def go(text):
        at = named(text, name)
        return text[:at] + new.strip('\n') + '\n' + text[reach(text, at):]
    return go


def gone(*starts):
    """An edit: each statement that starts so goes: a call, with the block after it and any "if" it starts with."""
    def go(text):
        for s in starts:
            if hasattr(s, 'search'):
                m = s.search(text)
                at = m.start() if m else -1
            else:
                at = text.find(s)
            if at < 0:
                sys.exit(f'nothing starts {s!r}')
            i = at
            while text.startswith('if (', i):
                i = closing(text, i + 3) + 1
                i += len(text[i:]) - len(text[i:].lstrip())
            if text[i] != '{':
                i = closing(text, text.index('(', i)) + 1
            if re.match(r' *\{', text[i:]):
                i = closing(text, text.index('{', i)) + 1
            begin = text.rindex('\n', 0, at) + 1
            if text[begin:at].strip():
                sys.exit(f'not at the start of a line: {s!r}')
            # Notes that stood over it go too.
            while re.match(r' *//', text[text.rfind('\n', 0, begin - 1) + 1:begin]):
                begin = text.rfind('\n', 0, begin - 1) + 1
            text = text[:begin] + text[i:].lstrip(' ').removeprefix('\n')
        return text
    return go


def quiet(text, notices):
    """An app whose only notice is that a new one of it is on has none here: the App Store sees to that. NOTICES are the
    words for what an app's own are for, where it names only that one."""
    text = re.sub(r', and when a new Kue\w+ is on\."', '."', text)
    m = re.search(r'KueSettings\.Toggle\("Notices", "When a new (Kue\w+) is on\."', text)
    if not m:
        return text
    if notices:
        return text.replace(f'"When a new {m.group(1)} is on."', json.dumps(notices, ensure_ascii=False))
    end = closing(text, text.index('{', closing(text, text.index('(', m.start())))) + 1
    text = text[:m.start()] + f'KueSettings.Note("{m.group(1)} sends no notices.", look)' + text[end:]
    return text.replace('"Notices: " + if (allowed) "on" else "off"', '"None sent"')


def settings(app):
    """What apps/APP/app.py says about the app."""
    said = dict(name=app, page=0xFF0E1626, light=False, skip=[], edits={}, saved=[], unkept=[], notices='', parts=[], plist={}, colour='#0E1626',
                activity='MainActivity', application=None, everywhere=[], keep=[], background=[], schemes=[], queries=[],
                frameworks=[], libraries=[], entitlements={}, files=[], swift=[], packages=[], fetched={}, given=[], unpacked=[],
                cut=cut, drop=drop, without=without, instead=instead, gone=gone, re=re)
    path = os.path.join(HERE, 'apps', app, 'app.py')
    if os.path.exists(path):
        exec(compile(open(path, encoding='utf-8').read(), path, 'exec'), said)
    return said


def closing(text, at):
    """Where the bracket opened at AT closes, passing over words in quotes and notes."""
    pairs = {'(': ')', '{': '}', '[': ']', '<': '>'}
    left, right = text[at], pairs[text[at]]
    deep, i = 0, at
    while i < len(text):
        c = text[i]
        if text.startswith('"""', i):
            i = text.index('"""', i + 3) + 3
            continue
        if c == '"':
            i += 1
            while text[i] != '"':
                if text[i] == '\\':
                    i += 1
                elif text.startswith('${', i):
                    i = closing(text, i + 1)
                i += 1
        elif c == "'":
            i += 2 if text[i + 1] == '\\' else 1
            while text[i] != "'":
                i += 1
        elif text.startswith('//', i):
            i = text.index('\n', i)
        elif text.startswith('/*', i):
            i = text.index('*/', i) + 1
        elif c == left:
            deep += 1
        elif c == right:
            deep -= 1
            if deep == 0:
                return i
        i += 1
    raise ValueError('no close')


def locked(text):
    """@Synchronized: the whole of the function inside a lock on what it belongs to."""
    while True:
        m = re.search(r'@Synchronized\s+', text)
        if not m:
            return text
        text = text[:m.start()] + text[m.end():]
        i = text.index('fun ', m.start())
        i = text.index('(', i)
        i = closing(text, i) + 1
        while text[i] not in '={':
            i = closing(text, i) + 1 if text[i] in '(<' else i + 1
        if text[i] == '{':
            end = closing(text, i)
            text = text[:i + 1] + ' synchronized(this) {' + text[i + 1:end] + '} ' + text[end:]
        else:
            # An expression runs to the next line that starts something new at its own depth.
            start = i + 1
            line = text.rindex('\n', 0, m.start()) + 1
            depth = len(text[line:]) - len(text[line:].lstrip(' '))
            j = start
            while True:
                n = text.find('\n', j)
                if n < 0:
                    n = len(text)
                    break
                rest = text[n + 1:]
                gap = len(rest) - len(rest.lstrip(' '))
                if rest.startswith('\n') or rest.lstrip(' ').startswith('}') and gap <= depth or gap <= depth and rest.strip():
                    body = text[start:n]
                    if body.count('{') == body.count('}') and body.count('(') == body.count(')') and body.strip():
                        break
                j = n + 1
            text = text[:start] + ' synchronized(this) {' + text[start:n] + ' }' + text[n:]


def lists(text):
    """A list kept as JSON is asked for as a row of its kind on Android, and as a list of it here."""
    at = 0
    while True:
        m = re.compile(r'\.fromJson\(').search(text, at)
        if not m:
            return text
        at = m.end()
        end = closing(text, at - 1)
        inside = text[at:end]
        k = re.search(r',\s*Array<(\w+)>::class\.java,?\s*$', inside)
        if k:
            new = f'.fromJson<List<{k.group(1)}>>(' + inside[:k.start()] + f', typeTokenOf<List<{k.group(1)}>>().type)'
            text = text[:m.start()] + new + text[end + 1:]
        elif re.match(r'\s*\.\w', text[end + 1:]):
            text = text[:end + 1] + '!!' + text[end + 1:]


def typed(text):
    """object : TypeToken<X>() {} becomes typeTokenOf<X>()."""
    while True:
        m = re.search(r'object\s*:\s*TypeToken<', text)
        if not m:
            return text
        end = closing(text, m.end() - 1)
        rest = re.match(r'\s*\(\)\s*\{\s*\}', text[end + 1:])
        text = text[:m.start()] + 'typeTokenOf<' + text[m.end():end + 1] + '()' + text[end + 1 + rest.end():]


def saved(text, names):
    """The kinds of thing kept as JSON are marked so that they can be."""
    for n in names:
        for m in re.finditer(r'(?m)^(\s*)((?:private |internal |public )?(?:data |enum )?class ' + n + r'\b)', text):
            # One of the same name made from something it doesn't keep isn't the one that is kept as JSON.
            made = re.match(r'\s*\(', text[m.end():])
            inside = text[m.end() + made.end():closing(text, m.end() + made.end() - 1)] if made else ''
            if inside.strip() and not re.search(r'\bva[lr] ', inside):
                continue
            text = text[:m.start(2)] + '@kotlinx.serialization.Serializable ' + text[m.start(2):]
            break
    return text


def unsaid(files, names):
    """Kinds of thing inside the ones kept as JSON that apps/APP/app.py forgot to name."""
    code = '\n'.join(files.values())
    own = {m.group(2) for m in re.finditer(r'\b(data |enum )?class (\w+)', code) if m.group(1) != 'enum '}
    out = set()
    for m in re.finditer(r'@kotlinx\.serialization\.Serializable (?:\w+ )*?class \w+\s*\(', code):
        inside = code[m.end():closing(code, m.end() - 1)]
        for v in re.finditer(r'\bva[lr] \w+\s*:\s*([\w<>,?. ]+)', inside):
            out |= {w for w in re.findall(r'[A-Z]\w+', v.group(1)) if w in own and w not in names}
    # And those written or read as they are: one that isn't named closes the app as it is kept.
    asked = re.findall(r'toJson\(\s*([A-Z]\w*)\(', code)
    for m in re.finditer(r'\.fromJson(?:<[^()]*?>)?\(', code):
        asked += re.findall(r'\b(\w+)>?::class\.java\s*,?\s*$', code[m.end():closing(code, m.end() - 1)])
    asked += [w for t in re.findall(r'TypeToken<([^()]*?)>\(', code) for w in re.findall(r'[A-Z]\w*', t)]
    return out | {w for w in asked if w in own and w not in names}


def pieces(text):
    """Android's code doesn't say that a missing piece of JSON is nothing at all; here it has to be said."""
    text = re.sub(r'(\["[^"]*"\]|\.get\((?:"[^"]*"|\w+)\))(\s*\.(?:as(?:String|Int|Long|Double|Float|Boolean|Json\w+)|isJson\w+)\b)', r'\1!!\2', text)
    text = re.sub(r'(\((?:\w+\.get\("[^"]*"\)(?: \?: )?)+\))(\.as\w+)', r'\1!!\2', text)
    got = r'\.getAsJson(?:Array|Object|Primitive)\((?:"[^"]*"|\w+)\)'
    text = re.sub('(' + got + r')(?=\s*\.\w|\[)', r'\1!!', text)
    text = re.sub(r'(\bfor \([^\n]*?\bin [^\n]*?' + got + r')(?=\) )', r'\1!!', text)
    # One kept under a name is there for good unless the lines after it ask whether it is.
    out, at = [], 0
    for m in re.finditer(r'(?m)^( *)va[lr] (\w+) = [^\n]*?(?:' + got + r'|\.get\("[^"]*"\))$', text):
        name, end = m.group(2), re.compile(r'(?m)^ {0,' + str(max(len(m.group(1)) - 1, 0)) + r'}\S').search(text, m.end())
        after = text[m.end():end.start() if end else len(text)]
        if re.match(r'\s*\?', after) or re.search(r'\b' + name + r'(\?\.| [!=]= null| \?:|\.orEmpty)', after):
            continue
        out.append(text[at:m.end()] + '!!')
        at = m.end()
    return ''.join(out) + text[at:]


def doors(text):
    """What a page's own script may call: an object with a few marked functions becomes a door for each by name."""
    kinds = {'String': '.orEmpty()', 'String?': '', 'Float': '?.toFloatOrNull() ?: 0f', 'Double': '?.toDoubleOrNull() ?: 0.0',
             'Int': '?.toDoubleOrNull()?.toInt() ?: 0', 'Long': '?.toDoubleOrNull()?.toLong() ?: 0L', 'Boolean': ' == "true"'}
    at = 0
    while True:
        m = re.compile(r'addJavascriptInterface\(\s*(object\s*\{)').search(text, at)
        if not m:
            return text.replace('import android.webkit.JavascriptInterface\n', '')
        start = m.end() - 1
        end = closing(text, start)
        inside, out, i = text[start + 1:end], [], 0
        while True:
            f = re.compile(r'@JavascriptInterface\s+fun (\w+)\(([^()]*)\)\s*\{').search(inside, i)
            if not f:
                break
            stop = closing(inside, f.end() - 1)
            given = [a.strip().split(': ') for a in f.group(2).split(',') if a.strip()]
            lines = ''.join(f'val {n} = said.getOrNull({k}){kinds[t]}\n' for k, (n, t) in enumerate(given))
            out.append('android.webkit.PageDoor("' + f.group(1) + '") { said ->\n' + lines + inside[f.end():stop] + '}')
            i = stop + 1
        text = text[:m.start(1)] + 'listOf(' + ',\n'.join(out) + ')' + text[end + 1:]
        at = m.end()


def patterns(text):
    """Characters named by number in a pattern, put so that an iPhone's patterns know them: they take no \\x{…}, and
    find nothing by a range of pictures or flags, or by the two halves of one, only by a list of them."""
    def one(n):
        return f'\\\\u{n:04X}' if n < 0x10000 else pair(n)

    def pair(n):
        return f'\\u{0xD800 + (n - 0x10000 >> 10):04X}\\u{0xDC00 + (n - 0x10000 & 0x3FF):04X}'

    def whole(high, low):
        return 0x10000 + (int(high, 16) - 0xD800 << 10) + int(low, 16) - 0xDC00

    def spread(a, b):
        return ''.join(map(pair, range(a, b + 1))) if a >= 0x10000 and b - a <= 64 else one(a) + '-' + one(b)

    high, low, any_one = r'\\\\u(D[89AB]\w\w)', r'\\\\u(D[C-F]\w\w)', r'\\\\x\{(\w+)\}'
    text = re.sub(rf'\[{high}\]\[{low}-{low}\]', lambda m: '[' + spread(whole(m[1], m[2]), whole(m[1], m[3])) + ']', text, flags=re.I)
    text = re.sub(high + low, lambda m: pair(whole(m[1], m[2])), text, flags=re.I)
    text = re.sub(rf'{any_one}-{any_one}', lambda m: spread(int(m[1], 16), int(m[2], 16)), text)
    text = re.sub(any_one, lambda m: one(int(m[1], 16)), text)

    # "Neither a letter nor one of these" goes wrong there too, so it is said as "no letter, and none of these".
    def neither(m):
        kinds = re.findall(r'(\\{1,2})p\{(\w+)\}', m[1])
        rest = re.sub(r'\\{1,2}p\{\w+\}', '', m[1])
        return '[' + ''.join(f'{s}P{{{k}}}&&' for s, k in kinds) + f'[^{rest}]]' if kinds and rest else m[0]

    return re.sub(r'\[\^((?:[^\[\]\\\n"]|\\\\.|\\.)+)\]', neither, text)


def ported(text, app, said, name):
    for one in said['edits'].get(name, []) + said['everywhere'] + WORDS + [lambda t: quiet(t, said['notices'])]:
        if callable(one):
            text = one(text)
            continue
        old, new = one
        if hasattr(old, 'sub'):
            text, n = old.subn(new, text)
        else:
            n = text.count(old)
            text = text.replace(old, new)
        if n == 0 and (old, new) not in said['everywhere'] + WORDS:
            sys.exit(f'{app}/{name}: nothing to change for {old!r}')
    text = re.sub(r'@(?:file:)?Jvm\w+(?:\([^)]*\))?[ \t]*\n?', '', text)
    text = re.sub(r'@Throws\([^)]*\)\s*', '', text)
    if 'com.google.gson' in text:
        text = sure(lists(pieces(text)))
    text = patterns(text)
    text = locked(text)
    text = typed(text)
    if '@JavascriptInterface' in text:
        text = doors(text)
    text = saved(text, said['saved'])
    # A drawn button has no words on it for VoiceOver to read, so its name is said here.
    text = re.sub(r'\.clickable\(((?:[^()]|\([^()]*\))*?)onClickLabel = (label|"Settings")(?=[,)])',
                  r'.named(\2).clickable(\1onClickLabel = \2', text)
    lines = []
    for line in text.split('\n'):
        m = re.match(r'import ([\w.]+)( as \w+)?$', line)
        if m and m.group(1) in IMPORTS:
            to = IMPORTS[m.group(1)]
            if to is None:
                continue
            line = 'import ' + to + ('' if to.endswith('*') else m.group(2) or '')
        lines.append(line)
    text = '\n'.join(lines)
    if 'typeTokenOf<' in text and 'com.google.gson.reflect.*' not in text:
        text = text.replace('import com.google.gson.', 'import com.google.gson.reflect.*\nimport com.google.gson.', 1)
    return reaching(text, app + '/' + name)


def reaching(text, name):
    """Android's code reaches some things without asking for them by name; here they are asked for."""
    more = ['java.lang.*', 'kotlin.concurrent.Volatile', 'kotlinx.coroutines.IO', 'kue.base.*']
    head = re.search(r'(?m)^package .*$', text)
    if not head:
        sys.exit(f'{name}: no package')
    return text[:head.end()] + '\n\n' + '\n'.join('import ' + i for i in more) + text[head.end():]


def sure(text):
    """What is read from JSON by its Type may be nothing at all. Android's code stops there with a fault it catches, and
    so it does here: !! wherever the code doesn't look after nothing itself."""
    out, at = '', 0
    for m in re.finditer(r'\.fromJson(?:<[^()]*?>)?\(', text):
        end = closing(text, m.end() - 1)
        inside, after = text[m.end():end], text[end + 1:].lstrip()
        if inside.rstrip(' ,\n').endswith('::class.java') or after.startswith(('?', '!!')):
            continue
        if not re.search(r'type(?:TokenOf<.*>\(\)\.type)?[ ,\n]*$', inside, re.S):
            continue
        before = text[text.rfind('\n', 0, text.rfind('gson', 0, m.start())) - 80:m.start()]
        if re.search(r': [\w<>, ]+\? =\s*\w+$', before):
            continue
        out += text[at:end + 1] + '!!'
        at = end + 1
    return out + text[at:]


def based():
    """The base's own code, file by file."""
    for folder, _, names in os.walk(os.path.join(HERE, 'base', 'src')):
        for n in names:
            if n.endswith('.kt'):
                yield open(os.path.join(folder, n), encoding='utf-8').read()


def declared(texts):
    """Every class and object in [texts] that stands on its own, by its whole name."""
    out = set()
    for t in texts:
        pkg = re.search(r'^package (\S+)', t, re.M)
        if pkg:
            kinds = re.findall(r'^(?:(?!private)[a-z]+ )*(?:class|object|interface) (\w+)', t, re.M)
            out |= {pkg[1] + '.' + k for k in kinds}
    return out


def main():
    app, source = sys.argv[1:3]
    said = settings(app)
    out = os.path.join(HERE, 'made', app)
    shutil.rmtree(out, ignore_errors=True)
    code = os.path.join(out, 'kotlin')
    os.makedirs(code)
    main_ = os.path.join(source, 'app', 'src', 'main')
    pkg = 'art.kquinn.' + app
    files = {}
    root = os.path.join(main_, 'java', 'art', 'kquinn', app)
    for folder, _, names in os.walk(root):
        for n in names:
            if n.endswith('.kt') and n not in SHARED_SKIP | {k + '.kt' for k in said['skip']}:
                files[os.path.relpath(os.path.join(folder, n), root)] = open(os.path.join(folder, n), encoding='utf-8').read()
    unknown = set(said['edits']) - set(files)
    if unknown:
        sys.exit(f'{app}: edits for files that are not there: {unknown}')
    files = {n: ported(t, app, said, n) for n, t in files.items()}
    left = unsaid(files, said['saved']) - set(said['unkept'])
    if left:
        sys.exit(f'{app}: kept as JSON but not named in saved: {sorted(left)}')
    # The replacements for every app and then the app's own, whose files win.
    for where in ('all', app):
        folder = os.path.join(HERE, 'apps', where, 'kotlin')
        if os.path.isdir(folder):
            for n in sorted(os.listdir(folder)):
                t = open(os.path.join(folder, n), encoding='utf-8').read()
                files[n] = reaching(t.replace('art.kquinn.kueapp', pkg), n)
    for p in said['parts']:
        folder = os.path.join(HERE, 'parts', p)
        for n in sorted(n for n in os.listdir(folder) if n.endswith('.kt')):
            files['part-' + p + '-' + n] = open(os.path.join(folder, n), encoding='utf-8').read().replace('art.kquinn.kueapp', pkg)
    twice = declared(files.values()) & declared(based())
    if twice:
        sys.exit(f'{app}: in the base already, which only the Mac would find out: {sorted(twice)}')
    for n, t in files.items():
        to = os.path.join(code, n)
        os.makedirs(os.path.dirname(to), exist_ok=True)
        open(to, 'w', encoding='utf-8').write(t)

    # Drawings, fonts, words and files, and the numbers the code calls them by
    res = os.path.join(main_, 'res')
    kept = os.path.join(out, 'files')
    ids, setup, drawn = {}, [], []
    number = 1
    for kind, folder in (('drawable', 'drawable'), ('drawable', 'drawable-nodpi'), ('font', 'font'), ('raw', 'raw')):
        path = os.path.join(res, folder)
        for n in sorted(os.listdir(path)) if os.path.isdir(path) else []:
            stem, end = os.path.splitext(n)
            ids.setdefault(kind, {})[stem] = number
            if kind == 'drawable' and end == '.xml':
                made = drawings.kotlin(os.path.join(path, n), stem)
                if made:
                    drawn.append(made)
                    setup.append(f'Res.vectors[{number}] = ::{stem}')
            elif kind == 'drawable':
                os.makedirs(os.path.join(kept, 'pictures'), exist_ok=True)
                shutil.copy(os.path.join(path, n), os.path.join(kept, 'pictures', n))
                setup.append(f'Res.pictures[{number}] = "{n}"')
            else:
                to = 'fonts' if kind == 'font' else 'raw'
                os.makedirs(os.path.join(kept, to), exist_ok=True)
                shutil.copy(os.path.join(path, n), os.path.join(kept, to, n))
                setup.append(f'Res.{to if to == "fonts" else "raws"}[{number}] = "{n}"')
            number += 1
    words = open(os.path.join(res, 'values', 'strings.xml'), encoding='utf-8').read()
    for m in re.finditer(r'<string name="(\w+)"[^>]*>(.*?)</string>', words, re.S):
        ids.setdefault('string', {})[m.group(1)] = number
        text = m.group(2).replace('&amp;', '&').replace("\\'", "'").replace('&lt;', '<').replace('&gt;', '>')
        setup.append(f'Res.strings[{number}] = ' + json.dumps(text, ensure_ascii=False).replace('$', '\\$'))
        number += 1
    if os.path.isdir(os.path.join(main_, 'assets')):
        # All but what an iPhone has no use for.
        shutil.copytree(os.path.join(main_, 'assets'), os.path.join(kept, 'assets'), ignore=lambda _, names: set(names) & set(said['unpacked']))
    r = ['package ' + pkg, '', 'object R {']
    for kind, names in ids.items():
        r += ['    object ' + kind + ' {'] + [f'        const val {n} = {i}' for n, i in names.items()] + ['    }']
    r += ['}', '', 'object BuildConfig {', '    val VERSION_NAME: String', '        get() = kue.base.Phone.version', '',
          '    val VERSION_CODE: Int', '        get() = kue.base.Phone.build', '', '    const val STORE = true',
          '    const val DEBUG = false', f'    const val APPLICATION_ID = "{pkg}"']
    r += [f'    const val {n} = ""' for n in said['given']] + ['}', '']
    open(os.path.join(code, 'R.kt'), 'w', encoding='utf-8').write('\n'.join(r))
    open(os.path.join(code, 'Drawings.kt'), 'w', encoding='utf-8').write(drawings.HEAD + '\n\n'.join(drawn) + '\n')

    # The page the iPhone opens, and how to make each of the app's receivers, services and workers
    allcode = '\n'.join(files.values())
    kinds = []
    for n, t in files.items():
        where = re.search(r'(?m)^package (.*)$', t).group(1)
        for m in re.finditer(r'(?m)^( *)(?:internal |private )?class (\w+)[^{\n]*?(?:\n[^{\n]*)*?\)?\s*:\s*(BroadcastReceiver|AppWidgetProvider|Service|MediaLibraryService|MediaSessionService|CoroutineWorker|Worker)\(', t):
            inside = ''
            if m.group(1):
                outer = [o for o in re.finditer(r'(?m)^(?:internal )?(?:object|class) (\w+)', t[:m.start()])]
                inside = outer[-1].group(1) + '.'
            full = f'{where}.{inside}{m.group(2)}'
            if m.group(3) in ('BroadcastReceiver', 'AppWidgetProvider'):
                kinds.append(f'Kinds.receivers[{full}::class] = {{ {full}() }}')
            elif m.group(3).endswith('Service'):
                kinds.append(f'Kinds.services[{full}::class] = {{ {full}() }}')
            else:
                kinds.append(f'Kinds.workers[{full}::class] = {{ c, p -> {full}(c, p) }}')
    first = said['application']
    entry = f'''package kue.app

import android.app.Application
import kue.base.Host
import kue.base.Kinds
import kue.base.Res
import kue.drawn.*
import platform.UIKit.UIViewController

object App {{
    private var awake = false

    fun wake() {{
        if (awake) return
        awake = true
        {(chr(10) + '        ').join(setup)}
        {(chr(10) + '        ').join(kinds + ['kue.parts.' + p + '()' for p in said['parts']] + said['background'])}
        Host.wake({{ {pkg + '.' + first if first else 'Application'}() }}, {{ {pkg}.{said['activity']}() }})
    }}

    fun open(): UIViewController {{
        wake()
        return Host.page(0x{said['page']:X}, {str(said['light']).lower()})
    }}
}}
'''
    open(os.path.join(code, 'App.kt'), 'w', encoding='utf-8').write(entry)
    project(app, said, out, kept, res)
    print(f'{app}: {len(files)} files, {sum(t.count(chr(10)) for t in files.values())} lines')


def held(res):
    """What shows when the app's icon is held: the app's own list, in the iPhone's words."""
    at = os.path.join(res, 'xml', 'shortcuts.xml')
    if not os.path.exists(at):
        return []
    a = '{http://schemas.android.com/apk/res/android}'
    said = {s.get('name'): s.text for s in ET.parse(os.path.join(res, 'values', 'strings.xml')).getroot().iter('string')}
    signs = {'mic': 'mic', 'plus': 'plus', 'tick': 'checkmark'}
    all = []
    for s in ET.parse(at).getroot().iter('shortcut'):
        intent = s.find('intent')
        what = {'action': intent.get(a + 'action'), **{e.get(a + 'name'): e.get(a + 'value') for e in intent.findall('extra')}}
        name, sign = s.get(a + 'shortcutShortLabel').split('/')[-1], s.get(a + 'icon').split('_')[-1]
        all.append({'UIApplicationShortcutItemType': s.get(a + 'shortcutId'), 'UIApplicationShortcutItemTitle': said[name],
                    'UIApplicationShortcutItemUserInfo': what,
                    **({'UIApplicationShortcutItemIconSymbolName': signs[sign]} if sign in signs else {})})
    return all


def project(app, said, out, kept, res):
    """The settings XcodeGen makes the Xcode project from."""
    others = [a for a in 'kuetv kuesounds kuevault kuephotos kuephone kuehome kuecar kuebooks kuemoney kuehealth kuetools kuediary kuego'.split() if a != app]
    plist = {
        'CFBundleDisplayName': said['name'],
        'CFBundleShortVersionString': '$(MARKETING_VERSION)',
        'CFBundleVersion': '$(CURRENT_PROJECT_VERSION)',
        'CFBundleURLTypes': [{'CFBundleURLName': 'art.kquinn.' + app, 'CFBundleURLSchemes': [app]}],
        'CADisableMinimumFrameDurationOnPhone': True,
        'ITSAppUsesNonExemptEncryption': False,
        'UILaunchScreen': {'UIColorName': 'Page'},
        'UISupportedInterfaceOrientations': ['UIInterfaceOrientationPortrait'],
        'UISupportedInterfaceOrientations~ipad': ['UIInterfaceOrientationPortrait', 'UIInterfaceOrientationPortraitUpsideDown',
                                                  'UIInterfaceOrientationLandscapeLeft', 'UIInterfaceOrientationLandscapeRight'],
        'UIApplicationSceneManifest': {'UIApplicationSupportsMultipleScenes': False, 'UISceneConfigurations': {
            'UIWindowSceneSessionRoleApplication': [{'UISceneConfigurationName': 'Main', 'UISceneDelegateClassName': '$(PRODUCT_MODULE_NAME).SceneDelegate'}]}},
        'BGTaskSchedulerPermittedIdentifiers': ['art.kquinn.' + app + '.work'],
        'UIBackgroundModes': ['fetch'],
    }
    if held(res):
        plist['UIApplicationShortcutItems'] = held(res)
    for p in said['parts']:
        more = json.load(open(os.path.join(HERE, 'parts', p, 'part.json'), encoding='utf-8'))
        for k, v in more.get('plist', {}).items():
            plist[k] = plist.get(k, []) + v if isinstance(v, list) else v
        said['frameworks'] += more.get('frameworks', [])
        said['entitlements'] = {**more.get('entitlements', {}), **said['entitlements']}
        said['packages'] += more.get('packages', [])
        said['files'] += ['../../parts/' + p + '/' + f for f in more.get('files', [])]
        said['swift'] += more.get('swift', [])
        said['queries'] += more.get('queries', [])
        said['fetched'].update(more.get('fetched', {}))
    # None: something a part asks for that this app has no use for.
    plist = {k: v for k, v in {**plist, **said['plist']}.items() if v is not None}
    plist['LSApplicationQueriesSchemes'] = others + ['tel', 'sms', 'mailto', 'comgooglemaps'] + said['queries']
    if len(plist['LSApplicationQueriesSchemes']) > 50:
        sys.exit(f'{app}: an iPhone lets an app ask after 50 others at most')
    json.dump(said['fetched'], open(os.path.join(out, 'fetched.json'), 'w'))
    # The Swift code's own ways in, called as the app opens.
    open(os.path.join(out, 'Doors.swift'), 'w', encoding='utf-8').write(
        'func openDoors() {\n' + ''.join('    ' + d + '()\n' for d in said['swift']) + '}\n')
    spec = {
        'name': said['name'],
        'options': {'bundleIdPrefix': 'art.kquinn', 'deploymentTarget': {'iOS': '16.0'}, 'createIntermediateGroups': True},
        'settings': {'base': {
            'SWIFT_VERSION': '5.0', 'MARKETING_VERSION': '1.0.0', 'CURRENT_PROJECT_VERSION': '1', 'TARGETED_DEVICE_FAMILY': '1,2',
            'ENABLE_USER_SCRIPT_SANDBOXING': 'NO', 'CODE_SIGN_STYLE': 'Automatic', 'DEVELOPMENT_TEAM': ''}},
        **({'packages': {k['name']: {'url': k['url'], 'from': k['from']} for k in said['packages']}} if said['packages'] else {}),
        'targets': {
            said['name']: {
                'type': 'application', 'platform': 'iOS',
                'dependencies': [{'package': k['name'], 'product': k['product']} for k in said['packages']]
                                + [{'framework': '../../fetched/' + n + '.xcframework', 'embed': True} for n in said['fetched']],
                'sources': [{'path': '../../ios/App'}, {'path': 'Assets.xcassets'}, {'path': 'Doors.swift'}]
                           + ([{'path': 'files/' + f, 'type': 'folder', 'buildPhase': 'resources'} for f in sorted(os.listdir(kept))] if os.path.isdir(kept) else [])
                           + [{'path': '../../apps/' + app + '/' + f} for f in said['files']],
                'info': {'path': 'Info.plist', 'properties': plist},
                'settings': {'base': {
                    'PRODUCT_BUNDLE_IDENTIFIER': 'art.kquinn.' + app, 'ASSETCATALOG_COMPILER_APPICON_NAME': 'AppIcon',
                    'FRAMEWORK_SEARCH_PATHS': ['$(inherited)', '$(SRCROOT)/../../entry/build/bin/$(KUE_TARGET)/$(KUE_KIND)Framework'],
                    'KUE_TARGET[sdk=iphoneos*]': 'iosArm64', 'KUE_TARGET[sdk=iphonesimulator*][arch=arm64]': 'iosSimulatorArm64',
                    'KUE_TARGET[sdk=iphonesimulator*][arch=x86_64]': 'iosX64',
                    'OTHER_LDFLAGS': ['$(inherited)', '-framework', 'KueCode', '-lsqlite3', '-lz'] + ['-l' + n for n in said['libraries']] + sum((['-framework', f] for f in said['frameworks']), [])},
                    'configs': {'Debug': {'KUE_KIND': 'debug'}, 'Release': {'KUE_KIND': 'release'}}},
                **({'entitlements': {'path': said['name'] + '.entitlements', 'properties': said['entitlements']}} if said['entitlements'] else {}),
            },
            'Checks': {
                'type': 'bundle.ui-testing', 'platform': 'iOS', 'sources': [{'path': '../../ios/Checks'}, {'path': '../../apps/' + app + '/steps.json', 'buildPhase': 'resources'}],
                'dependencies': [{'target': said['name']}],
                'settings': {'base': {'PRODUCT_BUNDLE_IDENTIFIER': 'art.kquinn.' + app + '.checks', 'GENERATE_INFOPLIST_FILE': 'YES', 'TEST_TARGET_NAME': said['name']}},
            },
        },
        'schemes': {said['name']: {'build': {'targets': {said['name']: 'all', 'Checks': ['test']}}, 'run': {'config': 'Debug'},
                                   'test': {'config': 'Debug', 'targets': ['Checks']}, 'archive': {'config': 'Release'}}},
    }
    json.dump(spec, open(os.path.join(out, 'project.json'), 'w'), indent=1)
    sets = os.path.join(out, 'Assets.xcassets')
    info = {'info': {'author': 'xcode', 'version': 1}}
    os.makedirs(os.path.join(sets, 'AppIcon.appiconset'))
    os.makedirs(os.path.join(sets, 'Page.colorset'))
    json.dump(info, open(os.path.join(sets, 'Contents.json'), 'w'))
    shutil.copy(os.path.join(HERE, 'apps', app, 'icon.png'), os.path.join(sets, 'AppIcon.appiconset', 'icon.png'))
    json.dump({'images': [{'filename': 'icon.png', 'idiom': 'universal', 'platform': 'ios', 'size': '1024x1024'}], **info},
              open(os.path.join(sets, 'AppIcon.appiconset', 'Contents.json'), 'w'))
    c = said['page']
    json.dump({'colors': [{'idiom': 'universal', 'color': {'color-space': 'srgb', 'components': {
        'red': f'0x{(c >> 16) & 255:02X}', 'green': f'0x{(c >> 8) & 255:02X}', 'blue': f'0x{c & 255:02X}', 'alpha': '1.000'}}}], **info},
              open(os.path.join(sets, 'Page.colorset', 'Contents.json'), 'w'))


if __name__ == '__main__':
    main()
