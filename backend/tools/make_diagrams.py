"""GuestCare diagrams for the submission (Dec 2026): EER (Chen / Elmasri-Navathe notation), UML use case, UML class,
the project pipeline used in the methodology, the data flow, five UML sequence diagrams and one UML activity diagram.

    python backend/tools/make_diagrams.py            -> docs/diagrams/guestcare-*.{drawio,svg,png} (all diagrams)
    python backend/tools/make_diagrams.py seq activity -> only the sequence and activity diagrams

The .drawio files open in https://app.diagrams.net (File > Open). The PNG previews are rendered with headless Chrome.
"""
import html
import math
import os
import subprocess
import sys
import tempfile

OUT = os.path.normpath(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', 'docs', 'diagrams'))
CHROME = r'C:\Program Files\Google\Chrome\Application\chrome.exe'
FONT = 'Helvetica'
GREEN, GREEN_S = '#d5e8d4', '#82b366'
BLUE, BLUE_S = '#dae8fc', '#6c8ebf'


class D:
    def __init__(self, w, h):
        self.w, self.h, self.items, self.n = w, h, [], 0

    def add(self, kind, **k):
        self.n += 1
        k['kind'], k['id'] = kind, f'c{self.n}'
        self.items.append(k)
        return k

    def entity(self, text, x, y, w=150, h=50, weak=False):
        return self.add('entity', text=text, x=x, y=y, w=w, h=h, weak=weak)

    def attr(self, text, x, y, owner, kind='plain', w=None, h=32):
        w = w or max(66, int(7.2 * len(text)) + 26)
        a = self.add('attr', text=text, x=x, y=y, w=w, h=h, akind=kind)
        self.line(owner, a)
        return a

    def rel(self, text, x, y, w=116, h=58, ident=False):
        return self.add('rel', text=text, x=x, y=y, w=w, h=h, ident=ident)

    def circle(self, text, x, y, r=17, fill='#ffffff'):
        return self.add('circle', text=text, x=x, y=y, w=2 * r, h=2 * r, fill=fill)

    def action(self, text, x, y, w=190, h=54, fill='#ffffff', stroke='#000000'):
        """UML activity action: a rounded box with centred text (x, y = centre)."""
        return self.add('action', text=text, x=x, y=y, w=w, h=h, fill=fill, stroke=stroke)

    def text(self, text, x, y, size=13, bold=False, w=None, h=22, color='#000000', align='center', rot=0):
        return self.add('text', text=text, x=x, y=y, w=w or max(20, int(size * 0.62 * len(text)) + 10), h=h, size=size,
                        bold=bold, color=color, align=align, rot=rot)

    def actor(self, text, x, y, system=False):
        return self.add('actor', text=text, x=x, y=y, w=34, h=64, system=system)

    def usecase(self, text, x, y, w=230, h=48, shared=False):
        return self.add('usecase', text=text, x=x, y=y, w=w, h=h, fill=GREEN if shared else BLUE,
                        stroke=GREEN_S if shared else BLUE_S)

    def box(self, x, y, w, h, title='', fill='#ffffff', stroke='#000000', dashed=False, size=15, sub=None):
        return self.add('box', x=x, y=y, w=w, h=h, title=title, fill=fill, stroke=stroke, dashed=dashed, size=size, sub=sub)

    def note(self, lines, x, y, w, h):
        return self.add('note', lines=lines, x=x, y=y, w=w, h=h)

    def klass(self, name, left, top, w, fields, methods, stereo=None, fill='#f5f5f5'):
        h = 30 + (16 if stereo else 0) + 16 * len(fields) + 8 + (16 * len(methods) + 8 if methods else 0)
        return self.add('class', name=name, x=left + w / 2, y=top + h / 2, w=w, h=h, fields=fields, methods=methods,
                        stereo=stereo, fill=fill)

    def line(self, a, b, double=False, end=None, start=None, dashed=False, pts=None, label=None, card=None, color='#000000'):
        return self.add('line', a=a, b=b, double=double, end=end, start=start, dashed=dashed, pts=pts or [], label=label,
                        card=card or [], color=color)

    def subset(self, circle, sub):
        """The Elmasri-Navathe subset symbol on the line from the specialisation circle to a subclass."""
        sx, sy = circle['x'] + (sub['x'] - circle['x']) * 0.5, circle['y'] + (sub['y'] - circle['y']) * 0.5
        ang = math.degrees(math.atan2(circle['y'] - sy, circle['x'] - sx)) + 90
        self.text('∪', sx, sy, 18, False, w=20, h=20, rot=round(ang))


# ------------------------------------------------------------------ geometry
def border(s, tx, ty):
    cx, cy, w, h = s['x'], s['y'], s['w'] / 2, s['h'] / 2
    dx, dy = tx - cx, ty - cy
    if (dx == 0 and dy == 0) or s['kind'] == 'text':
        return cx, cy
    k = s['kind']
    if k == 'actor':
        w, h = 22, 34
        t = min(w / abs(dx) if dx else 1e9, h / abs(dy) if dy else 1e9)
    elif k in ('attr', 'usecase', 'circle'):
        t = 1 / math.sqrt((dx / w) ** 2 + (dy / h) ** 2)
    elif k == 'rel':
        t = 1 / (abs(dx) / w + abs(dy) / h)
    else:
        t = min(w / abs(dx) if dx else 1e9, h / abs(dy) if dy else 1e9)
    return cx + dx * t, cy + dy * t


def points(ln):
    a, b = ln['a'], ln['b']
    first = ln['pts'][0] if ln['pts'] else (b['x'], b['y'])
    last = ln['pts'][-1] if ln['pts'] else (a['x'], a['y'])
    return [border(a, *first)] + list(ln['pts']) + [border(b, *last)]


# ------------------------------------------------------------------ draw.io
def esc(s):
    return html.escape(s, quote=True)


def to_drawio(d, name):
    cells = ['<mxCell id="0"/>', '<mxCell id="1" parent="0"/>']
    font = f'fontFamily={FONT};'

    def v(id_, value, style, x, y, w, h, parent='1', escape=True):
        val = esc(value)  # attribute-escape (HTML markup becomes &lt;br&gt; etc.)
        cells.append(f'<mxCell id="{id_}" value="{val}" style="{style}" vertex="1" parent="{parent}">'
                     f'<mxGeometry x="{x:.1f}" y="{y:.1f}" width="{w:.1f}" height="{h:.1f}" as="geometry"/></mxCell>')

    boxes = [i for i in d.items if i['kind'] == 'box']
    lines = [i for i in d.items if i['kind'] == 'line']
    rest = [i for i in d.items if i['kind'] not in ('box', 'line')]
    arrow = {None: 'none', 'open': 'open', 'triangle': 'block', 'diamond': 'diamondThin', 'fdiamond': 'diamondThin',
             'arrow': 'classic'}
    for it in boxes + lines + rest:
        k = it['kind']
        x0, y0 = it.get('x', 0) - it.get('w', 0) / 2, it.get('y', 0) - it.get('h', 0) / 2
        if k == 'entity':
            st = f'whiteSpace=wrap;html=1;fontStyle=1;fontSize=13;{font}fillColor=#ffffff;strokeColor=#000000;'
            v(it['id'], it['text'], st + ('shape=ext;double=1;margin=4;' if it['weak'] else ''), x0, y0, it['w'], it['h'])
        elif k == 'attr':
            ak, val = it['akind'], esc(it['text'])
            st = f'ellipse;whiteSpace=wrap;html=1;fontSize=11;{font}fillColor=#ffffff;strokeColor=#000000;'
            if ak == 'key':
                val = f'<u>{val}</u>'
            elif ak == 'partial':
                val = f'<u style="text-decoration-style:dashed">{val}</u>'
            elif ak == 'derived':
                st += 'dashed=1;'
            elif ak == 'multi':
                st += 'shape=doubleEllipse;'
            v(it["id"], val, st, x0, y0, it['w'], it['h'], escape=False)
        elif k == 'rel':
            v(it['id'], it['text'], f'rhombus;whiteSpace=wrap;html=1;fontSize=11;{font}fillColor=#ffffff;strokeColor=#000000;'
              + ('double=1;' if it['ident'] else ''), x0, y0, it['w'], it['h'])
        elif k == 'circle':
            v(it['id'], it['text'], f'ellipse;html=1;aspect=fixed;fontSize=13;fontStyle=1;{font}fillColor={it.get("fill", "#ffffff")};'
              'strokeColor=#000000;', x0, y0, it['w'], it['h'])
        elif k == 'action':
            v(it['id'], it['text'].replace('\n', '<br>'), f'rounded=1;arcSize=30;whiteSpace=wrap;html=1;fontSize=12;{font}'
              f'fillColor={it["fill"]};strokeColor={it["stroke"]};', x0, y0, it['w'], it['h'])
        elif k == 'text':
            v(it['id'], it['text'], f'text;html=1;align={it["align"]};verticalAlign=middle;fontSize={it["size"]};{font}'
              f'fontColor={it["color"]};{"fontStyle=1;" if it["bold"] else ""}rotation={it["rot"]};whiteSpace=wrap;',
              x0, y0, it['w'], it['h'])
        elif k == 'actor':
            st = f'shape=umlActor;verticalLabelPosition=bottom;verticalAlign=top;html=1;fontSize=12;fontStyle=1;{font}whiteSpace=wrap;'
            v(it['id'], it['text'].replace('\n', ' '), st + ('fillColor=#eeeeee;' if it['system'] else ''), x0, y0, it['w'], it['h'])
        elif k == 'usecase':
            v(it['id'], it['text'], f'ellipse;whiteSpace=wrap;html=1;fontSize=11;{font}fillColor={it["fill"]};strokeColor={it["stroke"]};',
              x0, y0, it['w'], it['h'])
        elif k == 'box':
            title = esc(it['title']) + (f'<br><span style="font-weight:normal;font-size:11px">{esc(it["sub"])}</span>' if it['sub'] else '')
            v(it['id'], title, f'rounded=0;whiteSpace=wrap;html=1;verticalAlign=top;fontStyle=1;fontSize={it["size"]};{font}'
              f'fillColor={it["fill"]};strokeColor={it["stroke"]};{"dashed=1;" if it["dashed"] else ""}',
              it['x'], it['y'], it['w'], it['h'], escape=False)
        elif k == 'note':
            v(it['id'], '<b>' + esc(it['lines'][0]) + '</b><br>' + '<br>'.join(esc(l) for l in it['lines'][1:]),
              f'shape=note;size=14;whiteSpace=wrap;html=1;align=left;verticalAlign=top;spacingLeft=8;fontSize=11;{font}'
              'fillColor=#fffde7;strokeColor=#999999;', it['x'], it['y'], it['w'], it['h'], escape=False)
        elif k == 'class':
            ch = 30 + (16 if it['stereo'] else 0)
            title = (f'&laquo;{esc(it["stereo"])}&raquo;<br>' if it['stereo'] else '') + f'<b>{esc(it["name"])}</b>'
            cells.append(f'<mxCell id="{it["id"]}" value="{esc(title)}" style="swimlane;fontStyle=0;html=1;childLayout=stackLayout;'
                         f'horizontal=1;startSize={ch};fillColor={it["fill"]};horizontalStack=0;resizeParent=1;collapsible=0;'
                         f'marginBottom=0;fontSize=12;{font}" vertex="1" parent="1"><mxGeometry x="{x0:.1f}" y="{y0:.1f}" '
                         f'width="{it["w"]}" height="{it["h"]}" as="geometry"/></mxCell>')
            fh = 16 * len(it['fields']) + 8
            v(it['id'] + 'f', '<br>'.join(esc(f) for f in it['fields']), f'text;html=1;align=left;verticalAlign=top;spacingLeft=6;'
              f'fontSize=11;{font}whiteSpace=wrap;', 0, ch, it['w'], fh, it['id'], escape=False)
            cells.append(f'<mxCell id="{it["id"]}s" style="line;strokeWidth=1;html=1;" vertex="1" parent="{it["id"]}">'
                         f'<mxGeometry y="{ch + fh}" width="{it["w"]}" height="1" as="geometry"/></mxCell>')
            if it['methods']:
                v(it['id'] + 'm', '<br>'.join(esc(m) for m in it['methods']), f'text;html=1;align=left;verticalAlign=top;'
                  f'spacingLeft=6;fontSize=11;{font}whiteSpace=wrap;', 0, ch + fh + 1, it['w'], 16 * len(it['methods']) + 7,
                  it['id'], escape=False)
        elif k == 'line':
            st = f'html=1;rounded=0;strokeColor={it["color"]};'
            st += 'shape=link;' if it['double'] else ''
            st += 'dashed=1;' if it['dashed'] else ''
            st += f'endArrow={arrow[it["end"]]};startArrow={arrow[it["start"]]};'
            st += 'endFill=0;' if it['end'] in ('triangle', 'diamond', 'open') else 'endFill=1;'
            st += 'startFill=0;' if it['start'] in ('triangle', 'diamond', 'open') else 'startFill=1;'
            st += 'endSize=14;startSize=14;'
            p0, p1 = points(it)[0], points(it)[-1]
            pts = ''.join(f'<mxPoint x="{px}" y="{py}"/>' for px, py in it['pts'])
            geo = (f'<mxGeometry relative="1" as="geometry"><mxPoint x="{p0[0]:.1f}" y="{p0[1]:.1f}" as="sourcePoint"/>'
                   f'<mxPoint x="{p1[0]:.1f}" y="{p1[1]:.1f}" as="targetPoint"/>'
                   + (f'<Array as="points">{pts}</Array>' if pts else '') + '</mxGeometry>')
            cells.append(f'<mxCell id="{it["id"]}" value="{esc(it["label"] or "")}" style="{st}fontSize=11;{font}'
                         f'labelBackgroundColor=#ffffff;" edge="1" parent="1" source="{it["a"]["id"]}" target="{it["b"]["id"]}">{geo}</mxCell>')
            for j, (val, pos) in enumerate(it['card']):
                cells.append(f'<mxCell id="{it["id"]}_{j}" value="{esc(val)}" style="edgeLabel;html=1;align=center;verticalAlign=middle;'
                             f'resizable=0;points=[];fontSize=12;fontStyle=1;{font}labelBackgroundColor=#ffffff;" vertex="1" '
                             f'connectable="0" parent="{it["id"]}"><mxGeometry x="{pos}" relative="1" as="geometry">'
                             f'<mxPoint as="offset"/></mxGeometry></mxCell>')
    return (f'<mxfile host="app.diagrams.net"><diagram id="{name}" name="{name}"><mxGraphModel dx="1400" dy="900" grid="1" '
            f'gridSize="10" guides="1" tooltips="1" connect="1" arrows="1" fold="1" page="1" pageScale="1" pageWidth="{d.w}" '
            f'pageHeight="{d.h}" math="0" shadow="0"><root>{"".join(cells)}</root></mxGraphModel></diagram></mxfile>\n')


# ------------------------------------------------------------------ SVG preview
def to_svg(d):
    o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{d.w}" height="{d.h}" viewBox="0 0 {d.w} {d.h}" '
         f'font-family="{FONT}, Arial, sans-serif">', f'<rect width="{d.w}" height="{d.h}" fill="#ffffff"/>',
         '<defs>'
         '<marker id="tri" viewBox="0 0 14 14" refX="13" refY="7" markerWidth="16" markerHeight="16" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M1,1 L13,7 L1,13 z" fill="#fff" stroke="#000"/></marker>'
         '<marker id="open" viewBox="0 0 14 14" refX="13" refY="7" markerWidth="13" markerHeight="13" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M1,1 L13,7 L1,13" fill="none" stroke="#000"/></marker>'
         '<marker id="arrow" viewBox="0 0 14 14" refX="13" refY="7" markerWidth="13" markerHeight="13" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M1,1 L13,7 L1,13 z" fill="#333" stroke="#333"/></marker>'
         '<marker id="dia" viewBox="0 0 22 12" refX="21" refY="6" markerWidth="22" markerHeight="12" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M1,6 L11,1 L21,6 L11,11 z" fill="#fff" stroke="#000"/></marker>'
         '<marker id="fdia" viewBox="0 0 22 12" refX="21" refY="6" markerWidth="22" markerHeight="12" markerUnits="userSpaceOnUse" orient="auto-start-reverse"><path d="M1,6 L11,1 L21,6 L11,11 z" fill="#000" stroke="#000"/></marker>'
         '</defs>']

    def t(x, y, s, size=11, bold=False, anchor='middle', color='#000', underline=None, rot=0):
        tr = f' transform="rotate({rot} {x:.1f} {y:.1f})"' if rot else ''
        fw = ' font-weight="bold"' if bold else ''
        o.append(f'<text x="{x:.1f}" y="{y:.1f}" font-size="{size}" text-anchor="{anchor}" dominant-baseline="central" '
                 f'fill="{color}" xml:space="preserve"{fw}{tr}>{html.escape(s)}</text>')
        if underline:
            half = len(s) * size * 0.28
            dash = ' stroke-dasharray="3 2"' if underline == 'dashed' else ''
            o.append(f'<line x1="{x - half:.1f}" y1="{y + size * 0.62:.1f}" x2="{x + half:.1f}" y2="{y + size * 0.62:.1f}" stroke="#000"{dash}/>')

    def wrap(s, width, size):
        lines, cur = [], ''
        maxc = max(6, int(width / (size * 0.56)))
        for wd in s.split():
            if cur and len(cur) + len(wd) + 1 > maxc:
                lines.append(cur)
                cur = wd
            else:
                cur = (cur + ' ' + wd).strip()
        return lines + [cur]

    def mtext(x, y, s, width, size=11, bold=False):
        ls = [l for part in s.split('\n') for l in wrap(part, width, size)]
        for i, l in enumerate(ls):
            t(x, y + (i - (len(ls) - 1) / 2) * size * 1.22, l, size, bold)

    for it in [i for i in d.items if i['kind'] == 'box']:
        dash = ' stroke-dasharray="7 4"' if it['dashed'] else ''
        o.append(f'<rect x="{it["x"]}" y="{it["y"]}" width="{it["w"]}" height="{it["h"]}" fill="{it["fill"]}" stroke="{it["stroke"]}" stroke-width="1.3"{dash}/>')
        t(it['x'] + it['w'] / 2, it['y'] + 16, it['title'], it['size'], True)
        if it['sub']:
            t(it['x'] + it['w'] / 2, it['y'] + 34, it['sub'], 11)
    for ln in [i for i in d.items if i['kind'] == 'line']:
        pts = points(ln)
        path = ' '.join(f'{"M" if i == 0 else "L"}{px:.1f},{py:.1f}' for i, (px, py) in enumerate(pts))
        mk = {'triangle': 'tri', 'open': 'open', 'diamond': 'dia', 'fdiamond': 'fdia', 'arrow': 'arrow'}
        me = f' marker-end="url(#{mk[ln["end"]]})"' if ln['end'] else ''
        ms = f' marker-start="url(#{mk[ln["start"]]})"' if ln['start'] else ''
        if ln['double']:
            o.append(f'<path d="{path}" fill="none" stroke="#000" stroke-width="5"/><path d="{path}" fill="none" stroke="#fff" stroke-width="2.4"/>')
        else:
            dash = ' stroke-dasharray="7 4"' if ln['dashed'] else ''
            o.append(f'<path d="{path}" fill="none" stroke="{ln["color"]}" stroke-width="1.2"{dash}{me}{ms}/>')
        segs = list(zip(pts[:-1], pts[1:]))
        lens = [math.dist(a, b) for a, b in segs]
        total = sum(lens) or 1

        def at(pos):
            dist = (pos + 1) / 2 * total
            for (a, b), L in zip(segs, lens):
                if dist <= L or (a, b) == segs[-1]:
                    f = min(1, dist / L) if L else 0
                    return a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f
                dist -= L
        for val, pos in ln['card']:
            px, py = at(pos)
            wd = len(val) * 8 + 6
            o.append(f'<rect x="{px - wd / 2:.1f}" y="{py - 9:.1f}" width="{wd}" height="18" fill="#fff"/>')
            t(px, py, val, 12, True)
        if ln['label']:
            px, py = at(0)
            wd = len(ln['label']) * 6.2 + 8
            o.append(f'<rect x="{px - wd / 2:.1f}" y="{py - 9:.1f}" width="{wd:.1f}" height="18" fill="#fff"/>')
            t(px, py, ln['label'], 11, False, color='#333')
    for it in d.items:
        k = it['kind']
        x, y, w, h = it.get('x', 0), it.get('y', 0), it.get('w', 0), it.get('h', 0)
        if k == 'entity':
            o.append(f'<rect x="{x - w / 2}" y="{y - h / 2}" width="{w}" height="{h}" fill="#fff" stroke="#000" stroke-width="1.3"/>')
            if it['weak']:
                o.append(f'<rect x="{x - w / 2 + 4}" y="{y - h / 2 + 4}" width="{w - 8}" height="{h - 8}" fill="none" stroke="#000"/>')
            mtext(x, y, it['text'], w - 14, 13, True)
        elif k == 'attr':
            dash = ' stroke-dasharray="5 3"' if it['akind'] == 'derived' else ''
            o.append(f'<ellipse cx="{x}" cy="{y}" rx="{w / 2}" ry="{h / 2}" fill="#fff" stroke="#000"{dash}/>')
            if it['akind'] == 'multi':
                o.append(f'<ellipse cx="{x}" cy="{y}" rx="{w / 2 - 4}" ry="{h / 2 - 4}" fill="none" stroke="#000"/>')
            t(x, y, it['text'], 11, underline={'key': 'solid', 'partial': 'dashed'}.get(it['akind']))
        elif k == 'rel':
            o.append(f'<polygon points="{x},{y - h / 2} {x + w / 2},{y} {x},{y + h / 2} {x - w / 2},{y}" fill="#fff" stroke="#000" stroke-width="1.3"/>')
            if it['ident']:
                o.append(f'<polygon points="{x},{y - h / 2 + 6} {x + w / 2 - 11},{y} {x},{y + h / 2 - 6} {x - w / 2 + 11},{y}" fill="none" stroke="#000"/>')
            mtext(x, y, it['text'], w * 0.62, 11)
        elif k == 'circle':
            o.append(f'<circle cx="{x}" cy="{y}" r="{w / 2}" fill="{it.get("fill", "#fff")}" stroke="#000" stroke-width="1.3"/>')
            t(x, y, it['text'], 13, True)
        elif k == 'text':
            anchor = {'center': 'middle', 'left': 'start', 'right': 'end'}[it['align']]
            xx = x if it['align'] == 'center' else (x - w / 2 if it['align'] == 'left' else x + w / 2)
            t(xx, y, it['text'], it['size'], it['bold'], anchor, it['color'], rot=it['rot'])
        elif k == 'actor':
            fill = '#eee' if it['system'] else '#fff'
            o.append(f'<circle cx="{x}" cy="{y - 22}" r="9" fill="{fill}" stroke="#000" stroke-width="1.4"/>'
                     f'<path d="M{x},{y - 13} L{x},{y + 9} M{x - 16},{y - 5} L{x + 16},{y - 5} M{x},{y + 9} L{x - 13},{y + 31} '
                     f'M{x},{y + 9} L{x + 13},{y + 31}" stroke="#000" stroke-width="1.4" fill="none"/>')
            for i, l in enumerate(it['text'].split('\n')):
                t(x, y + 44 + i * 15, l, 12, True)
        elif k == 'action':
            o.append(f'<rect x="{x - w / 2}" y="{y - h / 2}" width="{w}" height="{h}" rx="16" ry="16" fill="{it["fill"]}" '
                     f'stroke="{it["stroke"]}" stroke-width="1.3"/>')
            mtext(x, y, it['text'], w - 16, 12)
        elif k == 'usecase':
            o.append(f'<ellipse cx="{x}" cy="{y}" rx="{w / 2}" ry="{h / 2}" fill="{it["fill"]}" stroke="{it["stroke"]}" stroke-width="1.2"/>')
            mtext(x, y, it['text'], w * 0.78, 11)
        elif k == 'note':
            o.append(f'<path d="M{x},{y} L{x + w - 14},{y} L{x + w},{y + 14} L{x + w},{y + h} L{x},{y + h} z" fill="#fffde7" stroke="#999"/>')
            for i, l in enumerate(it['lines']):
                t(x + 10, y + 15 + i * 15, l, 11, i == 0, 'start')
        elif k == 'class':
            x0, y0 = x - w / 2, y - h / 2
            ch = 30 + (16 if it['stereo'] else 0)
            o.append(f'<rect x="{x0}" y="{y0}" width="{w}" height="{h}" fill="#fff" stroke="#000" stroke-width="1.3"/>'
                     f'<rect x="{x0}" y="{y0}" width="{w}" height="{ch}" fill="{it["fill"]}" stroke="#000" stroke-width="1.3"/>')
            if it['stereo']:
                t(x, y0 + 13, f'«{it["stereo"]}»', 11)
                t(x, y0 + 31, it['name'], 12, True)
            else:
                t(x, y0 + 15, it['name'], 12, True)
            yy = y0 + ch + 4
            for f in it['fields']:
                t(x0 + 6, yy + 8, f, 11, False, 'start')
                yy += 16
            yy += 4
            if it['methods']:
                o.append(f'<line x1="{x0}" y1="{yy}" x2="{x0 + w}" y2="{yy}" stroke="#000"/>')
                yy += 4
                for m in it['methods']:
                    t(x0 + 6, yy + 8, m, 11, False, 'start')
                    yy += 16
    o.append('</svg>')
    return '\n'.join(o)


