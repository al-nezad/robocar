"""Build ROBOCAR_Breadboard_Wiring.pdf - every logic wire on the 30 x 10 (400-hole) breadboard.

The ESP32 sits OFF the breadboard (a 30-pin DevKit is too wide: one pin row would
have no free holes). Every ESP32 pin goes out on a female-to-male jumper. The
breadboard carries the 5 V / 3.3 V / GND rails, the ECHO dividers, the
the join points (IN1+IN3 etc.).

Pin numbers come from pins_final.h and are checked against it below.

    python build_breadboard.py
"""
import os
import re
import sys
from collections import Counter, defaultdict

import pymupdf

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from sketchlib import *  # noqa: E402,F401,F403

OUT = os.path.join(os.path.dirname(HERE), "ROBOCAR_Breadboard_Wiring.pdf")
DATE = "4 Dec 2026"

# ===================================================================== DATA
# Rails. A-side = next to column a (bottom of the drawing, near you).
#        J-side = next to column j (top of the drawing).
RAILNET = {"A+": "5V", "A-": "GND", "J+": "3V3", "J-": "GND"}
RAILTXT = {"A+": "A-side + rail (5 V)", "A-": "A-side - rail (GND)",
           "J+": "J-side + rail (3.3 V)", "J-": "J-side - rail (GND)"}

# Off-board jumpers: (part, at, net, goes_to, colour, jumper, gpio)
#   at = "12c" for a hole, or ("A-", 12) for a rail (number = where it is drawn;
#   any hole on that rail works).
W = []


def w(part, at, net, to, col, jt, gpio=None):
    W.append(dict(part=part, at=at, net=net, to=to, col=col, jt=jt, gpio=gpio))


# Parts that sit ON the breadboard: (part, kind, [(end, net), ...], label)
C = []


def c(part, kind, ends, label="", co=None):
    """co = (x, y, text): label drawn away from the board with a leader line."""
    C.append(dict(part=part, kind=kind, ends=ends, label=label, co=co))


# ---- power + rails
w("power", ("A+", 3), "5V", "LM2596S buck OUT+ (set to 5.0 V first)", "darkred", "M-M")
w("power", ("A-", 2), "GND", "LM2596S buck OUT-", "black", "M-M")
w("power", ("A+", 4), "5V", "ESP32 VIN (left header, bottom pin)", "darkred", "F-M")
w("power", ("A-", 4), "GND", "ESP32 GND (left header, next to VIN)", "black", "F-M")
w("power", ("J+", 20), "3V3", "ESP32 3V3 (right header, bottom pin)", "red", "F-M")
w("power", ("J-", 20), "GND", "ESP32 GND (right header, next to 3V3)", "black", "F-M")
w("power", ("A-", 22), "GND", "L298N #1 FRONT GND screw (with battery -)", "black", "M-M")
w("power", ("A-", 26), "GND", "L298N #2 REAR GND screw (with battery -)", "black", "M-M")
c("power", "jumper", [(("A-", 30), "GND"), (("J-", 30), "GND")], "GND link")

# ---- ultrasonics: (part, name, trig row, trig gpio, echo gpio, trig print, echo print)
US = [("us_f", "FRONT", 2, 13, 32, "D13", "D32"),
      ("us_l", "LEFT", 5, 14, 33, "D14", "D33"),
      ("us_r", "RIGHT", 8, 27, 12, "D27", "D12")]
for part, nm, r, tg, eg, tp, ep in US:
    e = r + 1
    w(part, f"{r}a", f"TRIG_{nm}", f"ESP32 {tp}  (GPIO{tg})", "yellow", "F-M", tg)
    w(part, f"{r}b", f"TRIG_{nm}", f"HC-SR04 {nm}  Trig", "yellow", "F-M")
    w(part, f"{e}a", f"ECHO5_{nm}", f"HC-SR04 {nm}  Echo", "yellow", "F-M")
    c(part, "res", [(f"{e}e", f"ECHO5_{nm}"), (f"{e}f", f"ECHO3_{nm}")], "1k")
    w(part, f"{e}g", f"ECHO3_{nm}", f"ESP32 {ep}  (GPIO{eg})", "yellow", "F-M", eg)
    c(part, "res", [(f"{e}j", f"ECHO3_{nm}"), (("J-", e), "GND")], "2k")
    w(part, ("A+", r), "5V", f"HC-SR04 {nm}  VCC", "darkred", "F-M")
    w(part, ("A-", e), "GND", f"HC-SR04 {nm}  Gnd", "black", "F-M")

# ---- external status LED removed 1 Dec: GPIO2 drives only the on-board blue LED.

# ---- IR (3.3 V, right half)
for part, row, nm, gp, pr in (("ir", 11, "IR LEFT", 36, "VP"), ("ir", 12, "IR RIGHT", 39, "VN")):
    net = nm.replace(" ", "_")
    w(part, f"{row}f", net, f"{nm}  OUT", "yellow", "F-M")
    w(part, f"{row}g", net, f"ESP32 {pr}  (GPIO{gp})", "yellow", "F-M", gp)
    w(part, ("J+", row), "3V3", f"{nm}  VCC", "red", "F-M")
    w(part, ("J-", row), "GND", f"{nm}  GND", "black", "F-M")

