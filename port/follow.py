# v2026.12.30
"""follow.py [APP...]: brings the iPhone versions up to the apps' newest code, as far as it fits.

For each app that has moved on since apps/at.json (or each named): fetches it into fetched/APP, says which rules of
apps/APP/app.py find nothing in it, readies it, compiles it for the iPhone and tries its patterns. One that comes through
is named in apps/at.json; what stands in another's way is told, and kept in fetched/APP.txt."""
import glob
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
os.chdir(os.path.dirname(HERE))
sys.path.insert(0, HERE)
import port  # noqa: E402


def run(*args, **more):
    return subprocess.run(args, text=True, capture_output=True, **more)


def branch(app):
    return 'main' if app == 'kuetv' else app


def newest(apps):
    """The newest commit of each app. Tags go by the same names as the branches, so each is asked for in full."""
    said = run('git', 'ls-remote', 'origin', *(f'refs/heads/{branch(a)}' for a in apps))
    if said.returncode:
        sys.exit(said.stderr)
    heads = {ref.split('/')[-1]: sha for sha, ref in (l.split('\t') for l in said.stdout.splitlines())}
    return {a: heads[branch(a)] for a in apps}


def fetched(app, commit):
    """Its code at that commit, in fetched/APP."""
    to = os.path.abspath(f'fetched/{app}')
    got = run('git', 'fetch', '-q', 'origin', f'refs/heads/{branch(app)}')
    if got.returncode:
        sys.exit(got.stderr)
    if os.path.isdir(to):
        run('git', '-C', to, 'checkout', '-q', '--detach', '--force', commit)
    else:
        run('git', 'worktree', 'prune')
        run('git', 'worktree', 'add', '-q', '--detach', to, commit)
    now = run('git', '-C', to, 'rev-parse', 'HEAD').stdout.strip()
    if now != commit:
        sys.exit(f'{app}: could not fetch {commit}')
    return to


def one(text, edit, name, told):
    """[text] with one rule carried out, and in [told] what of it found nothing."""
    if callable(edit):
        cells = dict(zip(edit.__code__.co_freevars, [c.cell_contents for c in edit.__closure__ or ()]))
        kind = edit.__qualname__.split('.')[0]
        parts = cells.get('names') or cells.get('starts')
        for p in parts or [None]:
            try:
                text = (getattr(port, kind)(p) if parts else edit)(text)
            except (SystemExit, Exception) as why:
                told.append(f'{name}: {kind} {p or ""}: {why}')
        return text
    old, new = edit
    after, n = old.subn(new, text) if hasattr(old, 'sub') else (text.replace(old, new), text.count(old))
    if not n:
        told.append(f'{name}: nothing for {(old.pattern if hasattr(old, "sub") else old)[:230]!r}')
    return after


def stale(app, source):
    """The rules that find nothing in the newest code, all at once: port.py stops at the first."""
    said, told = port.settings(app), []
    files = {os.path.basename(f): open(f, encoding='utf8').read()
             for f in glob.glob(source + '/app/src/main/java/**/*.kt', recursive=True)}
    for name, edits in said['edits'].items():
        if name not in files:
            told.append(f'{name}: the file is gone')
            continue
        for edit in edits:
            files[name] = one(files[name], edit, name, told)
    return told + [f'skip: {s}.kt is gone' for s in said['skip'] if s + '.kt' not in files]


def faults(app, source):
    """What keeps it from building, or nothing."""
    told = stale(app, source)
    if told:
        return ['Rules that find nothing:'] + told
    ready = run(sys.executable, 'port/port.py', app, source)
    if ready.returncode:
        return ['Readying it:'] + (ready.stdout + ready.stderr).strip().splitlines()[-12:]
    built = run('./gradlew', '-I', 'port/mirror.gradle', ':entry:compileKotlinIosX64', f'-Papp={app}', '--console=plain',
                '-Dorg.gradle.jvmargs=-Xmx4500m')
    if built.returncode:
        words = (built.stdout + built.stderr).splitlines()
        errors = sorted({re.sub(r'file://\S*/kotlin/', '', w) for w in words if w.startswith('e: ')})
        return [f'{len(errors)} faults:'] + errors if errors else ['The build:'] + words[-25:]
    run(sys.executable, 'port/patterns.py', app)
    kit = sorted(glob.glob(os.path.expanduser('~/.konan/kotlin-native-prebuilt-linux-x86_64-*/bin/kotlinc-native')))[-1]
    made = run(kit, f'made/{app}/patterns.kt', '-o', f'made/{app}/patterns', '-target', 'linux_x64')
    if made.returncode:
        return ['Its patterns:'] + (made.stdout + made.stderr).splitlines()[-15:]
    tried = run(f'made/{app}/patterns.kexe')
    for f in glob.glob(f'made/{app}/patterns.*'):
        os.remove(f)
    return ['Its patterns:'] + tried.stdout.splitlines() if tried.returncode else []


def main():
    at = json.load(open('apps/at.json'))
    heads = newest(sorted(at))
    moved = sys.argv[1:] or [a for a in sorted(at) if heads[a] != at[a]]
    if not moved:
        print('Every iPhone version has its app\'s newest code.')
        return
    os.makedirs('fetched', exist_ok=True)
    print('To bring up to date:', ' '.join(moved), flush=True)
    stuck = []
    for app in moved:
        source = fetched(app, heads[app])
        what = run('git', '-C', source, 'log', '--format=%h %s', f'{at[app]}..{heads[app]}').stdout.strip()
        print(f'\n== {app}\n{what}', flush=True)
        wrong = faults(app, source)
        note = f'fetched/{app}.txt'
        if wrong:
            stuck.append(app)
            open(note, 'w').write('\n'.join(wrong) + '\n')
            print('\n'.join(w[:260] for w in wrong[:60]) + (f'\n… all in {note}' if len(wrong) > 60 else ''), flush=True)
            continue
        if os.path.exists(note):
            os.remove(note)
        at[app] = heads[app]
        open('apps/at.json', 'w').write(json.dumps(at, indent=2) + '\n')
        print('It builds for the iPhone: named in apps/at.json.', flush=True)
    print('\nStill to fit: ' + ' '.join(stuck) if stuck else '\nAll fit.')
    sys.exit(1 if stuck else 0)


main()
