# v2026.12.30
"""sheet.py FOLDER APP: the app's pictures in FOLDER (the ios-report branch) side by side, in made/sheets/APP-1.png on."""
import glob
import os
import re
import sys

from PIL import Image, ImageDraw

WIDE, HIGH = 300, 652
folder, app = sys.argv[1:3]


def order(f):
    name = os.path.basename(f)[:-4]
    m = re.match(r'\d+(-\d+)?', name)
    return [int(x) for x in m[0].split('-')] if m else [999], name


files = sorted(glob.glob(f'{folder}/{app}/*.png'), key=order)
os.makedirs('made/sheets', exist_ok=True)
for old in glob.glob(f'made/sheets/{app}-*.png'):
    os.remove(old)
for p in range(0, len(files), 10):
    part = files[p:p + 10]
    sheet = Image.new('RGB', (WIDE * 5 + 40, (HIGH + 26) * ((len(part) + 4) // 5)), '#777')
    pen = ImageDraw.Draw(sheet)
    for i, f in enumerate(part):
        shot = Image.open(f).convert('RGB')
        shot.thumbnail((WIDE, HIGH))
        x, y = i % 5 * (WIDE + 10), i // 5 * (HIGH + 26)
        sheet.paste(shot, (x, y + 22))
        pen.text((x + 4, y + 5), os.path.basename(f)[:-4], fill='white')
    to = f'made/sheets/{app}-{p // 10 + 1}.png'
    sheet.save(to)
    print(to)