def png(svg_path, png_path, w, h):
    if not os.path.exists(CHROME):
        return
    with tempfile.TemporaryDirectory() as tmp:
        page = os.path.join(tmp, 'p.html')
        with open(page, 'w', encoding='utf-8') as f:
            f.write(f'<html><body style="margin:0"><img src="file:///{svg_path.replace(os.sep, "/")}" width="{w}" height="{h}"></body></html>')
        subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--no-first-run', f'--user-data-dir={os.path.join(tmp, "prof")}',
                        '--hide-scrollbars', '--force-device-scale-factor=2', f'--window-size={w},{h}',
                        f'--screenshot={png_path}', 'file:///' + page.replace(os.sep, '/')], capture_output=True, timeout=120)


def cupped(d, circle, subs):
    for s in subs:
        d.line(circle, s)
        d.subset(circle, s)


# ================================================================== EER
def eer():
    d = D(2900, 2120)
    d.text('GuestCare – Resort Clinic Information System · Enhanced Entity-Relationship (EER) Diagram', 1450, 32, 24, True, w=1700, h=34)
    d.text('Chen notation with Elmasri & Navathe EER extensions (specialisation / generalisation)', 1450, 64, 14, w=1200, color='#444444')

    # USER + specialisation by role (disjoint, total)
    user = d.entity('USER', 470, 240)
    d.attr('user_id', 330, 160, user, 'key')
    d.attr('username', 440, 135, user)
    d.attr('password_hash', 580, 135, user)
    d.attr('full_name', 660, 185, user)
    d.attr('active', 300, 235, user)
    d.attr('created_at', 330, 310, user)
    d.attr('role', 620, 305, user)
    du = d.circle('d', 470, 400)
    d.line(user, du, double=True)
    d.text('role', 512, 382, 11, color='#555555')
    doctor = d.entity('DOCTOR', 110, 520, 120, 44)
    nurse = d.entity('NURSE', 255, 520, 110, 44)
    hotel = d.entity('HOTEL RECEPTION', 420, 560, 150, 44)
    room = d.entity('ROOM ACCOUNT', 600, 520, 140, 44)
    staffacc = d.entity('EMPLOYEE ACCOUNT', 790, 520, 160, 44)
    cupped(d, du, (doctor, nurse, hotel, room, staffacc))
    d.attr('hotel_code', 420, 640, hotel)
    d.attr('check_out_date', 690, 600, room)
    d.attr('must_change_password', 690, 660, room, w=170)
    d.attr('phone_number', 890, 590, staffacc)

    # password reset requests
    prr = d.entity('PASSWORD RESET REQUEST', 1100, 240, 210, 50)
    r_req = d.rel('requests', 850, 240)
    d.line(user, r_req, card=[('1', -0.5)])
    d.line(r_req, prr, double=True, card=[('N', 0.5)])
    d.attr('request_id', 1010, 150, prr, 'key')
    d.attr('status', 1140, 140, prr)
    d.attr('requested_at', 1270, 175, prr)
    d.attr('resolved_at', 1340, 245, prr)

    # one-time e-mail codes (forgot password / PIN, V36)
    code = d.entity('LOGIN CODE', 1100, 375, 150, 46)
    r_code = d.rel('gets code', 850, 300)
    d.line(user, r_code, card=[('1', -0.5)])
    d.line(r_code, code, double=True, card=[('N', 0.5)])
    d.attr('code_id', 975, 315, code, 'key')
    d.attr('code_hash', 1235, 315, code)
    d.attr('expires_at', 1275, 395, code)
    d.attr('attempts', 960, 405, code)
    d.attr('used_at', 1170, 418, code)

    # doctor's phones for emergency push alarms (V37)
    push = d.entity('PUSH SUBSCRIPTION', 260, 770, 170, 46)
    r_push = d.rel('rings', 200, 650, 90, 46)
    d.line(doctor, r_push, card=[('1', -0.5)])
    d.line(r_push, push, card=[('N', 0.5)])
    d.attr('endpoint', 190, 855, push)
    d.attr('created_at', 335, 855, push)

    # PATIENT + specialisation by patient_type
    pat = d.entity('PATIENT', 1350, 820, 160, 56)
    d.attr('patient_id', 1160, 760, pat, 'key')
    d.attr('full_name', 1265, 690, pat)
    d.attr('date_of_birth', 1405, 680, pat)
    d.attr('age', 1520, 705, pat, 'derived')
    d.attr('nationality', 1140, 835, pat)
    d.attr('phone', 1160, 900, pat)
    d.attr('passport_number', 1110, 965, pat)
    d.attr('sex', 1255, 955, pat)
    d.attr('allergies', 1470, 960, pat, 'multi')
    d.attr('chronic_diseases', 1610, 1010, pat, 'multi')
    d.attr('current_medicines', 1220, 1020, pat, 'multi')
    d.attr('language', 1110, 700, pat)
    dp = d.circle('d', 1350, 1060)
    d.line(pat, dp, double=True)
    d.text('patient_type', 1418, 1044, 11, color='#555555')
    guest = d.entity('HOTEL GUEST', 1170, 1160, 140, 44)
    staffp = d.entity('RESORT EMPLOYEE', 1350, 1160, 150, 44)
    ext = d.entity('EXTERNAL PATIENT', 1535, 1160, 160, 44)
    cupped(d, dp, (guest, staffp, ext))
    d.attr('place_of_stay', 1480, 1240, staffp)

    # HOTEL schema: the hotel's own staff file, not linked to a patient
    employee = d.entity('EMPLOYEE (HOTEL)', 960, 960, 160, 44)
    r_owns = d.rel('login of', 960, 780, 110, 56)
    d.line(staffacc, r_owns, double=True, pts=[(790, 780)], card=[('1', -0.8)])
    d.line(r_owns, employee, double=True, card=[('1', 0.5)])

    # GUEST STAY
    stay = d.entity('GUEST STAY (HOTEL)', 560, 1000, 170, 50)
    d.attr('stay_id', 400, 935, stay, 'key')
    d.attr('hotel', 470, 870, stay)
    d.attr('main_guest', 680, 860, stay)
    d.attr('checked_out_at', 715, 935, stay, w=130)
    d.attr('room', 430, 1080, stay)
    d.attr('arrival_date', 640, 1120, stay)
    d.attr('planned_departure', 790, 1065, stay, w=150)
    d.attr('email', 470, 1150, stay)
    r_hosts = d.rel('hosts', 600, 760)
    d.line(room, r_hosts, card=[('1', -0.4)])
    d.line(r_hosts, stay, double=True, card=[('N', 0.5)])
    pstay = d.entity('PATIENT STAY', 760, 1240, 150, 50)
    d.attr('guest_ref', 640, 1310, pstay, 'key')
    d.attr('room', 740, 1330, pstay)
    d.attr('ended_at', 850, 1325, pstay)
    r_stays = d.rel('stays as', 1000, 1240)
    d.line(guest, r_stays, pts=[(1170, 1240)], card=[('1', -0.4)])
    d.line(r_stays, pstay, double=True, card=[('N', 0.5)])
    r_guard = d.rel('guardian of', 300, 1180, 110, 56)
    d.line(stay, r_guard, pts=[(500, 1180)], card=[('1', -0.2)])
    d.line(r_guard, stay, pts=[(300, 1030)], card=[('N', 0.6)])

    # ENCOUNTER
    enc = d.entity('ENCOUNTER (VISIT)', 1350, 1520, 190, 56)
    d.attr('encounter_id', 1200, 1440, enc, 'key')
    d.attr('visit_datetime', 1480, 1610, enc)
    d.attr('main_complaints', 1050, 1600, enc, 'multi')
    d.attr('diagnoses', 1440, 1690, enc, 'multi')
    d.attr('investigations', 1660, 1610, enc, 'multi')
    d.attr('suspected_diagnoses', 1560, 1430, enc, 'multi', w=160)
    d.attr('treatments', 1235, 1665, enc, 'multi')
    doc = d.entity('ISSUED PRESCRIPTION', 700, 1850, 180, 50)
    r_doc = d.rel('issued as', 960, 1850, 110, 56)
    d.line(enc, r_doc, pts=[(960, 1690)], card=[('1', -0.6)])
    d.line(r_doc, doc, double=True, card=[('N', 0.5)])
    d.attr('document_number', 560, 1780, doc, 'key', w=140)
    d.attr('revision', 710, 1780, doc)
    d.attr('status', 580, 1930, doc)
    d.attr('issued_at', 690, 1935, doc)
    d.attr('sent_at', 800, 1930, doc)
    r_has = d.rel('has visit', 1720, 1250)
    d.line(pat, r_has, pts=[(1720, 1005)], card=[('1', -0.75)])
    d.line(r_has, enc, double=True, pts=[(1720, 1385), (1385, 1385)], card=[('N', 0.75)])
    r_rec = d.rel('records', 110, 1250)
    d.line(doctor, r_rec, card=[('1', -0.85)])
    d.line(r_rec, enc, double=True, pts=[(110, 1730), (1295, 1730)], card=[('N', 0.92)])
    cls = d.entity('CLASSIFICATION', 880, 1520, 160, 46)
    d.attr('classification_id', 820, 1440, cls, 'key', w=140)
    d.attr('name', 880, 1600, cls)
    r_cls = d.rel('classified as', 1100, 1520, 120, 58)
    d.line(enc, r_cls, double=True, card=[('N', -0.5)])
    d.line(r_cls, cls, card=[('1', 0.5)])

    vit = d.entity('VITAL SIGNS', 1960, 1520, 150, 50, weak=True)
    r_meas = d.rel('measured in', 1720, 1520, 120, 58, ident=True)
    d.line(enc, r_meas, card=[('1', -0.5)])
    d.line(r_meas, vit, double=True, card=[('1', 0.5)])
    d.attr('temperature', 2140, 1430, vit)
    bp = d.attr('blood_pressure', 2170, 1525, vit, w=130)
    d.attr('systolic', 2330, 1475, bp)
    d.attr('diastolic', 2330, 1575, bp)
    d.attr('pulse', 1890, 1420, vit)
    d.attr('weight', 2010, 1410, vit)
    d.attr('respiratory_rate', 2000, 1625, vit, w=130)
    d.attr('spo2', 2150, 1625, vit)

    # MEDICATION, PRESCRIBES (M:N), BATCH, STOCK MOVEMENT
    med = d.entity('MEDICATION', 1350, 1990, 160, 50)
    d.attr('medication_id', 1160, 1940, med, 'key')
    d.attr('name', 1180, 2045, med)
    d.attr('type', 1350, 2075, med)
    d.attr('min_quantity', 1520, 2060, med)
    d.attr('stock', 1540, 1960, med, 'derived')
    r_pres = d.rel('prescribes', 1350, 1830, 130, 60)
    d.line(enc, r_pres, card=[('M', -0.5)])
    d.line(r_pres, med, card=[('N', 0.5)])
    d.attr('quantity', 1525, 1805, r_pres)
    d.attr('dose', 1525, 1860, r_pres)
    d.attr('frequency', 1170, 1805, r_pres)
    d.attr('duration_days', 1170, 1860, r_pres)
    d.attr('route', 1610, 1832, r_pres)
    d.attr('dispensed', 1480, 1755, r_pres)
    batch = d.entity('MEDICATION BATCH', 1960, 1990, 170, 50, weak=True)
    r_hb = d.rel('has batch', 1720, 1990, 110, 56, ident=True)
    d.line(med, r_hb, card=[('1', -0.5)])
    d.line(r_hb, batch, double=True, card=[('N', 0.6)])
    d.attr('batch_number', 1880, 2075, batch, 'partial')
    d.attr('quantity', 2040, 2075, batch)
    d.attr('expiry_date', 2110, 1915, batch)
    mov = d.entity('STOCK MOVEMENT', 2540, 1990, 170, 50)
    r_mv = d.rel('moved by', 2250, 1990, 110, 56)
    d.line(batch, r_mv, card=[('1', -0.5)])
    d.line(r_mv, mov, double=True, card=[('N', 0.6)])
    d.attr('movement_id', 2420, 1905, mov, 'key')
    d.attr('type', 2540, 2075, mov)
    d.attr('quantity', 2690, 2060, mov)
    d.attr('note', 2700, 1925, mov)
    d.attr('created_at', 2580, 1880, mov)

    # FOLLOW-UP, INTAKE FORM, EMERGENCY ALERT (right of PATIENT)
    em = d.entity('EMERGENCY ALERT', 2250, 580, 180, 56)
    intake = d.entity('INTAKE FORM', 2250, 820, 160, 50)
    fu = d.entity('FOLLOW-UP / APPOINTMENT', 2250, 1150, 220, 56)
    r_rep = d.rel('reports', 1820, 700)
    d.line(pat, r_rep, card=[('1', -0.55)])
    d.line(r_rep, em, card=[('N', 0.6)])
    r_fill = d.rel('fills in', 1820, 820)
    d.line(pat, r_fill, card=[('1', -0.55)])
    d.line(r_fill, intake, double=True, card=[('N', 0.6)])
    r_book = d.rel('books', 1820, 940)
    d.line(pat, r_book, card=[('1', -0.55)])
    d.line(r_book, fu, double=True, card=[('N', 0.6)])
    r_ans = d.rel('answers', 1850, 445)
    d.line(doctor, r_ans, pts=[(110, 445)], card=[('1', -0.93)])
    d.line(r_ans, em, card=[('N', 0.6)])
    d.attr('alert_id', 2130, 480, em, 'key')
    d.attr('type', 2260, 470, em)
    d.attr('location', 2390, 495, em)
    d.attr('description', 2480, 550, em)
    d.attr('status', 2490, 615, em)
    d.attr('photo', 2440, 670, em)
    d.attr('latitude / longitude', 2650, 583, em, w=160)
    d.attr('doctor_advice', 2300, 685, em)
    d.attr('created_at', 2160, 680, em)
    d.attr('form_id', 2440, 770, intake, 'key')
    d.attr('language', 2480, 830, intake)
    d.attr('answers', 2430, 895, intake, 'multi')
    d.attr('signed_date', 2270, 905, intake)
    d.attr('follow_up_id', 2120, 1060, fu, 'key')
    d.attr('appointment_date', 2280, 1045, fu, w=140)
    d.attr('appointment_time', 2440, 1080, fu, w=140)
    d.attr('reason', 2480, 1150, fu)
    d.attr('status', 2460, 1220, fu)
    d.attr('source', 2340, 1250, fu)
    d.attr('booked_slot', 2150, 1250, fu)
    r_plan = d.rel('plans / completes', 2250, 1400, 150, 66)
    d.line(fu, r_plan, card=[('N', -0.4)])
    d.line(r_plan, enc, pts=[(2250, 1475), (1440, 1475)], card=[('1', 0.93)])

    d.note(['Legend (Elmasri & Navathe)',
            'Rectangle = entity · double rectangle = weak entity',
            'Diamond = relationship · double diamond = identifying',
            'Oval = attribute · underlined = key',
            'Dashed underline = partial key (batch_number)',
            'Double oval = multivalued · dashed oval = derived',
            'Oval with sub-ovals = composite (blood_pressure)',
            'Double line = total participation',
            '1 / N / M = cardinality ratio',
            'Circle d = disjoint specialisation · ∪ = subset',
            '(HOTEL) = schema hotel: no relationship to clinic entities.',
            'PATIENT STAY is made when a person registers for care.',
            'A line may also name a medicine that is not in stock.',
            'Dispensing a prescription writes a STOCK MOVEMENT (FEFO).'],
           2470, 1290, 400, 232)
    return d