# ---- HC-020K slot encoders (1 Dec, replace KY-040). 5 V module: OUT through 1k / 2k divider.
for row, side_, gp, pr, vcc_i, gnd_i, r2_i in ((13, "LEFT", 34, "D34", 14, 12, 14),
                                              (15, "RIGHT", 35, "D35", 15, 15, 15)):
    nm = f"HC-020K {side_}"
    w("enc", f"{row}a", f"ENC5_{side_}", f"{nm}  OUT", "yellow", "F-M")
    c("enc", "res", [(f"{row}e", f"ENC5_{side_}"), (f"{row}f", f"ENC3_{side_}")], "1k")
    w("enc", f"{row}g", f"ENC3_{side_}", f"ESP32 {pr}  (GPIO{gp})", "yellow", "F-M", gp)
    c("enc", "res", [(f"{row}j", f"ENC3_{side_}"), (("J-", r2_i), "GND")], "2k")
    w("enc", ("A+", vcc_i), "5V", f"{nm}  VCC", "darkred", "F-M")
    w("enc", ("A-", gnd_i), "GND", f"{nm}  GND", "black", "F-M")

# ---- MPU-6050
w("mpu", "16f", "SDA", "MPU-6050  SDA", "green", "F-M")
w("mpu", "16g", "SDA", "ESP32 D21  (GPIO21)", "green", "F-M", 21)
w("mpu", "17f", "SCL", "MPU-6050  SCL", "green", "F-M")
w("mpu", "17g", "SCL", "ESP32 D22  (GPIO22)", "green", "F-M", 22)
w("mpu", ("J+", 16), "3V3", "MPU-6050  VCC", "red", "F-M")
w("mpu", ("J-", 16), "GND", "MPU-6050  GND", "black", "F-M")
w("mpu", ("J-", 17), "GND", "MPU-6050  AD0  (= address 0x68)", "black", "F-M")

# ---- GPS
w("gps", "19a", "GPS_TX", "GPS (GY-GPS6MV2)  TX", "blue", "F-M")
w("gps", "19b", "GPS_TX", "ESP32 RX2  (GPIO16)", "blue", "F-M", 16)
w("gps", ("A+", 18), "5V", "GPS  VCC  (board has its own 3.3 V reg.)", "darkred", "F-M")
w("gps", ("A-", 18), "GND", "GPS  GND", "black", "F-M")

# ---- L298N x2, 4 Dec remap: #1 = FRONT axle, #2 = REAR axle. On BOTH boards channel A = LEFT motor,
#      channel B = RIGHT motor. Each GPIO row feeds the SAME pin name on #1 (hole c) and #2 (hole d).
for part, rows in (("l298_a", [(21, 26, "D26", "IN1", "yellow"), (22, 25, "D25", "IN2", "yellow"),
                               (23, 18, "D18", "ENA", "orange")]),
                   ("l298_b", [(24, 17, "TX2", "IN3", "yellow"), (25, 5, "D5", "IN4", "yellow"),
                               (26, 19, "D19", "ENB", "orange")])):
    for row, gp, pr, pin, col in rows:
        net = f"L298_{pin}"
        sig = " (signal pin)" if pin in ("ENA", "ENB") else ""
        w(part, f"{row}a", net, f"ESP32 {pr}  (GPIO{gp})", col, "F-M", gp)
        w(part, f"{row}c", net, f"L298N #1 FRONT  {pin}{sig}", col, "F-M")
        w(part, f"{row}d", net, f"L298N #2 REAR  {pin}{sig}", col, "F-M")

# ---- siren removed 1 Dec: GPIO23 stays unconnected.

# ---- bumpers, master switch and E-stop removed 1 Dec: GPIO15 and GPIO4 stay unconnected.

# ===================================================================== CHECKS
COLS = "abcdefghij"


def parse(h):
    m = re.fullmatch(r"(\d+)([a-j])", h)
    return int(m.group(1)), m.group(2)


def strip(h):
    r, col = parse(h)
    return (r, "L" if col in "abcde" else "R")


ends = []  # (end, net, part, what)
for x in W:
    ends.append((x["at"], x["net"], x["part"], x["to"]))
LEGS = {"led": ["LED long leg (+)", "LED short leg (-)"], "diode": ["1N5819 plain end", "1N5819 STRIPE end"],
        "mosfet": ["IRLZ44N gate (G)", "IRLZ44N drain (D)", "IRLZ44N source (S)"]}
for x in C:
    for i, (e, n) in enumerate(x["ends"]):
        what = LEGS[x["kind"]][i] if x["kind"] in LEGS else f'{x["label"]} ({x["kind"]})'
        ends.append((e, n, x["part"], what))

holes = [e for e, *_ in ends if isinstance(e, str)]
dup = [h for h, k in Counter(holes).items() if k > 1]
assert not dup, f"hole used twice: {dup}"
for h in holes:
    r, _ = parse(h)
    assert 1 <= r <= 30, h

nets = defaultdict(set)
for e, n, *_ in ends:
    if isinstance(e, str):
        nets[strip(e)].add(n)
bad = {k: v for k, v in nets.items() if len(v) > 1}
assert not bad, f"strip with two nets: {bad}"

rails = [e for e, *_ in ends if isinstance(e, tuple)]
dup = [r for r, k in Counter(rails).items() if k > 1]
assert not dup, f"rail spot drawn twice: {dup}"
for (rl, idx), n, *_ in [x for x in ends if isinstance(x[0], tuple)]:
    assert RAILNET[rl] == n, (rl, idx, n)
