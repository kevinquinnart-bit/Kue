#!/usr/bin/env python3
# v2026.12.25
"""pictures.py FOLDER

Writes FOLDER/README.md: each app with a row of its pictures, whether its check passed, and a link to the rest."""
import os
import re
import sys

NAMES = {'kuetv': 'KueTV'}
ORDER = ['kuesounds', 'kuetv', 'kuephone', 'kuephotos', 'kuevault', 'kuehome', 'kuecar', 'kuebooks', 'kuemoney', 'kuehealth',
         'kuetools', 'kuego', 'kuediary']
ACROSS = 4


def shots(folder):
    """The pictures worth showing first, in the order they were taken."""
    all_ = [n for n in os.listdir(folder) if n.endswith('.png') and not re.match(r'first|missing|still|home-', n)]
    return sorted(all_, key=lambda n: [int(x) for x in re.findall(r'\d+', n)] + [n.count('-')])


def different(folder, names):
    """[names] without two the same."""
    seen, out = set(), []
    for n in names:
        kind = os.path.getsize(os.path.join(folder, n))
        if kind not in seen:
            seen.add(kind)
            out.append(n)
    return out


def main():
    top = sys.argv[1]
    lines = ['# The Kue apps on a simulated iPhone', '', 'Tap an app\'s name for all its pictures.', '']
    for app in [a for a in ORDER if os.path.isdir(os.path.join(top, a))]:
        folder = os.path.join(top, app)
        name = NAMES.get(app, 'Kue' + app[3:].capitalize())
        said = os.path.join(folder, 'checks.txt')
        passed = os.path.isfile(said) and re.search(r'Test Case.* passed', open(said, errors='replace').read())
        lines += [f'## [{name}]({app})', '', 'Went through its pages.' if passed else 'Stopped part way through its pages.']
        if os.path.isfile(os.path.join(folder, 'device.txt')):
            lines[-1] += ' Builds for a real iPhone.'
        some = different(folder, shots(folder))
        step = max(1, len(some) // ACROSS)
        row = some[::step][:ACROSS]
        lines += ['', ' '.join(f'<img src="{app}/{n}" width="24%" alt="{name}">' for n in row), '']
    open(os.path.join(top, 'README.md'), 'w', encoding='utf-8').write('\n'.join(lines))


if __name__ == '__main__':
    main()