# ================================================================== USE CASE
def use_case():
    d = D(1900, 1680)
    d.box(300, 60, 1300, 1330, 'GuestCare – Resort Clinic Information System', fill='#ffffff', size=16)
    visitor = d.actor('Visitor\n(not signed in)', 150, 230)
    patient = d.actor('Patient\n(room guest / employee)', 150, 600)
    hotel = d.actor('Hotel reception', 150, 1090)
    clock = d.actor('Scheduler\n(nightly job)', 150, 1330, system=True)
    nurse = d.actor('Nurse', 1760, 380)
    doctor = d.actor('Doctor', 1760, 820)
    gemini = d.actor('Google Gemini AI', 880, 1475, system=True)
    azure = d.actor('Azure Translator', 1180, 1475, system=True)
    mail = d.actor('E-mail service (Brevo)', 560, 1475, system=True)
    push = d.actor('Web Push service', 1500, 1475, system=True)
    d.line(patient, visitor, end='triangle')

    L = 560
    d.line(visitor, d.usecase('View clinic opening hours', L, 200))
    reset = d.usecase('Reset password / PIN with an e-mail code', L, 280)
    d.line(visitor, reset)
    emerg = d.usecase('Report an emergency', 940, 130, shared=True)
    d.line(visitor, emerg, pts=[(400, 130)])
    pu = {}
    for key, text, y in (('rx', 'View / download my prescriptions', 345), ('login', 'Sign in and change password', 410), ('book', 'Book / rebook an appointment', 480),
                         ('mine', 'View my appointments', 550), ('intake', 'Fill in the intake form (6 languages)', 620),
                         ('chat', 'Ask health questions (chatbot)', 690)):
        pu[key] = d.usecase(text, L, y)
        d.line(patient, pu[key], pts=[(400, 345)] if key == 'rx' else [])
    hu = {}
    for key, text, y in (('in', 'Check guests in / out (opens the room login)', 930), ('pw', 'Give a new room password in person', 1000),
                         ('emp', 'Register a resort employee', 1070), ('stats', 'View hotel statistics (own data)', 1140)):
        hu[key] = d.usecase(text, L, y, w=250)
        d.line(hotel, hu[key])
    d.line(patient, d.usecase('Verify individual identity (PIN)', L, 760, w=230))
    pu['reg'] = d.usecase('Register for care, set a PIN with an e-mail code', L, 835, w=250)
    d.line(patient, pu['reg'])
    d.line(hotel, d.usecase('Deactivate former employee account', L, 1210, w=250))
    auto = d.usecase('Close room logins after departure', L, 1300, w=250)
    d.line(clock, auto)

    R = 1330
    n_only = d.usecase('Receive / adjust medication stock', R, 200)
    shared = {}
    for key, text, y in (('vit', 'Record vital signs', 280), ('reg', 'Search / register patients', 350),
                         ('fu', 'Manage follow-ups (confirm, decline, missed, reschedule)', 420),
                         ('scan', 'Scan a signed paper intake form', 490), ('sila', 'Use the Sila medical interpreter', 560),
                         ('dash', 'View dashboard and emergency alerts', 630)):
        shared[key] = d.usecase(text, R, y, w=250, shared=True)
    d_only = {}
    for key, text, y in (('visit', 'Record / correct a visit, tests, prescription', 730), ('ans', 'Answer an emergency report', 800),
                         ('rep', 'View monthly statistics and print the report', 870), ('hours', 'Set clinic hours', 940),
                         ('reset', 'Resolve staff password requests', 1010), ('doc', 'Issue, print and send the prescription', 1060)):
        d_only[key] = d.usecase(text, R, y, w=250)
        d.line(doctor, d_only[key], pts=[(1600, y)] if key == 'doc' else [])
    d.line(nurse, n_only)
    for u in shared.values():
        d.line(nurse, u)
        d.line(doctor, u)
    d.line(nurse, emerg, pts=[(1640, 130)])
    stock = d.usecase('Dispense stock (first-expiry-first-out)', R, 1110, w=250)
    d.line(d_only['visit'], stock, dashed=True, end='open', pts=[(1480, 730), (1480, 1110)], label='«include»')

    for text, y in (('Review clinical decision support', 1174), ('Review medication safety checks', 1234),
                    ('Review possible illness clusters', 1294), ('Review / approve DSS rules', 1354)):
        d.line(doctor, d.usecase(text, R, y, w=250), pts=[(1600, y)])
    d.line(doctor, d.usecase('Read Medical Updates', 940, 1300, w=210), pts=[(1610, 1384), (940, 1384)])
    d.line(pu['chat'], gemini, pts=[(820, 690), (820, 1460)])
    d.line(shared['scan'], gemini, pts=[(1080, 490), (1080, 1400)])
    d.line(shared['sila'], gemini, pts=[(1120, 560), (1120, 1420), (900, 1420)])
    d.line(shared['sila'], azure, pts=[(1160, 575), (1160, 1440)])
    d.line(pu['reg'], mail, pts=[(710, 835), (710, 1440), (580, 1440)])
    d.line(hu['in'], mail, pts=[(710, 930), (710, 1440), (580, 1440)])
    d.line(d_only['ans'], push, pts=[(1500, 800)])
    d.line(reset, mail, pts=[(740, 280), (740, 1455), (585, 1455)])

    d.note(['Notes',
            'Green = shared by the Doctor and the Nurse (Report an emergency: Visitor, Patient, Nurse).',
            'Hollow arrow = generalisation: a Patient can do everything a Visitor can.',
            'Grey actors are external systems or a scheduled job.',
            'The hotel reception has no access to any clinic use case; the clinic gets only name and room number.',
            'Services without a login: RxNav, PubMed, WHO, ECDC, EMA, FDA, OpenStreetMap.'],
           1240, 1560, 640, 112)
    return d