RAIL_OK = {r for g in (2, 8, 14, 20, 26) for r in range(g, g + 5)}
for rl, idx in rails:
    assert idx in RAIL_OK, f"rail spot {rl} {idx} is in a gap between rail groups"
for rl, k in Counter(r for r, _ in rails).items():
    assert k <= 25, f"rail {rl} needs {k} holes"

hdr = open(os.path.join(HERE, "pins_final.h"), encoding="utf-8").read()
defined = {int(v) for k, v in re.findall(r"#define\s+(\w+)\s+(\d+)", hdr)
           if not k.startswith("PWM")}
used = [x["gpio"] for x in W if x["gpio"] is not None]
assert len(used) == len(set(used)), "GPIO jumpered twice"
ONBOARD = {2}  # GPIO2 = on-board blue LED only, nothing wired to D2
defined -= ONBOARD
assert set(used) == defined, f"GPIO mismatch: extra {set(used) - defined}, missing {defined - set(used)}"

# ===================================================================== GEOMETRY
X1, PX = 70, 17.2          # x of row 1, row pitch


def rx(r):
    return X1 + (r - 1) * PX


Y = {"J-": 203, "J+": 216, "j": 234, "i": 247, "h": 260, "g": 273, "f": 286,
     "e": 325, "d": 338, "c": 351, "b": 364, "a": 377, "A-": 395, "A+": 408}
BX0, BX1 = rx(1) - 16, rx(30) + 12
BY0, BY1 = 192, 419
OFF = {"a": 0, "b": 5, "c": 9, "d": 13, "e": -5, "j": 0, "i": 5, "h": 9, "g": 5, "f": -5}
TAGX = 598


def pos(e):
    if isinstance(e, tuple):
        rl, idx = e
        return (rx(idx), Y[rl])
    r, col = parse(e)
    return (rx(r), Y[col])


def side(e):
    if isinstance(e, tuple):
        return "A" if e[0][0] == "A" else "J"
    return "A" if parse(e)[1] in "abcde" else "J"


GREY = (0.70, 0.70, 0.72)
PARTCOL = {}


def draw_board(s):
    s.box(BX0, BY0, BX1 - BX0, BY1 - BY0, INK, fill=(0.97, 0.97, 0.95), width=1.4, fill_op=1)
    # centre channel
    s.sh.draw_rect(pymupdf.Rect(BX0 + 4, Y["f"] + 9, BX1 - 4, Y["e"] - 9))
    s.sh.finish(fill=(0.86, 0.86, 0.84), color=None, width=0)
    # rail lines
    for rl, col in (("J+", REDPEN), ("J-", (0.15, 0.35, 0.85)), ("A-", (0.15, 0.35, 0.85)), ("A+", REDPEN)):
        off = -6 if rl in ("J-", "A-") else 6  # J-: outer edge, J+: inner, A-: inner, A+: outer
        s.sh.draw_line((BX0 + 6, Y[rl] + off), (BX1 - 6, Y[rl] + off))
        s.sh.finish(color=col, width=1.0)
        s.text(BX0 - 4, Y[rl] + 2.5, "+" if "+" in rl else "-", 9, col, bold=True, align="r", rot=0)
    for r in range(1, 31):
        x = rx(r)
        for rl in ("J+", "J-", "A-", "A+"):
            if r in RAIL_OK:
                s.sh.draw_rect(pymupdf.Rect(x - 1.8, Y[rl] - 1.8, x + 1.8, Y[rl] + 1.8))
        for col in COLS:
            s.sh.draw_rect(pymupdf.Rect(x - 1.8, Y[col] - 1.8, x + 1.8, Y[col] + 1.8))
        s.sh.finish(fill=(0.35, 0.35, 0.37), color=None, width=0)
        s.text(x, Y["j"] - 6, str(r), 5.2, PENCIL, align="c", rot=0)
        s.text(x, Y["a"] + 9.5, str(r), 5.2, PENCIL, align="c", rot=0)
    for col in COLS:
        s.text(BX0 + 7, Y[col] + 2, col, 6, PENCIL, bold=True, align="c", rot=0)
        s.text(BX1 - 5, Y[col] + 2, col, 6, PENCIL, bold=True, align="c", rot=0)
    for rl, txt, colr in (("J+", "3.3V", REDPEN), ("J-", "GND", INK), ("A-", "GND", INK), ("A+", "5V", REDPEN)):
        s.text(BX0 - 13, Y[rl] + 2.5, txt, 6, colr, bold=True, align="r", rot=0)


def callout(s, x):
    cx, cy, txt = x["co"]
    pts = [pos(e) for e, _ in x["ends"]]
    if x["kind"] == "mosfet":
        tx, ty = pts[1][0], pts[1][1] + 5
    else:
        tx, ty = (pts[0][0] + pts[-1][0]) / 2, (pts[0][1] + pts[-1][1]) / 2
    bx, by, bw, bh = s.tag(cx, cy, txt, 6.4, REDPEN, fill=PAPER, border=REDPEN, bold=True, pad=3, align="l")
    sx = min(max(tx, bx), bx + bw)
    sy = by + bh if cy < ty else by
    s.line((sx, sy), (tx, ty), REDPEN, 0.8, 1, over=0, dashes="[2 2] 0")
    s.dot((tx, ty), REDPEN, 1.6)


