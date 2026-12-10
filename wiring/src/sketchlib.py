"""Hand-drawn ("rough") drawing helpers on top of PyMuPDF.

Every line is drawn as a slightly wobbly Bezier path, boxes get double
strokes with overshooting corners, text uses the Windows "Segoe Print"
handwriting font, and pages get a graph-paper background.
"""
import math
import random

import pymupdf

FONT = r"C:\Windows\Fonts\segoepr.ttf"
FONTB = r"C:\Windows\Fonts\segoeprb.ttf"
FONTM = r"C:\Windows\Fonts\consola.ttf"
W, H = 842, 595  # A4 landscape, points

PAPER = (0.992, 0.976, 0.925)
GRID = (0.80, 0.87, 0.94)
GRID2 = (0.68, 0.79, 0.90)
INK = (0.11, 0.14, 0.30)
PENCIL = (0.36, 0.36, 0.42)
REDPEN = (0.80, 0.10, 0.10)
NOTEFILL = (1.0, 0.95, 0.62)
WARNFILL = (1.0, 0.89, 0.87)
BLUEFILL = (0.85, 0.91, 0.98)
GREENFILL = (0.86, 0.95, 0.86)
BOARD = (0.80, 0.86, 0.95)

WIRE = {
    "red": (0.88, 0.14, 0.10),
    "darkred": (0.55, 0.03, 0.17),
    "black": (0.08, 0.08, 0.08),
    "yellow": (1.00, 0.80, 0.04),
    "green": (0.10, 0.62, 0.22),
    "blue": (0.12, 0.40, 0.90),
    "orange": (0.98, 0.55, 0.05),
    "grey": (0.55, 0.55, 0.58),
}
WNAME = {"red": "red", "darkred": "dark red", "black": "black", "yellow": "yellow",
         "green": "green", "blue": "blue", "orange": "orange", "grey": "grey"}


def dk(c, f=0.45):
    return tuple(x * f for x in c)