# ================================================================== CLASS
def class_diagram():
    d = D(2960, 1880)
    d.text('GuestCare – UML Class Diagram (domain model, Spring Boot JPA entities)', 1250, 30, 22, True, w=1500, h=32)
    user = d.klass('User', 40, 90, 330, [
        '- id: Long', '- fullName: String', '- username: String', '- passwordHash: String', '- role: Role',
        '- phoneNumber: String', '- active: boolean', '- checkOutDate: LocalDate',
        '- mustChangePassword: boolean', '- hotelCode: String', '- createdAt: LocalDateTime'], [
        '+ patientAccount(name, username, hash): User', '+ emptyRoom(roomId): User',
        '+ checkIn(name, hash, departure): void', '+ checkOut(): void', '+ changeCheckOutDate(day): void',
        '+ changePassword(hash, temporary): void', '+ canLogIn(today): boolean', '+ isRoomAccount(): boolean'])
    prr = d.klass('PasswordResetRequest', 40, 560, 330, [
        '- id: Long', '- user: User', '- status: String', '- requestedAt: LocalDateTime', '- resolvedBy: Long',
        '- resolvedAt: LocalDateTime'], ['+ resolve(staffId): void'])
    patient = d.klass('Patient', 560, 90, 360, [
        '- id: Long', '- fullName: String', '- dateOfBirth: LocalDate', '- sex: Sex', '- nationality: String',
        '- phone: String', '- address: String', '- patientType: Type', '- placeOfStay: String', '- room: String',
        '- allergies: String', '- chronicDiseases: String', '- currentMedicines: String', '- language: String',
        '- passportNumber: String', '- noPassportReason: String', '- email: String', '- guardianPatientId: Long',
        '- portalPinHash, pinCodeHash: String', '- createdAt: LocalDateTime'], [
        '+ update(request: PatientRequest): void', '+ setPinCode(hash, expires): void',
        '+ applyIntakeAnswers(allergies, diseases, medicines): void', '+ pinFailed(now, maxTries, minutes): void',
        '+ ageOn(day: LocalDate): int', '+ normalPassport(text): String'])
    stay = d.klass('GuestStay', 1110, 90, 330, [
        '- id: Long', '- guestRef: String (random)', '- roomAccountId: Long', '- fullName: String', '- dateOfBirth: LocalDate',
        '- sex: String', '- nationality: String', '- phone: String', '- passportNumber: String', '- language: String',
        '- mainGuest: boolean', '- guardianStayId: Long', '- room: String', '- hotel: String', '- arrivalDate: LocalDate',
        '- plannedDeparture: LocalDate', '- email: String', '- checkedInAt: LocalDateTime', '- checkedOutAt: LocalDateTime',
        '- checkOutType: CheckOutType'], [
        '+ isChild(): boolean', '+ checkOut(when, automatic): void',
        '+ changePlannedDeparture(day): void'], stereo='hotel schema', fill='#fde9d9')
    alert = d.klass('EmergencyAlert', 1630, 90, 330, [
        '- id: Long', '- type: String', '- location: String', '- description: String', '- phone: String',
        '- photo: String', '- latitude, longitude: Double', '- locationAddress: String', '- trackingKey: String', '- reportedBy: Long', '- reporterName: String', '- reporterRole: ReporterRole',
        '- reporterPatientId: Long', '- status: Status', '- doctorAdvice: String', '- declinedBy: Long',
        '- createdAt: LocalDateTime', '- acknowledgedAt: LocalDateTime', '- onTheWayAt: LocalDateTime',
        '- completedAt: LocalDateTime'], ['+ decline(doctorId, advice): void', '+ advance(userId): void'])
    d.klass('LoginCode', 1630, 820, 330, [
        '- id: Long', '- userId: Long', '- guestStayId: Long', '- codeHash: String', '- expiresAt: LocalDateTime',
        '- attempts: int', '- usedAt: LocalDateTime'], ['+ isUsable(now): boolean', '+ wrongTry(): void', '+ use(now): void'])
    d.klass('PushSubscription', 2100, 820, 340, [
        '- id: Long', '- userId: Long (doctor)', '- endpoint: String', '- p256dh: String', '- auth: String',
        '- createdAt: LocalDateTime'], [])
    intake = d.klass('IntakeForm', 2100, 90, 340, [
        '- id: Long', '- patientId: Long', '- language: String', '- answers: String (JSON)', '- signedDate: LocalDate',
        '- enteredBy: Long', '- submittedByPatient: boolean', '- verifiedBy: Long', '- verifiedAt: LocalDateTime',
        '- createdAt: LocalDateTime'], ['+ byPatient(patientId, language, answers, userId): IntakeForm',
                                       '+ verify(staffUserId): void'])
    enc = d.klass('Encounter', 560, 820, 360, [
        '- id: Long', '- patientId: Long', '- doctorId: Long', '- classification: Classification', '- followUpId: Long',
        '- visitDateTime: LocalDateTime', '- complaint: String', '- history: String', '- examination: String',
        '- items: List<EncounterItem>', '- instructions: String', '- revision: int',
        '- notes: String', '- vitalSigns: VitalSigns', '- prescriptions: List<Prescription>'], [
        '+ setVitalSigns(v: VitalSigns): void', '+ addPrescription(p: Prescription): void', '+ linkFollowUp(id): void'])
    fu = d.klass('FollowUp', 1110, 820, 330, [
        '- id: Long', '- patientId: Long', '- encounterId: Long', '- source: Source', '- date: LocalDate',
        '- time: LocalTime', '- reason: String', '- status: Status', '- bookedSlot: String', '- rebookedAs: Long',
        '- createdAt: LocalDateTime'], [
        '+ displayStatus(today): String', '+ confirm(): void', '+ decline(): void', '+ markMissed(): void',
        '+ undoMissed(): void', '+ reschedule(date, time): void', '+ markRebooked(id): void', '+ complete(encounterId): void',
        '+ slotKey(date, time): String'])
    cls = d.klass('Classification', 40, 900, 330, ['- id: Long', '- name: String', '- active: boolean'], [])
    vit = d.klass('VitalSigns', 40, 1110, 330, [
        '- id: Long', '- encounter: Encounter', '- temperature: BigDecimal', '- systolic: Integer', '- diastolic: Integer',
        '- pulse: Integer', '- respiratoryRate: Integer', '- spo2: Integer', '- weight: BigDecimal'], [
        '+ update(dto: VitalSignsDto): void', '+ warnings(): List<String>', '+ toDto(): VitalSignsDto'])
    pres = d.klass('Prescription', 560, 1350, 360, [
        '- id: Long', '- encounter: Encounter', '- source: Source', '- medicationId: Long (stock only)', '- medicineName: String',
        '- quantity: Integer', '- dose, frequency, route: String', '- durationDays: Integer', '- dispensed: boolean'], [])
    med = d.klass('Medication', 1110, 1350, 330, [
        '- id: Long', '- name: String', '- type: MedicationType', '- minQuantity: int', '- batches: List<MedicationBatch>'], [
        '+ totalQuantity(): int', '+ batchesByExpiry(): List<MedicationBatch>', '+ addBatch(b): void',
        '+ setMinQuantity(n): void'])
    batch = d.klass('MedicationBatch', 1630, 1350, 330, [
        '- id: Long', '- medication: Medication', '- batchNumber: String', '- quantity: int', '- expiryDate: LocalDate'],
        ['+ change(delta: int): void'])
    mov = d.klass('StockMovement', 2100, 1350, 340, [
        '- id: Long', '- batch: MedicationBatch', '- type: Type', '- quantity: int', '- userId: Long',
        '- prescriptionId: Long', '- note: String', '- createdAt: LocalDateTime'], [])

    enums = [('Role', ['DOCTOR', 'NURSE', 'PATIENT', 'HOTEL']), ('Patient.Type', ['GUEST', 'STAFF', 'NON_GUEST']),
             ('Patient.Sex', ['FEMALE', 'MALE']), ('EncounterItem.Kind', ['MAIN_COMPLAINT', 'DIAGNOSIS', 'SUSPECTED_DIAGNOSIS', 'TREATMENT', 'INSTRUCTION', 'INVESTIGATION']),
             ('FollowUp.Status', ['REQUESTED', 'UPCOMING', 'COMPLETED', 'MISSED', 'DECLINED']),
             ('FollowUp.Source', ['ENCOUNTER', 'STAFF', 'PATIENT_BOOKING']),
             ('EmergencyAlert.Status', ['PENDING_REVIEW', 'DECLINED', 'SENT', 'ACKNOWLEDGED', 'ON_THE_WAY', 'COMPLETED']),
             ('MedicationType', ['TABLET', 'CAPSULE', 'SYRUP', 'INJECTION', 'CREAM_OINTMENT', 'INHALER', 'DROPS']),
             ('StockMovement.Type', ['RECEIVED', 'DISPENSED', 'ADJUSTED']), ('CheckOutType', ['HOTEL', 'EARLY', 'AUTOMATIC']),
             ('Prescription.Source', ['CLINIC', 'CATALOG', 'MANUAL'])]
    x = 1630
    y = 1600
    for i, (name, vals) in enumerate(enums):
        col, row = i % 5, i // 5
        d.klass(name, 40 + col * 300 if row == 0 else 40 + col * 300, 1640 + row * 0 if False else (1660 if row == 0 else 1660),
                1, [], [], 'enumeration') if False else None
    ex = 40
    for i, (name, vals) in enumerate(enums):
        d.klass(name, ex + i * 262, 1660, 246, vals, [], 'enumeration', fill='#fff2cc')

    def assoc(a, b, ma, mb, label=None, start=None, pts=None, dashed=False, end=None):
        d.line(a, b, card=[(ma, -0.8), (mb, 0.8)], label=label, start=start, pts=pts, dashed=dashed, end=end)

    pstay = d.klass('PatientStay', 2560, 90, 340, [
        '- id: Long', '- guestRef: String', '- patientId: Long', '- room: String', '- hotel: String',
        '- arrivalDate: LocalDate', '- plannedDeparture: LocalDate', '- endedAt: LocalDateTime'], [])
    door = d.klass('HotelGuestDirectory', 2560, 400, 340, [], [
        '+ ofAccount(accountId): List<HotelGuest>', '+ inRoom(roomId): List<HotelGuest>', '+ isPresent(reference): boolean',
        'HotelGuest = reference, name, room'], stereo='interface', fill='#fff2cc')
    item = d.klass('EncounterItem', 2560, 860, 340, [
        '- id: Long', '- encounter: Encounter', '- kind: Kind', '- label: String', '- category: Category', '- position: int'], [])
    issued = d.klass('IssuedPrescription', 2560, 1100, 340, [
        '- id: Long', '- documentNumber: String', '- encounterId: Long', '- patientId: Long', '- revision: int',
        '- status: FINAL | SUPERSEDED', '- content: String (JSON)', '- safetyReview: String', '- issuedAt: LocalDateTime',
        '- sentAt: LocalDateTime', '- timesSent: int'], [], stereo='record')
    assoc(user, prr, '1', '0..*', 'requests')
    assoc(patient, pstay, '1', '0..*', 'stays as', pts=[(740, 58), (2730, 58)])
    assoc(pstay, door, '0..*', '1', 'guestRef', dashed=True, end='open')
    assoc(door, stay, '1', '0..*', 'reads name + room', dashed=True, end='open', pts=[(2500, 445), (2500, 745), (1275, 745)])
    assoc(enc, item, '1', '1..*', None, start='fdiamond', pts=[(740, 785), (2520, 785), (2520, 940)])
    assoc(enc, issued, '1', '0..*', 'issued as', pts=[(980, 1290), (2500, 1290), (2500, 1200)])
    assoc(stay, user, '0..*', '1', 'room login', pts=[(1275, 70), (205, 70)])
    assoc(patient, enc, '1', '0..*', 'has visits')
    assoc(enc, cls, '0..*', '1', 'classified as')
    assoc(enc, vit, '1', '0..1', None, start='fdiamond', pts=[(520, 1180)])
    assoc(enc, pres, '1', '0..*', None, start='fdiamond')
    assoc(pres, med, '0..*', '1', 'of')
    assoc(med, batch, '1', '0..*', None, start='fdiamond')
    assoc(batch, mov, '1', '0..*', 'moved by')
    assoc(patient, fu, '1', '0..*', 'books', pts=[(1000, 640), (1000, 900)])
    assoc(fu, enc, '0..1', '0..1', 'plans / completed by', pts=[(1040, 1100), (1040, 1100)][:0])
    assoc(patient, alert, '0..1', '0..*', 'reports', pts=[(940, 560), (1540, 560), (1540, 300)])
    assoc(patient, intake, '1', '0..*', 'fills in', pts=[(940, 600), (1560, 600), (1560, 720), (2270, 720)])
    assoc(user, enc, '1', '0..*', 'doctor records', pts=[(470, 760), (470, 1060)])
    assoc(mov, pres, '0..*', '0..1', 'dispensed for', pts=[(2270, 1790)][:0] or [(2270, 1620), (740, 1620)])
    stay_self = d.line(stay, stay, card=[('0..1', -0.85), ('0..*', 0.85)], label='guardian of',
                       pts=[(1460, 400), (1520, 400), (1520, 470), (1460, 470)])
    return d