def draw_comp(s, x, active, labels=True):
    grey = not active
    lab = active and labels
    if lab and x.get("co"):
        callout(s, x)
        lab = False
    ink = GREY if grey else INK
    k = x["kind"]
    (e0, _), (e1, _) = x["ends"][0], x["ends"][1]
    p, q = pos(e0), pos(e1)
    if k == "res":
        if e0 == "27e" and e1 == "27g":  # hop over the gate leg in 27f
            a, b = (p[0] - 6, p[1] - 5), (q[0] - 6, q[1] + 6)
            s.line(p, a, ink, 1.1, 1, over=0)
            s.line(b, q, ink, 1.1, 1, over=0)
            p2, q2 = a, b
        else:
            p2, q2 = p, q
        s.resistor(p2, q2, None, ink)
        if lab:
            mx, my = (p2[0] + q2[0]) / 2, (p2[1] + q2[1]) / 2
            vert = abs(p2[0] - q2[0]) < 1
            s.tag(mx + (10 if vert else 0), my + (0 if vert else -10), x["label"], 6.4, REDPEN, fill=PAPER,
                  border=REDPEN, bold=True, pad=2, align="l" if vert else "c")
    elif k == "led":
        s.diode(p, q, ink, 4.2, led=not grey)
        if lab:
            s.tag(p[0] + 9, p[1] + 2, "long leg (+) here", 6, REDPEN, border=REDPEN, pad=2, align="l")
            s.tag(q[0] + 9, q[1] + 6, "short leg (-) in GND rail", 6, REDPEN, border=REDPEN, pad=2, align="l")
    elif k == "diode":
        s.diode(p, q, ink, 4.2)
        if lab:
            s.tag((p[0] + q[0]) / 2, p[1] - 9, "1N5819: stripe end -> 30i", 6, REDPEN, border=REDPEN, pad=2)
    elif k == "mosfet":
        pts = [pos(e) for e, _ in x["ends"]]
        x0, x1 = pts[0][0] - 7, pts[2][0] + 7
        y = pts[0][1]
        s.box(x0, y - 4, x1 - x0, 8, ink, fill=(0.25, 0.25, 0.27) if active else GREY, width=1.0, passes=1, fill_op=1)
        s.box(x0, y - 9, x1 - x0, 5, ink, fill=(0.75, 0.75, 0.78), width=0.9, passes=1, fill_op=1)
        for (e, n), L in zip(x["ends"], "GDS"):
            ex, ey = pos(e)
            s.text(ex, ey + 14, L, 7, REDPEN if active else GREY, bold=True, align="c", rot=0)
        if lab:
            s.text(x0 - 3, y + 24, "printed face -> toward column a", 6, REDPEN, bold=True, rot=0)
    elif k == "jumper":
        col = "black" if x["ends"][0][1] == "GND" else ("darkred" if x["ends"][0][1] == "5V" else "black")
        if e0 == ("A-", 30):
            pts = [p, (BX1 + 20, p[1]), (BX1 + 20, q[1]), q]
        elif isinstance(e0, tuple) and e0[0] == "A+":
            pts = [p, (p[0] + 4, p[1] - 10), (q[0] + 4, q[1] + 10), q]
        else:
            pts = [p, (p[0] + 4, p[1] - 10), (q[0] + 4, q[1] + 10), q]
        if grey:
            s.poly(pts, GREY, 1.4, 0.4)
        else:
            s.wire(pts, col, 1.7)
            if e0 == ("A-", 30) and labels:
                s.text(BX1 + 17, (p[1] + q[1]) / 2 + 28, "GND link (M-M)", 6.2, INK, bold=True, rot=90)


def dot_hole(s, e, col, r=3.2):
    s.dot(pos(e), col, r)


RAILOFF = {"A+": -7, "A-": 7, "J+": -7, "J-": 7}


def xoff(at):
    return OFF[at[-1]] if isinstance(at, str) else RAILOFF[at[0]]


def leaders(s, items, sidech):
    """Route off-board jumpers from holes to a tag column on the right."""
    items = sorted(items, key=lambda x: pos(x["at"])[0] + xoff(x["at"]))
    n = len(items)
    step = 10.6
    for i, x in enumerate(items):
        hx, hy = pos(x["at"])
        o = xoff(x["at"])
        lane = n - 1 - i  # left-most wire takes the outer lane -> no crossings
        if sidech == "J":
            ly = 186 - lane * step
            y_edge = BY0
        else:
            ly = 426 + lane * step
            y_edge = BY1
        pts = [(hx, hy), (hx + o, hy + (-5 if sidech == "J" else 5)), (hx + o, ly), (TAGX - 2, ly)]
        s.wire(pts, x["col"], 1.5, dots=(True, False))
        lab = f'{x["to"]}   [{x["jt"]}]'
        s.tag(TAGX, ly, lab, 6.3, INK, fill=PAPER, border=dk(WIRE[x["col"]], 0.7), pad=3, align="l")
    return n


PART_ORDER = ["power", "us_f", "us_l", "us_r", "ir", "enc", "mpu", "gps", "l298_a", "l298_b"]


