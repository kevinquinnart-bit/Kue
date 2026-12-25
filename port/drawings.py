# v2026.12.25
"""Turns Android's drawing files into the same drawings in Kotlin, and into an app's icon."""
import re, sys
import xml.etree.ElementTree as ET

A = '{http://schemas.android.com/apk/res/android}'
HEAD = '''package kue.drawn

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

'''


def number(text, other=0.0):
    return float(re.sub(r'(dp|dip|px|sp)$', '', text)) if text else other


def colour(text):
    if not text or text == '#00000000' or text == '@android:color/transparent': return None
    if text == '@android:color/white': text = '#FFFFFF'
    if text == '@android:color/black': text = '#000000'
    h = text.lstrip('#')
    if len(h) == 3: h = ''.join(c * 2 for c in h)
    if len(h) == 6: h = 'FF' + h
    return h.upper()


def fill(node, name):
    """The colour or the shades of one of a path's two paints."""
    plain = colour(node.get(A + name))
    if plain: return f'SolidColor(Color(0x{plain}))'
    for a in node:
        if a.get('name') != 'android:' + name: continue
        g = a[0]
        stops = [(number(i.get(A + 'offset')), colour(i.get(A + 'color'))) for i in g]
        if not stops:
            stops = [(0.0, colour(g.get(A + 'startColor')))] + ([(0.5, colour(g.get(A + 'centerColor')))] if g.get(A + 'centerColor') else []) + [(1.0, colour(g.get(A + 'endColor')))]
        shades = ', '.join(f'{o}f to Color(0x{c or "00000000"})' for o, c in stops)
        if g.get(A + 'type', 'linear') == 'radial':
            return f'Brush.radialGradient({shades}, center = Offset({number(g.get(A + "centerX"))}f, {number(g.get(A + "centerY"))}f), radius = {number(g.get(A + "gradientRadius"))}f)'
        return (f'Brush.linearGradient({shades}, start = Offset({number(g.get(A + "startX"))}f, {number(g.get(A + "startY"))}f), '
                f'end = Offset({number(g.get(A + "endX"))}f, {number(g.get(A + "endY"))}f))')
    return None


def kotlin(path, name):
    root = ET.parse(path).getroot()
    if root.tag != 'vector': return None
    out = [f'fun {name}(): ImageVector =', '    ImageVector.Builder(',
           f'        "{name}", {number(root.get(A + "width"))}f.dp, {number(root.get(A + "height"))}f.dp, '
           f'{number(root.get(A + "viewportWidth"))}f, {number(root.get(A + "viewportHeight"))}f)', '        .apply {']

    def walk(node):
        # A clip in a group cuts what follows it there.
        clip = next((c for c in node if c.tag == 'clip-path'), None)
        g = {k: number(node.get(A + k), d) for k, d in (('rotation', 0.0), ('pivotX', 0.0), ('pivotY', 0.0), ('scaleX', 1.0), ('scaleY', 1.0), ('translateX', 0.0), ('translateY', 0.0))}
        inner = node.tag == 'group'
        if inner:
            cut = f', clipPathData = addPathNodes("{clip.get(A + "pathData")}")' if clip is not None else ''
            out.append(f'addGroup("", {g["rotation"]}f, {g["pivotX"]}f, {g["pivotY"]}f, {g["scaleX"]}f, {g["scaleY"]}f, {g["translateX"]}f, {g["translateY"]}f{cut})')
        for c in node:
            if c.tag == 'group': walk(c)
            elif c.tag == 'path':
                parts = [f'addPathNodes("{c.get(A + "pathData")}")']
                if c.get(A + 'fillType') == 'evenOdd': parts.append('pathFillType = PathFillType.EvenOdd')
                f, s = fill(c, 'fillColor'), fill(c, 'strokeColor')
                if f: parts.append('fill = ' + f)
                if c.get(A + 'fillAlpha'): parts.append(f'fillAlpha = {number(c.get(A + "fillAlpha"))}f')
                if s:
                    parts.append('stroke = ' + s)
                    parts.append(f'strokeLineWidth = {number(c.get(A + "strokeWidth"))}f')
                    if c.get(A + 'strokeAlpha'): parts.append(f'strokeAlpha = {number(c.get(A + "strokeAlpha"))}f')
                    if c.get(A + 'strokeLineCap', 'butt') != 'butt': parts.append(f'strokeLineCap = StrokeCap.{c.get(A + "strokeLineCap").capitalize()}')
                    if c.get(A + 'strokeLineJoin', 'miter') != 'miter': parts.append(f'strokeLineJoin = StrokeJoin.{c.get(A + "strokeLineJoin").capitalize()}')
                for k, v in (('trimPathStart', 0), ('trimPathEnd', 1), ('trimPathOffset', 0)):
                    if c.get(A + k): parts.append(f'{k} = {number(c.get(A + k))}f')
                out.append('addPath(' + ', '.join(parts) + ')')
        if inner: out.append('clearGroup()')

    walk(root)
    return '\n'.join(out) + '\n        }\n        .build()'