# ================================================================== PIPELINE (methodology figure)
def pipeline():
    d = D(1800, 900)
    d.text('GuestCare – Project Pipeline (from requirements to the deployed clinical information system)', 900, 34, 22, True, w=1500, h=32)
    stages = [
        ('1. Requirements', 'Clinic interviews, TA feedback,\nSRS (FR / NFR), Scrum backlog', '#fde9d9', '#e6b8a2'),
        ('2. Design', 'EER, use case and class diagrams,\nUI prototypes, privacy rules', '#fff2cc', '#d6b656'),
        ('3. Database', 'PostgreSQL schema via Flyway\nmigrations V1–V44, V95x; schemas\npublic and hotel; synthetic demo data', '#dae8fc', '#6c8ebf'),
        ('4. Backend API', 'Spring Boot 4 / Java 21 REST API,\nJWT + BCrypt, role checks, JPA', '#d5e8d4', '#82b366'),
        ('5. Frontend', 'React 19 SPA: staff pages, hotel desk,\nphone-style patient portal, 6 languages', '#e1d5e7', '#9673a6'),
        ('6. AI & integrations', 'Gemini AI, Azure Translator,\ne-mail (Brevo), Web Push;\nrule-based decision support (NEWS2,\nmedication safety, outbreak alerts)', '#f8cecc', '#b85450'),
        ('7. Testing & CI', 'JUnit + MockMvc, Jest + RTL,\nGitHub Actions on every pull request', '#d0e0e3', '#5b9aa0'),
        ('8. Deployment', 'Docker → Render (API), Vercel (web),\nNeon (managed PostgreSQL)', '#e6f2e6', '#4d8f4d'),
        ('9. Clinical feedback', 'Demo to clinic staff, fixes per sprint,\nnew requirements back to step 1', '#f5f5f5', '#666666'),
    ]
    nodes = []
    for i, (title, sub, fill, stroke) in enumerate(stages):
        row = 0 if i < 5 else 1
        x = 60 + i * 340 if row == 0 else 60 + (9 - i) * 340
        y = 120 if row == 0 else 470
        b = d.box(x, y, 290, 190, title, fill=fill, stroke=stroke, size=16)
        b['cx'], b['cy'] = x + 145, y + 95
        lines = sub.split('\n')
        for j, l in enumerate(lines):
            d.text(l, x + 145, y + 85 + j * 22, 13, w=280)
        nodes.append(b)
    # arrows drawn as polylines between box edges
    def arrow(p, q, pts=None):
        s = d.add('text', text='', x=p[0], y=p[1], w=1, h=1, size=1, bold=False, color='#000', align='center', rot=0)
        e = d.add('text', text='', x=q[0], y=q[1], w=1, h=1, size=1, bold=False, color='#000', align='center', rot=0)
        d.line(s, e, end='arrow', pts=pts or [], color='#333333')
    for i in range(4):
        arrow((60 + i * 340 + 290, 215), (60 + (i + 1) * 340, 215))
    arrow((60 + 4 * 340 + 145, 310), (60 + 4 * 340 + 145, 470))
    for i in range(5, 8):
        arrow((60 + (9 - i) * 340, 565), (60 + (8 - i) * 340 + 290, 565))
    arrow((400, 565), (60 + 145, 310), pts=[(205, 565)])  # 9 -> 1: feedback loop
    d.text('next sprint', 260, 548, 12, False, w=110, color='#555555')
    d.text('iterative Scrum sprints – each sprint repeats steps 2–8 for its features', 900, 400, 14, False, w=900, color='#555555')
    d.box(60, 720, 1650, 130, 'Cross-cutting rules applied in every step', fill='#ffffff', stroke='#999999', dashed=True, size=14)
    d.text('Privacy: synthetic data only · secrets only in environment variables · patients see only their own records', 885, 770, 13, w=1600)
    d.text('Safety: AI never diagnoses or prescribes · trusted sources only · every change reviewed and tested before merging into main',
           885, 800, 13, w=1600)
    return d