def part_sheet(s, part):
    draw_board(s)
    # everything else greyed: holes in use + their parts
    for x in W:
        if x["part"] != part:
            dot_hole(s, x["at"], GREY, 2.6)
    for x in C:
        if x["part"] != part:
            draw_comp(s, x, False)
    for x in C:
        if x["part"] == part:
            draw_comp(s, x, True)
    mine = [x for x in W if x["part"] == part]
    J = [x for x in mine if side(x["at"]) == "J"]
    A = [x for x in mine if side(x["at"]) == "A"]
    assert len(J) <= 9 and len(A) <= 11, (part, len(J), len(A))
    if J:
        leaders(s, J, "J")
    if A:
        leaders(s, A, "A")


# ===================================================================== SHEETS
TOTAL = 14
SHEETS = []


def sheet(fn):
    SHEETS.append(fn)
    return fn


def tblock(s, n, src):
    x, y, w_, h = 560, 536, 266, 45
    s.box(x, y, w_, h, INK, fill=PAPER, width=1.1, fill_op=1, passes=1)
    s.line((x, y + 16), (x + w_, y + 16), INK, 0.8, 1, over=1)
    s.line((x + 158, y), (x + 158, y + 16), INK, 0.8, 1, over=1)
    s.text(x + 5, y + 12, "ROBOCAR · Group 1 · breadboard", 7, INK, bold=True, rot=0)
    s.text(x + 163, y + 12, f"sheet {n}/{TOTAL} · {DATE}", 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 29, "source: " + src, 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 41, "Engineering Design & Analysis · Taylor's", 6.6, PENCIL, rot=0)


def side_notes(s, notes, y=200):
    for title, body, kind in notes:
        y = s.note(618, y, 210, title, body, kind, 6.6) + 6
        assert y < 425, f"notes overflow: {title}"


@sheet
def readme(doc, n):
    s = Sketch(doc, 301)
    s.header(n, TOTAL, "Breadboard wiring - read me first",
             "Every logic wire for the 30 x 10 board (400 holes). Motor + battery wires stay OFF the breadboard.")
    y = 105
    y = s.note(36, y, 380, "1. Hold the board like the drawings",
               "Rows 1 -> 30 run left to right. Column a is at the BOTTOM (near you), j at the top. "
               "Rails: next to column a = 'A-side', next to column j = 'J-side'. Each rail = 2 lines of 25 holes in 5 groups "
               "of 5. Any hole on the same colour line works - lining up with the row numbers does not matter.", "info", 7.2) + 8
    y = s.note(36, y, 380, "2. What each rail carries",
               "A-side PINK line (+, outer edge) = 5 V from the buck.  A-side BLUE line (-, inner, next to a) = GND.\n"
               "J-side PINK line (+, inner, next to j) = 3.3 V from the ESP32.  J-side BLUE line (-, outer edge) = GND.\n"
               "Go by the colour line, not inner/outer: the two sides are mirrored. One M-M jumper joins both BLUE "
               "lines at the row-30 end. Beep each line end to end with the multimeter.",
               "note", 7.2) + 8
    y = s.note(36, y, 380, "3. The ESP32 sits OFF the breadboard",
               "A 30-pin ESP32 is too wide: on a 10-column board one pin row has no free hole. So: stick two "
               "stacked foam-tape pads under the MIDDLE of the ESP32 (between the two pin rows), pins pointing down, "
               "USB toward the edge of the deck. The plate is ALUMINIUM: put a plastic / card insulating sheet under "
               "the ESP32 (or use nylon standoffs) so no pin can touch metal. Every used pin gets a female-to-male jumper: female end on the "
               "ESP32 pin, male end in the breadboard hole. Sheet 13 = tick-list in real pin order.", "info", 7.2) + 8
    y = s.note(36, y, 380, "4. Jumper types",
               "F-M: ESP32 pins, sensor / module header pins, L298N IN/EN pins.  M-M: buck screw terminals, "
               "L298N GND screw, short jumpers on the board.", "note", 7.2)
    s.note(440, 105, 386, "Golden rules",
           "1. Battery UNPLUGGED (at the pack) while you plug anything (no switch, no E-stop on this build).\n"
           "2. Set the buck to 5.0 V with the multimeter BEFORE its wires touch the rail.\n"
           "3. Battery + and motor wires NEVER go on the breadboard.\n"
           "4. Never put 5 V on an ESP32 pin. HC-SR04 ECHO only through its 1k / 2k divider.\n"
           "5. One wire at a time. Tick it on sheet 13 or 14.\n"
           "6. Colours are suggestions: use what you have, but keep RED = power, BLACK = GND.",
           "warn", 7.4)
    s.note(440, 262, 386, "Parts that go ON the board",
           "Resistors: 5x 1k, 5x 2k (2.2k ok).  About 55 F-M jumpers + 8 M-M.  "
           "(Siren, MOSFET, LED and their resistors are gone - removed 1 Dec.)", "info", 7.2)
    s.note(440, 340, 386, "4WD note",
           "L298N #1 = FRONT axle, #2 = REAR axle. On both: channel A (IN1 IN2 ENA, OUT1/2) = LEFT motor, channel B "
           "(IN3 IN4 ENB, OUT3/4) = RIGHT motor. Each GPIO row: hole c -> #1, hole d -> same pin on #2.", "note", 7.2)
    s.note(440, 418, 386, "Sheets",
           "2 = whole board · 3 = power + rails · 4-6 = ultrasonics · 7 = IR · 8 = encoders · 9 = MPU-6050 · "
           "10 = GPS · 11 = L298N left (ch A) · 12 = L298N right (ch B) · 13 = ESP32 tick-list · 14 = every hole.", "ok", 7.2)
    tblock(s, n, "pins_final.h + FINAL wiring sheets 2-10")
    s.done()