def svg(paths, box):
    """The drawings laid one over another, as one picture: BOX is the part of the 108 by 108 square that is kept."""
    out, n = [], [0]

    def paint(node, name):
        c = colour(node.get(A + name))
        if c: return f'#{c[2:]}', int(c[:2], 16) / 255
        for a in node:
            if a.get('name') != 'android:' + name: continue
            g = a[0]
            n[0] += 1
            stops = [(number(i.get(A + 'offset')), colour(i.get(A + 'color'))) for i in g] or \
                [(0.0, colour(g.get(A + 'startColor'))), (1.0, colour(g.get(A + 'endColor')))]
            body = ''.join(f'<stop offset="{o}" stop-color="#{c[2:]}" stop-opacity="{int(c[:2], 16) / 255}"/>' for o, c in stops)
            if g.get(A + 'type', 'linear') == 'radial':
                out.append(f'<radialGradient id="g{n[0]}" gradientUnits="userSpaceOnUse" cx="{g.get(A + "centerX")}" cy="{g.get(A + "centerY")}" r="{g.get(A + "gradientRadius")}">{body}</radialGradient>')
            else:
                out.append(f'<linearGradient id="g{n[0]}" gradientUnits="userSpaceOnUse" x1="{g.get(A + "startX")}" y1="{g.get(A + "startY")}" x2="{g.get(A + "endX")}" y2="{g.get(A + "endY")}">{body}</linearGradient>')
            return f'url(#g{n[0]})', 1
        return None

    def walk(node):
        if node.tag == 'group':
            t = lambda k, d=0.0: number(node.get(A + k), d)
            px, py = t('pivotX'), t('pivotY')
            clip = next((c for c in node if c.tag == 'clip-path'), None)
            cut = ''
            if clip is not None:
                n[0] += 1
                out.append(f'<clipPath id="c{n[0]}"><path d="{clip.get(A + "pathData")}"/></clipPath>')
                cut = f' clip-path="url(#c{n[0]})"'
            out.append(f'<g transform="translate({t("translateX") + px} {t("translateY") + py}) rotate({t("rotation")}) scale({t("scaleX", 1.0)} {t("scaleY", 1.0)}) translate({-px} {-py})"{cut}>')
        for c in node:
            if c.tag == 'group': walk(c)
            elif c.tag == 'path':
                f, s = paint(c, 'fillColor'), paint(c, 'strokeColor')
                rule = ' fill-rule="evenodd"' if c.get(A + 'fillType') == 'evenOdd' else ''
                a = f' fill="{f[0]}" fill-opacity="{f[1] * number(c.get(A + "fillAlpha"), 1.0)}"' if f else ' fill="none"'
                if s: a += (f' stroke="{s[0]}" stroke-opacity="{s[1]}" stroke-width="{c.get(A + "strokeWidth", "0")}" '
                            f'stroke-linecap="{c.get(A + "strokeLineCap", "butt")}" stroke-linejoin="{c.get(A + "strokeLineJoin", "miter")}"')
                out.append(f'<path d="{c.get(A + "pathData")}"{a}{rule}/>')
        if node.tag == 'group': out.append('</g>')

    for p in paths: walk(ET.parse(p).getroot())
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{box[0]} {box[1]} {box[2]} {box[3]}" width="1024" height="1024">' + ''.join(out) + '</svg>'


if __name__ == '__main__':
    # drawings.py OUT.png BACK.xml FORE.xml: an app's icon, 1024 by 1024. A phone shows the middle 72 of the 108.
    import cairosvg
    cairosvg.svg2png(bytestring=svg(sys.argv[2:], (18, 18, 72, 72)).encode(), write_to=sys.argv[1], output_width=1024, output_height=1024)