# ================================================================== UML SEQUENCE DIAGRAMS (Phase 2b, Dec 2026)
def _pt(d, x, y):
    """An invisible 1x1 anchor, used as the end of lifelines and messages."""
    return d.add('text', text='', x=x, y=y, w=1, h=1, size=1, bold=False, color='#000000', align='center', rot=0)


def _ltext(d, s, left, y, size=12, bold=False, color='#000000'):
    w = max(20, int(size * 0.6 * len(s)) + 14)
    return d.text(s, left + w / 2, y, size, bold, w=w, color=color, align='left')


def sequence(title, subtitle, parts, steps, gap=250, source=''):
    """parts: [(key, label, 'actor'|'obj')]. steps (one row each):
       ('m', a, b, text)  call (solid, filled arrow)     ('r', a, b, text)  reply (dashed, open arrow)
       ('s', a, text)     call to itself                 ('n', a, b, text)  note over a..b
       ('alt'|'opt'|'loop'|'tx', guard) open a frame      ('else', guard)    next part of an alt     ('end',)"""
    xs = {k: 120 + i * gap for i, (k, _, _) in enumerate(parts)}
    right = 120 + (len(parts) - 1) * gap
    d = D(right + 150, 100)
    d.text(title, (right + 240) / 2, 30, 20, True, w=right + 100, h=30)
    d.text(subtitle, (right + 240) / 2, 58, 13, False, w=right + 100, color='#555555')
    starts = {}
    for k, label, kind in parts:
        if kind == 'actor':
            d.actor(label, xs[k], 118)
            starts[k] = 175
        else:
            d.box(xs[k] - 95, 98, 190, 46, label, fill=BLUE, stroke=BLUE_S, size=12)
            starts[k] = 144
    y, frames = 205, []
    for st in steps:
        op = st[0]
        if op in ('m', 'r'):
            _, a, b, s = st
            d.line(_pt(d, xs[a], y), _pt(d, xs[b], y), end='arrow' if op == 'm' else 'open', dashed=op == 'r',
                   color='#000000' if op == 'm' else '#444444')
            d.text(s, (xs[a] + xs[b]) / 2, y - 11, 11, False, w=max(abs(xs[a] - xs[b]) - 10, int(6.4 * len(s))),
                   h=18, color='#000000' if op == 'm' else '#444444')
            y += 40
        elif op == 's':
            _, a, s = st
            d.line(_pt(d, xs[a], y - 6), _pt(d, xs[a], y + 18), end='arrow', pts=[(xs[a] + 36, y - 6), (xs[a] + 36, y + 18)])
            _ltext(d, s, xs[a] + 44, y + 6, 11)
            y += 46
        elif op == 'n':
            _, a, b, s = st
            lo, hi = min(xs[a], xs[b]) - 80, max(xs[a], xs[b]) + 80
            d.note([s], lo, y - 14, hi - lo, 30)
            y += 44
        elif op in ('alt', 'opt', 'loop', 'tx'):
            frames.append((op, st[1], y - 8, []))
            y += 42
        elif op == 'else':
            frames[-1][3].append((y - 6, st[1]))
            y += 42
        elif op == 'end':
            kind, guard, y0, elses = frames.pop()
            depth = len(frames)
            lo, hi = 30 + depth * 12, right + 90 - depth * 12
            d.box(lo, y0, hi - lo, y - y0 - 2, '', fill='none', stroke='#666666', dashed=kind != 'tx')
            name = {'tx': 'transaction'}.get(kind, kind)
            _ltext(d, f'{name}  {guard}', lo + 4, y0 + 12, 11, True, '#333333')
            for ey, eg in elses:
                d.line(_pt(d, lo, ey), _pt(d, hi, ey), dashed=True, color='#666666')
                _ltext(d, eg, lo + 4, ey + 12, 11, True, '#333333')
            y += 32
    for k, _, _ in parts:
        d.line(_pt(d, xs[k], starts[k]), _pt(d, xs[k], y + 10), dashed=True, color='#999999')
    if source:
        _ltext(d, source, 30, y + 36, 11, False, '#777777')
    d.h = y + 60
    return d


def seq_booking():
    return sequence(
        'GuestCare – Sequence diagram: a guest books an appointment',
        'One doctor: only 30-minute slots inside the clinic hours (09:00–11:00, 18:00–20:00). The nurse confirms the request.',
        [('g', 'Guest', 'actor'), ('ui', 'Patient portal (React)', 'obj'), ('api', 'REST API + Spring Security', 'obj'),
         ('svc', 'FollowUpService', 'obj'), ('db', 'PostgreSQL', 'obj'), ('n', 'Nurse', 'actor')],
        [('m', 'g', 'ui', 'open "Book a visit", choose a date'),
         ('m', 'ui', 'api', 'GET /api/appointments/free-slots?date='),
         ('m', 'api', 'svc', 'freeSlots(date)'),
         ('m', 'svc', 'db', 'clinic hours, booked slots, walk-ins'),
         ('r', 'db', 'svc', 'rows'),
         ('r', 'svc', 'ui', 'free slots, e.g. ["09:00", "09:30", …]'),
         ('m', 'g', 'ui', 'pick a slot, write the reason'),
         ('m', 'ui', 'api', 'POST /api/appointments  (JWT)'),
         ('s', 'api', 'token valid? role PATIENT? which person in the room?'),
         ('m', 'api', 'svc', 'book(patient, date, time, reason)'),
         ('alt', '[date in the past or not a clinic slot]'),
         ('r', 'svc', 'ui', '400 Bad Request + message'),
         ('else', '[slot already booked or a walk-in visit then]'),
         ('r', 'svc', 'ui', '409 Conflict "choose another slot"'),
         ('else', '[slot free]'),
         ('m', 'svc', 'db', 'INSERT follow_up (status REQUESTED)'),
         ('r', 'svc', 'ui', '201 Created'),
         ('r', 'ui', 'g', '"Request sent – the clinic will confirm"'),
         ('end',),
         ('m', 'n', 'api', 'PATCH /api/follow-ups/{id}/confirm  (or /decline)'),
         ('m', 'api', 'svc', 'confirm(id)'),
         ('m', 'svc', 'db', 'UPDATE status = UPCOMING'),
         ('r', 'api', 'n', '200 OK'),
         ('m', 'ui', 'api', 'GET /api/appointments/mine'),
         ('r', 'api', 'ui', 'booking "Confirmed"'),
         ('r', 'ui', 'g', 'shows the confirmed visit')],
        source='Source: FollowUpController, FollowUpService, ClinicSettingsService (Flyway V15), BookAppointmentForm.js')