SHORT = {}
for x in W:
    if isinstance(x["at"], str):
        SHORT.setdefault(strip(x["at"]), x["net"])
NICE = {"TRIG_FRONT": "TRIG F 13", "ECHO5_FRONT": "ECHO F 5V", "ECHO3_FRONT": "ECHO F 32",
        "TRIG_LEFT": "TRIG L 14", "ECHO5_LEFT": "ECHO L 5V", "ECHO3_LEFT": "ECHO L 33",
        "TRIG_RIGHT": "TRIG R 27", "ECHO5_RIGHT": "ECHO R 5V", "ECHO3_RIGHT": "ECHO R 12",
        "LED_GPIO": "LED 2", "LED_A": "LED +", "IR_LEFT": "IR L 36", "IR_RIGHT": "IR R 39",
        "ENC5_LEFT": "ENC L 5V", "ENC3_LEFT": "ENC L 34", "ENC5_RIGHT": "ENC R 5V", "ENC3_RIGHT": "ENC R 35", "SDA": "SDA 21", "SCL": "SCL 22",
        "GPS_TX": "GPS 16", "L298_IN1": "IN1 x2  26", "L298_IN2": "IN2 x2  25", "L298_ENA": "ENA x2  18",
        "L298_IN3": "IN3 x2  17", "L298_IN4": "IN4 x2  5", "L298_ENB": "ENB x2  19",
        "SIREN_GPIO": "SIREN 23", "GATE": "gate", "DRAIN": "drain", "SOURCE": "source", "5V": "siren +",
        "BUMP": "BUMP 15", "ESTOP": "E-STOP 4"}


@sheet
def overview(doc, n):
    s = Sketch(doc, 302)
    s.header(n, TOTAL, "Whole board - every hole in use",
             "Dots = a wire goes in. Labels outside = what that row strip is for. Details per part on sheets 3-12.")
    draw_board(s)
    for x in C:
        draw_comp(s, x, True, labels=False)
    for x in W:
        dot_hole(s, x["at"], WIRE[x["col"]] if x["col"] != "yellow" else (0.85, 0.62, 0.0), 3.3)
    # strip labels
    labels = defaultdict(set)
    for x in W + [dict(at=e, net=nn) for cc in C for e, nn in cc["ends"]]:
        if isinstance(x["at"], str):
            labels[strip(x["at"])].add(x["net"])
    for (r, half), ns in labels.items():
        nm = NICE.get(sorted(ns)[0], sorted(ns)[0])
        if half == "L":
            s.text(rx(r) + 2.2, 486, nm, 6.2, INK, bold=True, rot=90)
        else:
            s.text(rx(r) + 2.2, 183, nm, 6.2, INK, bold=True, rot=90)
    side_notes(s, [
        ("Rows at a glance",
         "2-9: 3 ultrasonics (TRIG, ECHO + divider)\n11-12 right: IR\n16-17 right: MPU-6050\n19 left: GPS\n"
         "21-23 left: L298N ch A (LEFT)  ·  24-26 left: ch B (RIGHT)\n13 + 15: HC-020K encoders (OUT + divider)\n27-30: empty", "info"),
        ("Rails", "Wires into the rails are on each part's sheet. Any hole along the rail works - the drawing only "
         "shows a spot near the row.", "note"),
    ])
    tblock(s, n, "this set, sheets 3-12")
    s.done()