class Sketch:
    def __init__(self, doc, seed):
        self.page = doc.new_page(width=W, height=H)
        self.rng = random.Random(seed)
        self.sh = self.page.new_shape()
        self.font = pymupdf.Font(fontfile=FONT)
        self.fontb = pymupdf.Font(fontfile=FONTB)
        self.fontm = pymupdf.Font(fontfile=FONTM)
        self.texts = []
        self._paper()

    # ------------------------------------------------------------ basics
    def g(self, s):
        return self.rng.gauss(0, s)

    def _paper(self):
        sh = self.sh
        sh.draw_rect(self.page.rect)
        sh.finish(fill=PAPER, color=None, width=0)
        for x in range(10, W, 10):
            sh.draw_line((x, 0), (x, H))
            sh.finish(color=GRID2 if x % 50 == 0 else GRID, width=0.5 if x % 50 == 0 else 0.25)
        for y in range(5, H, 10):
            sh.draw_line((0, y), (W, y))
            sh.finish(color=GRID2 if (y - 5) % 50 == 0 else GRID,
                      width=0.5 if (y - 5) % 50 == 0 else 0.25)
        # hand-drawn sheet border
        self.box(14, 14, W - 28, H - 28, INK, width=1.1, passes=2)

    def _path(self, pts, rough=1.0, seglen=55):
        out = []
        for (x0, y0), (x1, y1) in zip(pts, pts[1:]):
            L = math.hypot(x1 - x0, y1 - y0)
            if L < 0.01:
                continue
            ux, uy = (x1 - x0) / L, (y1 - y0) / L
            nx, ny = -uy, ux
            n = max(1, int(L / seglen + 0.5))
            prev = (x0, y0)
            for i in range(1, n + 1):
                t = i / n
                if i < n:
                    o = self.g(0.55 * rough)
                    p = (x0 + (x1 - x0) * t + nx * o, y0 + (y1 - y0) * t + ny * o)
                else:
                    p = (x1, y1)
                ax, ay = prev
                bx, by = p
                bow = min(1.7, (L / n) * 0.025) * rough
                o1, o2 = self.g(bow), self.g(bow)
                c1 = (ax + (bx - ax) / 3 + nx * o1, ay + (by - ay) / 3 + ny * o1)
                c2 = (ax + 2 * (bx - ax) / 3 + nx * o2, ay + 2 * (by - ay) / 3 + ny * o2)
                out.append((prev, c1, c2, p))
                prev = p
        return out

    def _emit(self, segs, color, width, opacity=1.0, dashes=None):
        if not segs:
            return
        for a, c1, c2, b in segs:
            self.sh.draw_bezier(a, c1, c2, b)
        self.sh.finish(color=color, width=width, closePath=False, lineCap=1, lineJoin=1,
                       stroke_opacity=opacity, dashes=dashes)

    def line(self, p, q, color=INK, width=1.2, passes=2, rough=1.0, over=2.0, dashes=None):
        (x0, y0), (x1, y1) = p, q
        L = math.hypot(x1 - x0, y1 - y0) or 1.0
        ux, uy = (x1 - x0) / L, (y1 - y0) / L
        for k in range(passes):
            e0 = self.rng.uniform(-over * 0.3, over) if over else 0
            e1 = self.rng.uniform(-over * 0.3, over) if over else 0
            j = 0.45 * rough if over else 0
            pp = (x0 - ux * e0 + self.g(j), y0 - uy * e0 + self.g(j))
            qq = (x1 + ux * e1 + self.g(j), y1 + uy * e1 + self.g(j))
            self._emit(self._path([pp, qq], rough), color,
                       width if k == 0 else width * 0.7, 1.0 if k == 0 else 0.55, dashes)

    def poly(self, pts, color=INK, width=1.2, rough=0.8, dashes=None):
        self._emit(self._path(pts, rough), color, width, 1.0, dashes)

    def dot(self, p, color=INK, r=2.3):
        self.sh.draw_circle(p, r)
        self.sh.finish(fill=color, color=color, width=0.4)

    # ------------------------------------------------------------ wires
    def wire(self, pts, col, width=2.1, dots=(True, True), dashes=None):
        segs = self._path(pts, rough=0.7)
        c = WIRE[col]
        edge = (0, 0, 0) if col == "black" else dk(c, 0.5)
        self._emit(segs, edge, width + (0.7 if col == "black" else 1.5), dashes=dashes)
        self._emit(segs, c, width, dashes=dashes)
        if dots[0]:
            self.dot(pts[0], dk(c, 0.6) if col != "black" else (0, 0, 0))
        if dots[1]:
            self.dot(pts[-1], dk(c, 0.6) if col != "black" else (0, 0, 0))

    def nc_cross(self, p, size=6):
        x, y = p
        self.line((x - size, y - size), (x + size, y + size), REDPEN, 1.8, 1, over=1)
        self.line((x - size, y + size), (x + size, y - size), REDPEN, 1.8, 1, over=1)

    # ------------------------------------------------------------ shapes
    def box(self, x, y, w, h, color=INK, fill=None, width=1.3, passes=2, fill_op=0.65, dashes=None):
        if fill:
            j = lambda: self.g(1.0)
            pts = [(x + j(), y + j()), (x + w + j(), y + j()), (x + w + j(), y + h + j()),
                   (x + j(), y + h + j())]
            self.sh.draw_polyline(pts + [pts[0]])
            self.sh.finish(fill=fill, color=None, fill_opacity=fill_op, closePath=True, width=0)
        c = [(x, y), (x + w, y), (x + w, y + h), (x, y + h)]
        over = min(3.0, 0.08 * min(w, h) + 0.5)
        for i in range(4):
            self.line(c[i], c[(i + 1) % 4], color, width, passes, over=over, dashes=dashes)

    def circle(self, cx, cy, r, color=INK, width=1.2, fill=None, fill_op=0.65, passes=1):
        if fill:
            self.sh.draw_circle((cx, cy), r)
            self.sh.finish(fill=fill, color=None, fill_opacity=fill_op, width=0)
        for _ in range(passes):
            n = max(18, int(2 * math.pi * r / 3))
            a0 = self.rng.uniform(0, 2 * math.pi)
            sweep = 2 * math.pi * self.rng.uniform(1.03, 1.09)
            ph = self.rng.uniform(0, 6.28)
            amp = self.rng.uniform(0.015, 0.04)
            nz = min(0.3, r * 0.04)
            pts = []
            for i in range(n + 1):
                a = a0 + sweep * i / n
                rr = r * (1 + amp * math.sin(2 * a + ph)) + self.g(nz)
                pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
            self.sh.draw_polyline(pts)
            self.sh.finish(color=color, width=width, closePath=False, lineCap=1, lineJoin=1)

    def arrow(self, p, q, color=INK, width=1.3, head=7, dashes=None):
        self.line(p, q, color, width, 1, over=0, dashes=dashes)
        self.head(p, q, color, width, head)

    def head(self, p, q, color=INK, width=1.3, head=7):
        ang = math.atan2(q[1] - p[1], q[0] - p[0])
        for s in (1, -1):
            a = ang + math.pi - s * 0.45
            self.line(q, (q[0] + head * math.cos(a), q[1] + head * math.sin(a)), color, width, 1, over=0)

    # ------------------------------------------------------------ text
    def tw(self, s, size=9, bold=False, mono=False):
        f = self.fontm if mono else (self.fontb if bold else self.font)
        return f.text_length(s, fontsize=size)

    def text(self, x, y, s, size=9, color=INK, bold=False, align="l", rot=None, mono=False):
        w = self.tw(s, size, bold, mono)
        if align == "c":
            x -= w / 2
        elif align == "r":
            x -= w
        if rot is None:
            rot = self.g(0.3)
        self.texts.append((x, y, s, size, color, "mono" if mono else bold, rot))
        return w

    def wrap(self, s, width, size, bold=False):
        lines = []
        for para in s.split("\n"):
            cur = ""
            for wd in para.split(" "):
                t = (cur + " " + wd).strip()
                if self.tw(t, size, bold) <= width or not cur:
                    cur = t
                else:
                    lines.append(cur)
                    cur = wd
            lines.append(cur)
        return lines

    def para(self, x, y, s, width, size=8, color=INK, lh=1.6, bold=False):
        lines = self.wrap(s, width, size, bold)
        for i, l in enumerate(lines):
            self.text(x, y + i * size * lh, l, size, color, bold)
        return y + len(lines) * size * lh

    def tag(self, cx, cy, s, size=7.6, color=INK, fill=PAPER, border=None, bold=False, pad=4, align="c"):
        w = self.tw(s, size, bold)
        h = size * 1.55
        if align == "c":
            x = cx - w / 2 - pad
        elif align == "l":
            x = cx
        else:
            x = cx - w - 2 * pad
        self.box(x, cy - h / 2, w + 2 * pad, h, border or color, fill=fill, width=0.9, passes=1, fill_op=1.0)
        self.text(x + pad, cy + size * 0.33, s, size, color, bold, rot=0)
        return (x, cy - h / 2, w + 2 * pad, h)

    def warn_icon(self, x, y, s=11, color=REDPEN):
        self.line((x, y + s), (x + s / 2, y), color, 1.3, 1, over=0.5)
        self.line((x + s / 2, y), (x + s, y + s), color, 1.3, 1, over=0.5)
        self.line((x + s, y + s), (x, y + s), color, 1.3, 1, over=0.5)
        self.text(x + s / 2, y + s - 1.5, "!", s * 0.72, color, bold=True, align="c", rot=0)

    def note(self, x, y, w, title, body, kind="note", size=7.4):
        """Sticky note. kind: note | warn | conflict | info. Returns bottom y."""
        fill = {"note": NOTEFILL, "warn": WARNFILL, "conflict": WARNFILL, "info": BLUEFILL,
                "ok": GREENFILL}[kind]
        border = REDPEN if kind in ("warn", "conflict") else INK
        tcol = REDPEN if kind in ("warn", "conflict") else INK
        lines = self.wrap(body, w - 14, size)
        h = 22 + len(lines) * size * 1.62 + 4
        self.box(x, y, w, h, border, fill=fill, width=1.0, passes=1, fill_op=0.9)
        tx = x + 7
        if kind in ("warn", "conflict"):
            self.warn_icon(x + 6, y + 5, 10)
            tx = x + 21
        self.text(tx, y + 14, title, size + 0.8, tcol, bold=True)
        for i, l in enumerate(lines):
            self.text(x + 7, y + 27 + i * size * 1.62, l, size, INK, rot=self.g(0.08))
        return y + h

    def checkbox(self, x, y, s=7.5, color=INK):
        self.box(x, y - s, s, s, color, width=0.9, passes=1)

    # ------------------------------------------------------------ symbols
    def resistor(self, p, q, label=None, color=INK, side=1, size=7.4):
        (x0, y0), (x1, y1) = p, q
        L = math.hypot(x1 - x0, y1 - y0)
        ux, uy = (x1 - x0) / L, (y1 - y0) / L
        nx, ny = -uy, ux
        zl = min(32, L * 0.6)
        a = (L - zl) / 2
        pts = [p, (x0 + ux * a, y0 + uy * a)]
        k = 7
        for i in range(1, k + 1):
            t = a + zl * (i - 0.5) / k
            s = 4.2 if i % 2 else -4.2
            pts.append((x0 + ux * t + nx * s, y0 + uy * t + ny * s))
        pts += [(x0 + ux * (a + zl), y0 + uy * (a + zl)), q]
        self._emit(self._path(pts, 0.35, 200), color, 1.35)
        if label:
            mx, my = (x0 + x1) / 2, (y0 + y1) / 2
            if abs(uy) < 0.5:  # horizontal
                self.text(mx, my - 8 * side + (size * 0.35 if side < 0 else 0) + (6 if side < 0 else 0),
                          label, size, color, bold=True, align="c")
            else:
                if side > 0:
                    self.text(mx + 9, my + size * 0.35, label, size, color, bold=True, align="l")
                else:
                    self.text(mx - 9, my + size * 0.35, label, size, color, bold=True, align="r")

    def ground(self, x, y, color=INK, label=None):
        self.line((x, y), (x, y + 7), color, 1.3, 1, over=0)
        for i, hw in enumerate([9, 6, 2.8]):
            self.line((x - hw, y + 7 + i * 3.6), (x + hw, y + 7 + i * 3.6), color, 1.3, 1, over=0.4)
        if label:
            self.text(x + 12, y + 14, label, 6.8, PENCIL)

    def switch(self, p, q, nc=True, label=None, color=INK, sub=None):
        (x0, y), (x1, _) = p, q
        self.circle(x0, y, 2.7, color, 1.1, fill=PAPER, fill_op=1)
        self.circle(x1, y, 2.7, color, 1.1, fill=PAPER, fill_op=1)
        mx = (x0 + x1) / 2
        if nc:
            by = y + 4.5
            self.line((x0 - 3, by), (x1 + 3, by), color, 1.6, 1, over=0.5)
            self.line((mx, by), (mx, y - 11), color, 1.2, 1, over=0, dashes="[2 2] 0")
            self.line((mx - 5, y - 11), (mx + 5, y - 11), color, 1.4, 1, over=0.3)
            top = y - 15
        else:
            by = y - 7
            self.line((x0 - 3, by), (x1 + 3, by), color, 1.6, 1, over=0.5)
            self.line((mx, by), (mx, y - 18), color, 1.2, 1, over=0, dashes="[2 2] 0")
            self.line((mx - 5, y - 18), (mx + 5, y - 18), color, 1.4, 1, over=0.3)
            top = y - 22
        if label:
            self.text(mx, top - 4, label, 7.6, color, bold=True, align="c")
        if sub:
            self.text(mx, y + 17, sub, 6.8, PENCIL, align="c")

    def fuse(self, p, q, color=INK):
        (x0, y), (x1, _) = p, q
        mx = (x0 + x1) / 2
        self.line((x0, y), (x1, y), color, 1.3, 1, over=0)
        self.box(mx - 13, y - 5, 26, 10, color, fill=(1, 0.75, 0.75), width=1.2, passes=1)

    def diode(self, p, q, color=INK, size=6.5, led=False):
        (x0, y0), (x1, y1) = p, q
        L = math.hypot(x1 - x0, y1 - y0)
        ux, uy = (x1 - x0) / L, (y1 - y0) / L
        nx, ny = -uy, ux
        mx, my = (x0 + x1) / 2, (y0 + y1) / 2
        a = (mx - ux * size, my - uy * size)
        b = (mx + ux * size, my + uy * size)
        self.line(p, a, color, 1.3, 1, over=0)
        self.line(b, q, color, 1.3, 1, over=0)
        t1 = (a[0] + nx * size, a[1] + ny * size)
        t2 = (a[0] - nx * size, a[1] - ny * size)
        self.sh.draw_polyline([t1, b, t2, t1])
        self.sh.finish(color=color, width=1.2, fill=(1, 1, 1) if not led else (1, 0.55, 0.55),
                       closePath=True, lineJoin=1)
        self.line((b[0] + nx * size, b[1] + ny * size), (b[0] - nx * size, b[1] - ny * size), color, 2.0, 1, over=0.4)
        if led:
            for off in (-3, 4):
                s0 = (mx + nx * (size + 2) + ux * off, my + ny * (size + 2) + uy * off)
                s1 = (s0[0] + nx * 8 + ux * 5, s0[1] + ny * 8 + uy * 5)
                self.arrow(s0, s1, color, 1.0, 4)

    def cap(self, p, q, color=INK):
        (x0, y0), (x1, y1) = p, q
        L = math.hypot(x1 - x0, y1 - y0)
        ux, uy = (x1 - x0) / L, (y1 - y0) / L
        nx, ny = -uy, ux
        mx, my = (x0 + x1) / 2, (y0 + y1) / 2
        a = (mx - ux * 2.5, my - uy * 2.5)
        b = (mx + ux * 2.5, my + uy * 2.5)
        self.line(p, a, color, 1.3, 1, over=0)
        self.line(b, q, color, 1.3, 1, over=0)
        for c in (a, b):
            self.line((c[0] + nx * 7, c[1] + ny * 7), (c[0] - nx * 7, c[1] - ny * 7), color, 1.8, 1, over=0.3)

    def motor(self, cx, cy, r=20, label=None):
        self.box(cx + r - 4, cy - r * 0.75, r * 2.2, r * 1.5, INK, fill=(1, 0.86, 0.25), width=1.2, passes=1)
        self.circle(cx, cy, r, INK, 1.4, fill=(0.88, 0.88, 0.9), fill_op=1, passes=2)
        self.text(cx, cy + 6, "M", 16, INK, bold=True, align="c", rot=0)
        if label:
            self.text(cx + r * 1.1, cy + r + 14, label, 8, INK, bold=True, align="c")

    def mosfet(self, x, y, color=INK):
        """N-channel MOSFET. (x, y) = gate lead start. Returns pin dict."""
        self.circle(x + 26, y, 19, color, 1.1)
        self.line((x, y), (x + 15, y), color, 1.3, 1, over=0)
        self.line((x + 15, y - 11), (x + 15, y + 11), color, 1.6, 1, over=0)
        for a, b in ((-12, -6), (-3, 3), (6, 12)):
            self.line((x + 20, y + a), (x + 20, y + b), color, 1.8, 1, over=0)
        self.poly([(x + 20, y - 9), (x + 34, y - 9), (x + 34, y - 30)], color, 1.3, 0.3)
        self.poly([(x + 20, y + 9), (x + 34, y + 9), (x + 34, y + 30)], color, 1.3, 0.3)
        self.poly([(x + 34, y + 9), (x + 34, y), (x + 21, y)], color, 1.1, 0.3)
        self.head((x + 34, y), (x + 21, y), color, 1.1, 5)
        self.text(x + 5, y - 5, "G", 7.5, color, bold=True, align="c", rot=0)
        self.text(x + 40, y - 22, "D", 7.5, color, bold=True, rot=0)
        self.text(x + 40, y + 26, "S", 7.5, color, bold=True, rot=0)
        return {"G": (x, y), "D": (x + 34, y - 30), "S": (x + 34, y + 30)}

    # ------------------------------------------------------------ parts
    def module(self, x, y, w, h, title, sub=None, fill=BOARD, tsize=9.5):
        self.box(x, y, w, h, INK, fill=fill, width=1.4)
        self.text(x + w / 2, y + 15, title, tsize, INK, bold=True, align="c")
        if sub:
            self.text(x + w / 2, y + 27, sub, 6.9, PENCIL, align="c")

    def pins(self, x, y, names, side="r", dy=20, size=7.6):
        """Draw header pins on a module edge. side 'r' = pins on right edge (labels inside, to the left)."""
        out = {}
        for i, nm in enumerate(names):
            py = y + i * dy
            self.circle(x, py, 2.8, INK, 1.0, fill=(1, 1, 1), fill_op=1)
            if side == "r":
                self.text(x - 6, py + size * 0.35, nm, size, INK, align="r", rot=0)
            else:
                self.text(x + 6, py + size * 0.35, nm, size, INK, align="l", rot=0)
            out[nm] = (x, py)
        return out

    def esp32(self, x, y, w, h, title="ESP32 DevKit V1", sub=None):
        self.box(x, y, w, h, INK, fill=(0.24, 0.27, 0.33), width=1.5, fill_op=0.18)
        mw = min(w * 0.62, 90)
        self.box(x + w / 2 - mw / 2, y + 8, mw, min(46, h * 0.22), INK, fill=(0.82, 0.82, 0.84), width=1.0, passes=1, fill_op=0.9)
        self.text(x + w / 2, y + 8 + min(46, h * 0.22) / 2 + 3, "ESP32", 8, PENCIL, bold=True, align="c", rot=0)
        self.box(x + w / 2 - 10, y + h - 3, 20, 10, INK, fill=(0.75, 0.75, 0.78), width=1.0, passes=1)
        self.text(x + w / 2, y + h + 17, "USB", 6.5, PENCIL, align="c", rot=0)
        self.text(x + w / 2, y + 8 + min(46, h * 0.22) + 16, title, 8.6, INK, bold=True, align="c")
        if sub:
            self.text(x + w / 2, y + 8 + min(46, h * 0.22) + 27, sub, 6.6, PENCIL, align="c")

    # ------------------------------------------------------------ page furniture
    def header(self, n, total, title, subtitle):
        self.text(34, 50, title, 20, INK, bold=True, rot=-0.3)
        tw = self.tw(title, 20, True)
        self._emit(self._path([(30, 58), (40 + tw, 57.5)], 1.6, 45), REDPEN, 1.7)
        self.text(36, 75, subtitle, 9, PENCIL)
        self.circle(797, 42, 19, INK, 1.4, passes=2)
        self.text(797, 49, str(n), 17, INK, bold=True, align="c", rot=0)
        self.text(797, 72, f"of {total}", 7, PENCIL, align="c")

    def titleblock(self, n, total, src):
        x, y, w, h = 560, 536, 266, 45
        self.box(x, y, w, h, INK, fill=PAPER, width=1.1, fill_op=1, passes=1)
        self.line((x, y + 16), (x + w, y + 16), INK, 0.8, 1, over=1)
        self.line((x + 158, y), (x + 158, y + 16), INK, 0.8, 1, over=1)
        self.text(x + 5, y + 12, "ROBOCAR · Group 1 · wiring sketch", 7, INK, bold=True, rot=0)
        self.text(x + 163, y + 12, f"sheet {n}/{total} · 24 Nov 2026", 6.6, PENCIL, rot=0)
        self.text(x + 5, y + 29, "source: " + src, 6.6, PENCIL, rot=0)
        self.text(x + 5, y + 41, "Engineering Design & Analysis · Taylor's", 6.6, PENCIL, rot=0)

    def done(self):
        self.sh.commit()
        for (x, y, s, size, color, bold, rot) in self.texts:
            if bold == "mono":
                fn, ff = "cons", FONTM
            else:
                fn, ff = ("spb", FONTB) if bold else ("sp", FONT)
            if rot in (90, 270):
                self.page.insert_text((x, y), s, fontsize=size, fontname=fn, fontfile=ff,
                                      color=color, rotate=rot)
                continue
            morph = (pymupdf.Point(x, y), pymupdf.Matrix(rot)) if abs(rot) > 0.01 else None
            self.page.insert_text((x, y), s, fontsize=size, fontname=fn, fontfile=ff,
                                  color=color, morph=morph)