def seq_emergency():
    return sequence(
        'GuestCare – Sequence diagram: an emergency report goes straight to the doctor',
        'The portal first shows "Call the doctor" with the phone number; the written report is optional. Nurses see reports but do not triage them.',
        [('g', 'Guest', 'actor'), ('ui', 'Patient portal (React)', 'obj'), ('api', 'EmergencyController', 'obj'),
         ('db', 'PostgreSQL', 'obj'), ('push', 'Push service (browser)', 'obj'), ('app', 'Staff app (alarm)', 'obj'),
         ('doc', 'Doctor', 'actor')],
        [('m', 'g', 'ui', 'press "Emergency"'),
         ('r', 'ui', 'g', '"Call the doctor first" + phone button'),
         ('opt', '[the guest also writes a report]'),
         ('m', 'g', 'ui', 'type, room or place, description, photo'),
         ('opt', '[the guest presses "Use my current location" and allows it]'),
         ('s', 'ui', 'show the map; the guest moves and confirms the pin'),
         ('end',),
         ('m', 'ui', 'api', 'POST /api/emergencies  (JWT, position if confirmed)'),
         ('s', 'api', 'reporter = chosen person (never refused)'),
         ('m', 'api', 'db', 'INSERT emergency_alert (status SENT)'),
         ('r', 'api', 'ui', '201 Created'),
         ('end',),
         ('m', 'api', 'push', 'Web Push to every doctor phone (VAPID)'),
         ('r', 'push', 'doc', 'phone rings + "Emergency" notification, even if the app is closed'),
         ('loop', '[app open: every 5 seconds]'),
         ('m', 'app', 'api', 'GET /api/emergencies/active'),
         ('r', 'api', 'app', 'active alerts'),
         ('end',),
         ('r', 'app', 'doc', 'alarm sound + red banner'),
         ('alt', '[the doctor goes to the guest]'),
         ('m', 'doc', 'app', 'Acknowledge → On the way → Completed'),
         ('m', 'app', 'api', 'PATCH /api/emergencies/{id}/advance  (role DOCTOR)'),
         ('m', 'api', 'db', 'UPDATE status, status history'),
         ('else', '[no visit needed]'),
         ('m', 'doc', 'app', 'decline and write advice'),
         ('m', 'app', 'api', 'PATCH /api/emergencies/{id}/decline {advice}'),
         ('m', 'api', 'db', 'UPDATE status = DECLINED, advice'),
         ('end',),
         ('m', 'ui', 'api', 'GET /api/emergencies/mine'),
         ('r', 'api', 'ui', 'status or the doctor\'s advice'),
         ('r', 'ui', 'g', 'shows the status')],
        gap=225, source='Source: EmergencyController, PushService + WebPush (Flyway V37), public/sw.js, Layout.js (5-second refresh)')


def seq_visit():
    return sequence(
        'GuestCare – Sequence diagram: a visit with a prescription is saved',
        'The visit, the stock taken out and the planned follow-up are saved in one database transaction: all or nothing.',
        [('doc', 'Doctor', 'actor'), ('ui', 'Encounter page (React)', 'obj'), ('api', 'EncounterController', 'obj'),
         ('es', 'EncounterService', 'obj'), ('ms', 'MedicationService', 'obj'), ('fs', 'FollowUpService', 'obj'),
         ('db', 'PostgreSQL', 'obj')],
        [('m', 'doc', 'ui', '"Start visit" on a booking'),
         ('m', 'ui', 'api', 'GET intake form, open vital signs'),
         ('r', 'api', 'ui', 'answers + nurse\'s pre-visit vitals'),
         ('m', 'doc', 'ui', 'examination, diagnoses, medicines (stock, catalogue or typed)'),
         ('m', 'ui', 'api', 'POST /api/dss/medication and /suggestions (after every change)'),
         ('r', 'api', 'ui', 'warnings, "check incomplete", suggestions'),
         ('m', 'doc', 'ui', 'accept, edit or reject; reason for an override'),
         ('m', 'ui', 'api', 'POST /api/encounters  (JWT, role DOCTOR)'),
         ('m', 'api', 'es', 'create(request, doctorId)'),
         ('tx', '@Transactional'),
         ('s', 'es', 'safety check again: open critical warning without a reason → 409'),
         ('m', 'es', 'db', 'INSERT encounter'),
         ('loop', '[each line given by the clinic]'),
         ('m', 'es', 'ms', 'dispense(medicine, quantity)'),
         ('m', 'ms', 'db', 'take from the batch that expires first (FEFO), stock movement'),
         ('end',),
         ('opt', '[a follow-up date was given]'),
         ('m', 'es', 'fs', 'createFromEncounter(patient, date, time)'),
         ('m', 'fs', 'db', 'INSERT follow_up (clinic slot checked)'),
         ('end',),
         ('opt', '[the visit started from a booking]'),
         ('m', 'es', 'fs', 'completeWithEncounter(followUpId)'),
         ('end',),
         ('alt', '[not enough stock or slot already taken]'),
         ('r', 'es', 'api', '409 Conflict – everything is rolled back'),
         ('else', '[all steps succeeded]'),
         ('r', 'es', 'api', 'saved visit'),
         ('end',),
         ('end',),
         ('r', 'api', 'ui', '201 Created (or the 409 message)'),
         ('r', 'ui', 'doc', 'visit saved, stock and follow-up list updated')],
        gap=235,
        source='Source: EncounterService.create (@Transactional), MedicationService.dispense, FollowUpService.createFromEncounter')


def seq_session():
    return sequence(
        'GuestCare – Sequence diagram: a guest\'s whole session, from login to logout',
        'Example feature: My Prescriptions. The room login is shared, so each person registers once and uses their own PIN.',
        [('g', 'Guest', 'actor'), ('ui', 'Patient portal (React)', 'obj'), ('api', 'REST API + Spring Security', 'obj'),
         ('auth', 'AuthController + TokenService', 'obj'), ('svc', 'Portal and prescription\nservices', 'obj'),
         ('db', 'PostgreSQL', 'obj'), ('mail', 'E-mail (Brevo)', 'obj')],
        [('m', 'g', 'ui', 'Patient tab: room number + password'),
         ('m', 'ui', 'api', 'POST /api/auth/login'),
         ('m', 'api', 'auth', 'login(username, password)'),
         ('m', 'auth', 'db', 'find the room account, check the BCrypt hash'),
         ('r', 'db', 'auth', 'user (role PATIENT, room still open?)'),
         ('alt', '[wrong password or the room is checked out]'),
         ('r', 'auth', 'ui', '401 "wrong username or password"'),
         ('opt', '[the guest presses "Forgot password?"]'),
         ('m', 'ui', 'api', 'POST /api/auth/forgot-password {room, date of birth, passport}'),
         ('m', 'api', 'mail', 'details match a guest with an e-mail: send a 6-digit code'),
         ('r', 'mail', 'g', 'code (10 minutes, single use)'),
         ('m', 'ui', 'api', 'POST /api/auth/forgot-password/confirm {code, new password}'),
         ('end',),
         ('else', '[correct]'),
         ('s', 'auth', 'createToken(user): JWT, HS256, 8 hours'),
         ('r', 'auth', 'ui', '200 OK {token, role, mustChangePassword}'),
         ('s', 'ui', 'keep the token in sessionStorage'),
         ('end',),
         ('opt', '[first login with the password from the reception]'),
         ('m', 'ui', 'api', 'POST /api/auth/change-password  (JWT)'),
         ('end',),
         ('m', 'ui', 'api', 'GET /api/room/guests  (JWT)'),
         ('r', 'api', 'ui', 'people behind this login: name and room only'),
         ('opt', '[first time: this person registers for care]'),
         ('m', 'ui', 'api', 'POST /api/room/guests/{ref}/register {own details, e-mail}'),
         ('m', 'api', 'svc', 'new patient record, link to the guest reference'),
         ('m', 'svc', 'mail', 'verification code to the person\'s own address'),
         ('r', 'mail', 'g', 'code (24 hours, single use)'),
         ('m', 'ui', 'api', 'POST …/identity/setup {code, date of birth, new PIN}'),
         ('end',),
         ('opt', '[PIN forgotten]'),
         ('m', 'ui', 'api', 'POST …/identity/forgot {date of birth}: a new code by e-mail'),
         ('end',),
         ('m', 'g', 'ui', 'choose the own name, type the PIN'),
         ('m', 'ui', 'api', 'POST /api/room/guests/{ref}/identity {pin}'),
         ('m', 'api', 'svc', 'verify(account, ref, pin)'),
         ('m', 'svc', 'db', 'PIN hash, wrong tries (locked after 5)'),
         ('r', 'svc', 'ui', 'identity token, 30 minutes'),
         ('m', 'g', 'ui', 'open "My Prescriptions"'),
         ('m', 'ui', 'api', 'GET /api/patients/me/prescriptions  (JWT + identity token)'),
         ('s', 'api', 'token valid? role PATIENT? own record or own child?'),
         ('m', 'svc', 'db', 'SELECT documents that were sent to this patient'),
         ('r', 'svc', 'ui', '200 OK  list'),
         ('r', 'ui', 'g', 'view, download or print'),
         ('m', 'g', 'ui', 'press "Log out"'),
         ('s', 'ui', 'delete the token and the chosen person'),
         ('r', 'ui', 'g', 'back to the login page'),
         ('n', 'ui', 'db', 'JWT is stateless: an old token stops working after 8 hours, and at check-out the room login is closed')],
        gap=230,
        source='Source: AuthController, TokenService, ForgotPasswordController (V36), PortalController, PortalIdentityService (V38), IssuedPrescriptionController (V41), utils/auth.js')