PART_SHEETS = [
    ("power", "Power + rails", "Buck 5 V -> A-side +, ESP32 3V3 -> J-side +, all GND joined. Do this first, then measure.",
     [("Order", "1. Buck to 5.0 V.  2. Buck OUT to A-side rails.  3. ESP32 VIN + GND.  4. ESP32 3V3 + GND to "
       "J-side rails.  5. GND link, row 30.  6. GND wire to each L298N.", "info"),
      ("Measure before going on", "Plug the battery in: A+ to A- = 5.0 V. J+ to J- = 3.3 V. A- to J- = 0 ohm (beep). "
       "Unplug again.", "warn"),
      ("No switch, no E-stop", "The ONLY way to cut power is to unplug the battery plug at the pack. Keep it reachable.", "warn"),
      ("L298N GND wires", "ESP32 and both L298N must share one ground, or IN/EN signals mean nothing.", "note")]),
    ("us_f", "HC-SR04 FRONT", "TRIG straight to GPIO13. ECHO is 5 V: it passes the 1k / 2k divider, only the divided side goes to GPIO32.",
     [("Pins on the sensor", "VCC  Trig  Echo  Gnd  (left to right, looking at the eyes).", "info"),
      ("Divider", "1k from 3e over the gap to 3f. 2k from 3j over the pink line into the J-side BLUE line. ESP32 wire in 3g = 5 x 2/3 = 3.3 V.", "note"),
      ("Check", "Before plugging GPIO32: power on, meter on 3g while the sensor runs. Must stay under 3.4 V.", "warn")]),
    ("us_l", "HC-SR04 LEFT", "Same as FRONT, rows 5 + 6. TRIG -> GPIO14, divided ECHO -> GPIO33.",
     [("Pins on the sensor", "VCC  Trig  Echo  Gnd.", "info"),
      ("Divider", "1k from 6e over the gap to 6f. 2k from 6j over the pink line into the J-side BLUE line. ESP32 wire in 6g.", "note")]),
    ("us_r", "HC-SR04 RIGHT", "Same again, rows 8 + 9. TRIG -> GPIO27, divided ECHO -> GPIO12.",
     [("Pins on the sensor", "VCC  Trig  Echo  Gnd.", "info"),
      ("Divider", "1k from 9e over the gap to 9f. 2k from 9j over the pink line into the J-side BLUE line. ESP32 wire in 9g.", "note"),
      ("GPIO12 is a strapping pin", "It must be LOW when the ESP32 boots. The 2k to GND does that - never leave "
       "the 2k out on this sensor.", "warn")]),
    ("ir", "IR obstacle sensors (left + right)", "3.3 V modules, so OUT is safe for the ESP32. OUT -> VP (36) and VN (39).",
     [("Pins on the module", "VCC  GND  OUT  (3 pins).", "info"),
      ("Tune", "Turn the blue trimmer until the 2nd LED lights at ~10 cm. OUT = LOW when something is close.", "note")]),
    ("enc", "Wheel encoders: 2x HC-020K", "5 V slot sensors. OUT is 5 V, so it goes through a 1k / 2k divider (like ECHO) to D34 / D35.",
     [("Pins on the module", "VCC  GND  OUT  (VERIFY the print on yours).", "info"),
      ("Divider", "Left: OUT in 13a, 1k from 13e over the gap to 13f, ESP32 D34 in 13g, 2k from 13j over the pink line into the J-side BLUE line. "
       "Right: same on row 15 -> D35.", "note"),
      ("Check", "Spin the wheel slowly, meter on 13g / 15g: must stay under 3.4 V.", "warn"),
      ("Disc", "20-slot disc on the motor shaft, inside the sensor slot. 20 pulses = 1 wheel turn.", "info")]),
    ("mpu", "MPU-6050 (GY-521)", "I2C on 3.3 V. SDA -> GPIO21, SCL -> GPIO22. AD0 to GND = address 0x68.",
     [("Pins on the module", "VCC GND SCL SDA XDA XCL AD0 INT. XDA, XCL and INT stay empty.", "info"),
      ("Test", "Run an I2C scanner: it must print 0x68.", "note")]),
    ("gps", "NEO-6M GPS (GY-GPS6MV2)", "Only ONE data wire: GPS TX -> ESP32 RX2 (GPIO16). GPS RX stays empty.",
     [("Pins on the module", "VCC  RX  TX  GND.  VCC on 5 V is fine: the module has its own 3.3 V regulator, "
       "so its TX is 3.3 V.", "info"),
      ("Test", "Serial Monitor shows $GPGGA lines. First fix outdoors can take 1-5 min.", "note")]),
    ("l298_a", "L298N channel A = LEFT motors", "Each GPIO goes to the SAME pin on both boards: hole c -> #1 FRONT, hole d -> #2 REAR.",
     [("Motors", "#1 OUT1/OUT2 = front LEFT.  #2 OUT1/OUT2 = rear LEFT.", "info"),
      ("Find the EN signal pin FIRST", "1. Battery unplugged. Pull both EN jumpers.  2. Plug battery in.  3. Meter black on GND "
       "screw, red on each pin of the ENA pair: the one reading ~5 V is the 5 V pin - NEVER use it. The ~0 V one is "
       "ENA. Same for ENB.  4. Unplug battery before plugging wires.", "warn"),
      ("Keep", "5V-EN jumper ON. 5V screw empty.", "note")]),
    ("l298_b", "L298N channel B = RIGHT motors", "Rows 24-26: TX2 (17) -> IN3, D5 -> IN4, D19 -> ENB, each on #1 FRONT (c) and #2 REAR (d).",
     [("Motors", "#1 OUT3/OUT4 = front RIGHT.  #2 OUT3/OUT4 = rear RIGHT.", "info"),
      ("ENB signal pin", "Same meter test as sheet 11. A GPIO on the 5 V pin puts 5 V into the ESP32.", "warn"),
      ("Never", "Join the 5V screws of the two boards.", "warn")]),
]


def make_part(part, title, sub, notes):
    def fn(doc, n):
        s = Sketch(doc, 400 + n)
        s.header(n, TOTAL, title, sub)
        part_sheet(s, part)
        side_notes(s, notes)
        tblock(s, n, "pins_final.h + FINAL wiring")
        s.done()
    fn.__name__ = part
    return fn


for p in PART_SHEETS:
    SHEETS.append(make_part(*p))

# ESP32 real header order (from FINAL sheet 10)
LH = ["EN", "VP", "VN", "D34", "D35", "D32", "D33", "D25", "D26", "D27", "D14", "D12", "D13", "GND", "VIN"]
RH = ["D23", "D22", "TX0", "RX0", "D21", "D19", "D18", "D5", "TX2", "RX2", "D4", "D2", "D15", "GND", "3V3"]


def esp_dest(pr, side_):
    for x in W:
        if x["to"].startswith(f"ESP32 {pr} ") or x["to"].startswith(f"ESP32 {pr}  ("):
            if pr == "GND":
                want = "left" if side_ == "L" else "right"
                if want not in x["to"]:
                    continue
            at = x["at"]
            where = at if isinstance(at, str) else RAILTXT[at[0]]
            return where, x["col"]
    return None, None


@sheet
def esp_list(doc, n):
    s = Sketch(doc, 316)
    s.header(n, TOTAL, "ESP32 tick-list (real pin order)",
             "USB at the bottom, antenna at the top - as printed on your board. Female end on the pin, male end in the hole.")
    bx, by, bw, dy = 336, 100, 170, 27
    s.box(bx, by, bw, dy * 15 + 30, INK, fill=(0.24, 0.27, 0.33), fill_op=0.18, width=1.5)
    s.box(bx + 35, by + 8, 100, 50, INK, fill=(0.82, 0.82, 0.84), width=1, passes=1, fill_op=0.9)
    s.text(bx + 85, by + 38, "ESP-32 module", 7.5, PENCIL, bold=True, align="c", rot=0)
    s.box(bx + 70, by + dy * 15 + 25, 30, 12, INK, fill=(0.75, 0.75, 0.78), width=1, passes=1)
    s.text(bx + 85, by + dy * 15 + 52, "micro-USB", 6.5, PENCIL, align="c")
    for i, pr in enumerate(LH):
        y = by + 30 + i * dy
        s.circle(bx, y, 3, INK, 1, fill=(1, 1, 1), fill_op=1)
        s.text(bx + 8, y + 3, pr, 7.4, INK, bold=True, rot=0)
        dest, col = esp_dest(pr, "L")
        if dest:
            s.wire([(bx - 4, y), (bx - 34, y)], col, 1.6, dots=(False, True))
            s.text(bx - 40, y + 3, f"-> {dest}", 7.6, INK, bold=True, align="r")
            s.checkbox(40, y + 4)
        else:
            s.text(bx - 40, y + 3, "leave empty", 7, PENCIL, align="r")
    for i, pr in enumerate(RH):
        y = by + 30 + i * dy
        s.circle(bx + bw, y, 3, INK, 1, fill=(1, 1, 1), fill_op=1)
        s.text(bx + bw - 8, y + 3, pr, 7.4, INK, bold=True, align="r", rot=0)
        dest, col = esp_dest(pr, "R")
        if dest:
            s.wire([(bx + bw + 4, y), (bx + bw + 34, y)], col, 1.6, dots=(False, True))
            s.text(bx + bw + 40, y + 3, f"-> {dest}", 7.6, INK, bold=True)
            s.checkbox(790, y + 4)
        else:
            s.text(bx + bw + 40, y + 3, ("leave empty - spare" if pr in ("D15", "D4", "D23") else "leave empty - on-board LED only" if pr == "D2" else "leave empty (USB / reset)"), 7, PENCIL)
    tblock(s, n, "FINAL sheet 10 (pin print) + this set")
    s.done()


# check the tick-list covers every ESP32 jumper exactly once
_seen = []
for pr in LH:
    d, _ = esp_dest(pr, "L")
    if d:
        _seen.append(("L", pr))
for pr in RH:
    d, _ = esp_dest(pr, "R")
    if d:
        _seen.append(("R", pr))
assert len(_seen) == len([x for x in W if x["to"].startswith("ESP32")]), "tick-list does not match jumpers"


@sheet
def hole_list(doc, n):
    s = Sketch(doc, 317)
    s.header(n, TOTAL, "Every hole - what goes in",
             "Sorted by row. Rails at the end (any hole on that rail). Tick each one when it is in.")
    rows = []
    for e, net, part, what in ends:
        if isinstance(e, str):
            r, col = parse(e)
            rows.append(((r, COLS.index(col)), e, what))
    rows.sort()
    rl = defaultdict(list)
    for e, net, part, what in ends:
        if isinstance(e, tuple):
            rl[e[0]].append(what)
    lines = [(h, wt) for _, h, wt in rows]
    for k in ("A+", "A-", "J+", "J-"):
        for wt in rl[k]:
            lines.append((k.replace("-", " -").replace("+", " +"), wt))
    colw, x0, y0, lh = 268, 34, 98, 10.4
    per = 42
    for i, (h, wt) in enumerate(lines):
        cidx, ridx = divmod(i, per)
        x, y = x0 + cidx * colw, y0 + ridx * lh
        assert cidx < 3 and not (cidx == 2 and y > 528), "hole list does not fit"
        s.checkbox(x, y + 1, 6)
        s.text(x + 10, y, h, 6.8, REDPEN, bold=True, mono=True, rot=0)
        wt = wt.replace("(res)", "resistor").replace("(led)", "").replace("(diode)", "diode").replace("(mosfet)", "leg")
        s.text(x + 42, y, wt[:52], 6.4, INK, rot=0)
    tblock(s, n, "generated from the same data as sheets 2-12")
    s.done()


SHEETS.sort(key=lambda f: ["readme", "overview", *PART_ORDER, "esp_list", "hole_list"].index(f.__name__))
assert len(SHEETS) == TOTAL, len(SHEETS)


def main():
    doc = pymupdf.open()
    for i, fn in enumerate(SHEETS, 1):
        fn(doc, i)
    doc.set_metadata({"title": "ROBOCAR breadboard wiring", "author": "ROBOCAR Group 1"})
    doc.save(OUT, garbage=3, deflate=True)
    print("saved", OUT, doc.page_count, "pages,", len(W), "jumpers,", len(C), "parts on board")


if __name__ == "__main__":
    main()