def seq_prescription():
    return sequence(
        'GuestCare – Sequence diagram: the prescription document is issued and sent',
        'Saving a visit publishes nothing. Issuing and sending are separate steps of the doctor; neither changes the stock.',
        [('doc', 'Doctor', 'actor'), ('ui', 'Encounter page (React)', 'obj'), ('api', 'IssuedPrescriptionController', 'obj'),
         ('svc', 'IssuedPrescriptionService', 'obj'), ('dss', 'MedicationSafetyService', 'obj'), ('db', 'PostgreSQL', 'obj'),
         ('g', 'Patient (own PIN)', 'actor')],
        [('m', 'doc', 'ui', '"Prescription" on a saved visit'),
         ('m', 'ui', 'api', 'GET /api/encounters/{id}/prescription'),
         ('m', 'api', 'svc', 'preview(visit)'),
         ('m', 'svc', 'dss', 'check every medicine again'),
         ('r', 'dss', 'svc', 'open warnings, incomplete checks'),
         ('r', 'svc', 'ui', 'A4 preview + what must be confirmed'),
         ('m', 'doc', 'ui', 'confirm, give the reason, press "Issue"'),
         ('m', 'ui', 'api', 'POST /api/encounters/{id}/prescription'),
         ('alt', '[visit changed meanwhile, or a warning is not confirmed]'),
         ('r', 'svc', 'ui', '409 Conflict + what is missing'),
         ('else', '[everything confirmed]'),
         ('m', 'svc', 'db', 'INSERT issued_prescription (content is frozen)'),
         ('opt', '[an earlier revision exists]'),
         ('m', 'svc', 'db', 'UPDATE earlier revision = SUPERSEDED'),
         ('end',),
         ('r', 'svc', 'ui', 'document number and revision'),
         ('end',),
         ('m', 'doc', 'ui', 'press "Send to Patient"'),
         ('m', 'ui', 'api', 'POST /api/issued-prescriptions/{id}/send'),
         ('m', 'svc', 'db', 'UPDATE sent_at, times_sent (never a second copy)'),
         ('m', 'g', 'api', 'GET /api/patients/me/prescriptions  (JWT + identity token)'),
         ('r', 'api', 'g', 'only documents that were sent to this patient, with the mark "New"'),
         ('m', 'g', 'api', 'GET …/{id}/html or …/{id}/pdf'),
         ('r', 'api', 'g', 'the same finished document')],
        gap=235, source='Source: IssuedPrescriptionController, IssuedPrescriptionService, PrescriptionDocument (Flyway V41), MyPrescriptions.js')


# ================================================================== DATA FLOW + ARCHITECTURE
def data_flow():
    d = D(1700, 1060)
    d.text('GuestCare – Architecture and data flow: two separate systems', 850, 34, 22, True, w=1300, h=32)
    d.text('Only a name and a room number go from the hotel to the clinic. Nothing goes back.', 850, 64, 14, False, w=1100, color='#555555')
    hotel_c, clinic_c, ext_c = ('#fde9d9', '#d79b00'), ('#e8f1fb', BLUE_S), ('#f5f5f5', '#666666')
    d.box(40, 230, 420, 610, 'HOTEL SYSTEM', fill=hotel_c[0], stroke=hotel_c[1], size=15)
    d.box(640, 230, 660, 610, 'CLINIC SYSTEM', fill=clinic_c[0], stroke=clinic_c[1], size=15)
    d.box(1400, 230, 260, 610, 'OUTSIDE SERVICES', fill=ext_c[0], stroke=ext_c[1], size=15)

    def node(title, lines, cx, y, w, h, stroke='#666666', fill='#ffffff'):
        b = d.box(cx - w / 2, y, w, h, title, fill=fill, stroke=stroke, size=13)
        for i, l in enumerate(lines):
            d.text(l, cx, y + 44 + i * 19, 11.5, w=w - 10)
        return b

    def flow(a, b, label=None, lx=0, ly=0, color='#333333', dashed=False, pts=None):
        d.line(_pt(d, *a), _pt(d, *b), end='arrow', color=color, dashed=dashed, pts=pts or [])
        if label:
            for i, l in enumerate(label.split('\n')):
                d.text(l, lx, ly + i * 16, 11, w=int(6.6 * len(l)) + 10, color=color)

    d.actor('Hotel reception', 130, 130)
    d.actor('Guest / patient', 790, 130)
    d.actor('Nurse', 1000, 130)
    d.actor('Doctor', 1190, 130)
    node('Hotel desk  /hotel', ['check-in, check-out, room password,', 'hotel statistics'], 250, 280, 340, 90)
    node('API  /api/hotel/**, /api/stays', ['role HOTEL only', 'packages hotel, stay'], 250, 450, 340, 90)
    node('Database schema "hotel"', ['guest_stays, employees', '(passport, phone, dates …)'], 250, 710, 340, 95, stroke=hotel_c[1])
    node('Patient portal', ['own PIN; register,', 'prescriptions, bookings'], 790, 280, 240, 90)
    node('Staff pages', ['visits, prescriptions, decision support,', 'emergencies, follow-ups'], 1120, 280, 310, 90)
    node('API  /api/** of the clinic', ['roles DOCTOR, NURSE, PATIENT (with identity token); role HOTEL → 403',
                                      'visits · prescriptions · DSS · emergencies · follow-ups · updates'], 970, 450, 620, 90)
    node('Database schema "public"', ['patients, patient_stays, encounters, prescriptions,', 'issued_prescriptions, emergency_alerts, dss_rules …'],
         970, 710, 620, 95, stroke=clinic_c[1])
    flow((130, 190), (130, 280)); flow((790, 190), (790, 280)); flow((1000, 190), (1080, 280)); flow((1190, 190), (1160, 280))
    flow((250, 370), (250, 450)); flow((790, 370), (790, 450)); flow((1120, 370), (1120, 450))
    flow((250, 540), (250, 710)); flow((970, 540), (970, 710))
    node('HotelGuestDirectory', ['name + room number', '+ random reference'], 550, 580, 170, 85, stroke='#b85450', fill='#fff2cc')
    flow((420, 500), (550, 580), pts=[(550, 500)], color='#b85450')
    flow((635, 622), (720, 540), pts=[(720, 622)], color='#b85450')
    d.text('the only connection', 550, 684, 11, True, w=150, color='#b85450')
    d.text('(checked by ArchitectureBoundaryTests)', 550, 702, 10, False, w=230, color='#b85450')
    for y, title, lines in ((275, 'RxNav (NLM)', ['medicine name →', '← ingredients, ATC class']),
                            (385, 'PubMed, WHO, ECDC,', ['EMA, FDA', '← headlines with links']),
                            (495, 'OpenStreetMap', ['map tiles; address', 'of a position, on request']),
                            (605, 'Brevo (e-mail)', ['address + code →', 'never medical data']),
                            (715, 'Gemini, Azure (optional)', ['interpreter, form scan,', 'health questions'])):
        node(title, lines, 1530, y, 220, 92)
    for y in (431, 651, 761):
        flow((1280, 495), (1420, y), pts=[(1350, 495), (1350, y)])
    flow((1280, 495), (1420, 321), pts=[(1350, 495), (1350, 321)])
    flow((1275, 325), (1420, 541), pts=[(1330, 325), (1330, 541)], dashed=True)
    d.note(['How to read it',
            'Solid arrow = request through the backend · dashed = directly from the browser (map).',
            'Shared for signing in only: users, login_codes, password_reset_requests.',
            'The application uses one database user for both schemas; the border is enforced in API, code and tests.',
            'Prescriptions reach the patient only in the portal, never by e-mail. Emergency reports work without login and without PIN.'],
           40, 880, 1620, 120)
    return d


# ================================================================== UML ACTIVITY DIAGRAM
def activity():
    lanes = [('Hotel reception', '#fde9d9'), ('Guest (patient portal)', '#e1d5e7'), ('Nurse', '#d5e8d4'), ('Doctor', '#dae8fc')]
    lw, top, H = 330, 80, 1720
    d = D(60 + lw * len(lanes) + 40, H)
    d.text('GuestCare – Activity diagram: from hotel check-in to the clinic visit and check-out', d.w / 2, 34, 20, True, w=d.w - 80, h=30)
    cx = {}
    for i, (name, fill) in enumerate(lanes):
        d.box(60 + i * lw, top, lw, H - top - 30, name, fill=fill, stroke='#999999', size=14)
        cx[i] = 60 + i * lw + lw / 2

    def go(a, b, label=None, pts=None):
        d.line(a, b, end='arrow', pts=pts or [], color='#333333', label=label)

    start = d.circle('', cx[0], 140, 13, fill='#000000')
    a1 = d.action('Check the guest in: room, stay dates, passport (or exception: name + phone + reason)', cx[0], 225, 260, 70)
    a2 = d.action('Room login opens; give the room password (the clinic is not involved)', cx[0], 340, 260, 62)
    go(start, a1); go(a1, a2)
    b1 = d.action('Log in with room number + password', cx[1], 340, 240, 50)
    go(a2, b1)
    q1 = d.rel('first time?', cx[1], 440, 120, 64)
    go(b1, q1)
    b2 = d.action('Register for care; set a PIN with the code sent by e-mail', cx[1] + 0, 545, 240, 50)
    go(q1, b2, 'yes')
    b3 = d.action('Choose who in the room is using the clinic; enter the PIN', cx[1], 645, 260, 56)
    go(b2, b3)
    go(q1, b3, 'no', pts=[(cx[1] + 150, 440), (cx[1] + 150, 645)])
    b4 = d.action('Fill in the health form in their own language', cx[1], 750, 250, 52)
    b5 = d.action('Request a 30-minute slot in the clinic hours', cx[1], 850, 250, 52)
    go(b3, b4); go(b4, b5)
    n1 = d.action('Confirm or decline the booking request', cx[2], 850, 240, 52)
    go(b5, n1)
    q2 = d.rel('confirmed?', cx[2], 955, 120, 64)
    go(n1, q2)
    go(q2, b5, 'no – choose another slot', pts=[(cx[1], 955)])
    n2 = d.action('Verify the health form; record vital signs before the visit (optional)', cx[2], 1065, 260, 62)
    go(q2, n2, 'yes')
    c1 = d.action('Start the visit from the booking; read the form and the vitals', cx[3], 1065, 260, 62)
    go(n2, c1)
    c2 = d.action('Examine, diagnose; see decision-support hints (the doctor decides)', cx[3], 1175, 260, 62)
    c3 = d.action('Prescribe and save (stock, follow-up); issue the prescription and send it to the portal', cx[3], 1290, 270, 72)
    go(c1, c2); go(c2, c3)
    q3 = d.rel('follow-up?', cx[3], 1400, 120, 64)
    go(c3, q3)
    go(q3, b5, 'yes – next visit', pts=[(cx[3] + 150, 1400), (cx[3] + 150, 795), (cx[1] + 60, 795), (cx[1] + 60, 824)])
    r1 = d.action('Check the guest out: the room login is closed', cx[0], 1500, 260, 56)
    go(q3, r1, 'no', pts=[(cx[3], 1500)])
    end = d.circle('', cx[0], 1600, 15, fill='#ffffff')
    d.circle('', cx[0], 1600, 9, fill='#000000')
    go(r1, end)
    d.text('Emergencies skip this flow: the guest calls the doctor directly (see the emergency sequence diagram).',
           d.w / 2, H - 12, 12, False, w=d.w - 80, color='#555555')
    return d


def write(d, name):
    os.makedirs(OUT, exist_ok=True)
    base = os.path.join(OUT, name)
    for it in d.items:
        pass
    with open(base + '.drawio', 'w', encoding='utf-8') as f:
        f.write(to_drawio(d, name))
    with open(base + '.svg', 'w', encoding='utf-8') as f:
        f.write(to_svg(d))
    png(base + '.svg', base + '.png', d.w, d.h)
    print('wrote', base + '.drawio / .svg / .png')


if __name__ == '__main__':
    which = sys.argv[1:] or ['eer', 'use', 'class', 'pipeline', 'flow', 'seq', 'activity']
    if 'eer' in which:
        write(eer(), 'guestcare-eer')
    if 'use' in which:
        write(use_case(), 'guestcare-use-case')
    if 'class' in which:
        write(class_diagram(), 'guestcare-class')
    if 'pipeline' in which:
        write(pipeline(), 'guestcare-pipeline')
    if 'flow' in which:
        write(data_flow(), 'guestcare-data-flow')
    if 'seq' in which:
        write(seq_prescription(), 'guestcare-sequence-prescription')
        write(seq_booking(), 'guestcare-sequence-booking')
        write(seq_emergency(), 'guestcare-sequence-emergency')
        write(seq_visit(), 'guestcare-sequence-visit-prescription')
        write(seq_session(), 'guestcare-sequence-patient-session')
    if 'activity' in which:
        write(activity(), 'guestcare-activity-checkin-to-visit')
