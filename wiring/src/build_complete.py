"""Build ROBOCAR_COMPLETE_Wiring.pdf - one book that joins both wiring PDFs.

Grouped by job (see SECTIONS): motors, power + breadboard (with 2 new red / black
sheets), sensors, everything else. Pages come from ROBOCAR_FINAL_Wiring.pdf and
ROBOCAR_Breadboard_Wiring.pdf.
Re-run after either source PDF is rebuilt:

    python build_complete.py
"""
import os
import sys

import pymupdf

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from sketchlib import *  # noqa: E402,F401,F403

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FINAL = os.path.join(HERE, "ROBOCAR_FINAL_Wiring.pdf")
BREAD = os.path.join(HERE, "ROBOCAR_Breadboard_Wiring.pdf")
OUT = os.path.join(HERE, "ROBOCAR_COMPLETE_Wiring.pdf")
DATE = "7 Dec 2026"
NEW = 3  # pages added in front


def tblock(s, n, total, src):
    x, y, w, h = 560, 536, 266, 45
    s.box(x, y, w, h, INK, fill=PAPER, width=1.1, fill_op=1, passes=1)
    s.line((x, y + 16), (x + w, y + 16), INK, 0.8, 1, over=1)
    s.line((x + 158, y), (x + 158, y + 16), INK, 0.8, 1, over=1)
    s.text(x + 5, y + 12, "ROBOCAR · Group 1 · COMPLETE wiring", 7, INK, bold=True, rot=0)
    s.text(x + 163, y + 12, f"page {n}/{total} · {DATE}", 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 29, "source: " + src, 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 41, "Engineering Design & Analysis · Taylor's", 6.6, PENCIL, rot=0)


def titles(path):
    out = []
    for p in pymupdf.open(path):
        lines = [l for l in p.get_text().splitlines() if l.strip()]
        out.append(lines[0] if lines else "")
    return out


# Book layout: sections of (source, title keyword). Source F = FINAL PDF, B = breadboard PDF,
# N = a page drawn here. Every page of both PDFs must appear exactly once.
SECTIONS = [
    ("1 · Motors: 2x L298N + 4 TT motors", [
        ("F", "2x L298N"), ("B", "channel A"), ("B", "channel B")]),
    ("2 · Power, breadboard + wiring", [
        ("N", "flow"), ("N", "table"), ("F", "Power path"), ("F", "System overview"), ("F", "Final GPIO map"),
        ("F", "ESP32 header"), ("B", "read me first"), ("B", "Whole board"), ("B", "Power + rails"),
        ("B", "ESP32 tick-list"), ("B", "Every hole")]),
    ("3 · Sensors", [
        ("F", "HC-SR04 ultrasonic"), ("B", "HC-SR04 FRONT"), ("B", "HC-SR04 LEFT"), ("B", "HC-SR04 RIGHT"),
        ("F", "IR obstacle x2"), ("B", "IR obstacle sensors"), ("B", "Wheel encoders"),
        ("F", "MPU-6050 + NEO-6M"), ("B", "MPU-6050 (GY-521)"), ("B", "NEO-6M GPS")]),
    ("4 · Everything else", [
        ("F", "FINAL Wiring"), ("F", "Safety without"), ("F", "Build + test"), ("F", "Where to put what")]),
]
NEW_TITLES = {"flow": "Red / black: how power flows", "table": "Red / black: every part, wire by wire"}


def plan(ft, bt):
    """Resolve SECTIONS to a list of (section, src, index, title) in book order (page 2 onward)."""
    used = {"F": set(), "B": set()}
    out = []
    for sec, items in SECTIONS:
        for src, key in items:
            if src == "N":
                out.append((sec, "N", key, NEW_TITLES[key]))
                continue
            tl = ft if src == "F" else bt
            hits = [i for i, x in enumerate(tl) if key.lower() in x.lower() and i not in used[src]]
            assert hits, f"no {src} page matches '{key}'"
            used[src].add(hits[0])
            out.append((sec, src, hits[0], tl[hits[0]]))
    for src, tl in (("F", ft), ("B", bt)):
        for i, x in enumerate(tl):
            if i not in used[src]:
                print(f"WARNING: {src} page {i + 1} '{x}' not placed - added to section 4")
                out.append((SECTIONS[-1][0], src, i, x))
    return out


def contents(doc, total, book):
    s = Sketch(doc, 301)
    s.header(1, total, "ROBOCAR · COMPLETE Wiring book",
             "Grouped by job: motors, power + breadboard, sensors, everything else. Page numbers in red.")
    cols = [(40, 112), (430, 112)]
    secs = []
    for sec, *_ in book:
        if sec not in secs:
            secs.append(sec)
    split = 2  # first two sections left, rest right
    for k, sec in enumerate(secs):
        x, y = cols[0] if k < split else cols[1]
        s.text(x, y, sec, 10.5, INK, bold=True)
        y += 17
        for pg, (sc, src, idx, title) in enumerate(book, start=2):
            if sc != sec:
                continue
            tag = {"F": "car", "B": "board", "N": "new"}[src]
            s.text(x + 4, y, f"{pg:>2}", 7.4, REDPEN, bold=True, rot=0)
            s.text(x + 26, y, title, 7.4, INK, rot=0)
            s.text(x + 300, y, tag, 6.2, PENCIL, rot=0)
            y += 13
        y += 10
        if k < split:
            cols[0] = (x, y)
        else:
            cols[1] = (x, y)
    bt_page = next(pg for pg, b in enumerate(book, start=2) if "Build + test" in b[3])
    s.note(430, 400, 380, "How to use this book",
           f"Read the red / black pages first. Build in the order of page {bt_page} (build + test order). "
           "'car' pages = what connects to what; 'board' pages = the exact breadboard hole. "
           "Battery UNPLUGGED while wiring; never USB + battery together.", "info", 7.0)
    tblock(s, 1, total, "ROBOCAR_FINAL_Wiring.pdf + ROBOCAR_Breadboard_Wiring.pdf")
    s.done()


def power_map(doc, total, n=2):
    s = Sketch(doc, 302)
    s.header(n, total, "Red / black: how power flows",
             "RED = + (positive). BLACK = - (GND). Red and black must never touch. Every black wire ends on the same GND.")
    # battery
    s.module(40, 120, 110, 90, "BATTERY", "11.1 V pack", fill=(1, 0.9, 0.7))
    s.text(158, 140, "+", 14, WIRE["red"], bold=True, rot=0)
    s.text(158, 198, "-", 16, INK, bold=True, rot=0)
    s.wire([(150, 145), (185, 145)], "red", dots=(True, False))
    s.fuse((185, 145), (245, 145))
    s.text(215, 133, "FUSE 5 A", 7.4, INK, bold=True, align="c")
    s.text(215, 165, "on the RED wire only", 6.4, REDPEN, align="c")
    s.wire([(245, 145), (300, 145)], "red", dots=(False, True))
    # buck
    s.module(330, 110, 140, 80, "BUCK  LM2596S", "set 5.0 V first", fill=BLUEFILL)
    s.pins(330, 145, ["IN+"], side="l")
    s.pins(330, 170, ["IN-"], side="l")
    s.pins(470, 145, ["OUT+"], side="r")
    s.pins(470, 170, ["OUT-"], side="r")
    s.wire([(300, 145), (330, 145)], "red", dots=(False, True))
    # L298N boards
    for i, (title, y) in enumerate((("L298N #1  FRONT", 225), ("L298N #2  REAR", 305))):
        s.module(330, y, 140, 62, title, "5V screw: EMPTY", fill=(0.98, 0.78, 0.78), tsize=8.4)
        s.pins(330, y + 32, ["12V"], side="l")
        s.pins(330, y + 50, ["GND"], side="l")
        s.wire([(300, 145), (300, y + 32), (330, y + 32)], "red", dots=(True, True))
        s.wire([(310, y + 50), (330, y + 50)], "black", dots=(True, True))
    # black return bus
    s.wire([(150, 195), (175, 195), (175, 400), (310, 400)], "black", dots=(True, False))
    s.wire([(310, 170), (310, 400)], "black", dots=(False, False))
    s.wire([(310, 170), (330, 170)], "black", dots=(True, True))
    s.text(182, 390, "battery -  (black)", 7, INK, bold=True)
    # breadboard rails
    bx = 560
    s.box(bx, 110, 250, 250, INK, fill=(0.97, 0.97, 0.95), width=1.3, fill_op=0.9)
    s.text(bx + 125, 104, "BREADBOARD (400) rails", 8.6, INK, bold=True, align="c")
    rails = [(bx + 20, (0.95, 0.45, 0.6), "A-side PINK +  = 5 V"), (bx + 40, WIRE["blue"], "A-side BLUE -  = GND"),
             (bx + 210, (0.95, 0.45, 0.6), "J-side PINK +  = 3.3 V"), (bx + 230, WIRE["blue"], "J-side BLUE -  = GND")]
    for x, col, lab in rails:
        s.line((x, 125), (x, 345), col, 2.2, 1, over=0)
        s.text(x + 8, 300, lab, 6.2, INK, bold=True, rot=90)
    s.text(bx + 125, 230, "rows a-e | f-j", 7, PENCIL, align="c")
    s.text(bx + 125, 242, "(signals only)", 6.6, PENCIL, align="c")
    s.wire([(bx + 40, 330), (bx + 230, 330)], "black", width=1.6, dots=(True, True))
    s.text(bx + 135, 324, "join both BLUE lines", 6.4, INK, bold=True, align="c")
    s.wire([(470, 145), (520, 145), (520, 150), (bx + 20, 150)], "darkred", dots=(True, True))
    s.text(495, 139, "5.0 V", 7, dk(WIRE["darkred"]), bold=True, align="c")
    s.wire([(470, 170), (530, 170), (530, 175), (bx + 40, 175)], "black", dots=(True, True))
    # ESP32
    s.module(bx + 60, 380, 130, 70, "ESP32", None, fill=(0.24, 0.27, 0.33))
    s.wire([(bx + 20, 300), (bx + 20, 400), (bx + 60, 400)], "red", width=1.6, dots=(True, True))
    s.text(bx + 66, 403, "VIN", 7, (1, 1, 1), bold=True, rot=0)
    s.wire([(bx + 40, 290), (bx + 40, 420), (bx + 60, 420)], "black", width=1.6, dots=(True, True))
    s.text(bx + 66, 423, "GND", 7, (1, 1, 1), bold=True, rot=0)
    s.wire([(bx + 190, 400), (bx + 210, 400), (bx + 210, 300)], "red", width=1.6, dots=(True, True))
    s.text(bx + 184, 403, "3V3", 7, (1, 1, 1), bold=True, align="r", rot=0)
    s.wire([(bx + 190, 420), (bx + 230, 420), (bx + 230, 290)], "black", width=1.6, dots=(True, True))
    s.text(bx + 184, 423, "GND", 7, (1, 1, 1), bold=True, align="r", rot=0)
    s.note(40, 440, 250, "Out of PINK 5 V (A-side)",
           "VCC of: 3x HC-SR04, 2x HC-020K, GPS. Their GND -> A-side BLUE.", "info", 6.8)
    s.note(300, 440, 240, "Out of PINK 3.3 V (J-side)",
           "VCC of: 2x IR, MPU-6050. Their GND -> J-side BLUE. Never 5 V here.", "info", 6.8)
    s.note(40, 505, 500, "No red / black jumpers?",
           "Any colour works: wrap red tape (or mark with a pen) on every + wire and black on every - wire.",
           "note", 6.8)
    tblock(s, n, total, "power path, L298N + breadboard power pages")
    s.done()


def power_table(doc, total, n=3):
    s = Sketch(doc, 303)
    s.header(n, total, "Red / black: every part, wire by wire",
             "Tick each line when the wire is in. RED column = the + wire, BLACK column = the - / GND wire.")
    rows = [
        ("Battery 11.1 V", "-> fuse -> buck IN+ and both L298N 12V", "-> buck IN- and both L298N GND", "unplug = all OFF"),
        ("Fuse 5 A", "on the red wire, within 5 cm of battery +", "(none - never on black)", ""),
        ("Buck IN", "IN+  <- red from the fuse", "IN-  <- black from battery -", "set 5.0 V first"),
        ("Buck OUT", "OUT+ -> A-side PINK (5 V)", "OUT- -> A-side BLUE (GND)", ""),
        ("L298N #1 FRONT", "12V screw <- battery + (after fuse)", "GND screw -> battery - / buck IN-", "5V screw EMPTY"),
        ("L298N #2 REAR", "12V screw <- battery + (after fuse)", "GND screw -> battery - / buck IN-", "5V screw EMPTY"),
        ("ESP32 power", "VIN <- A-side PINK (5 V)", "GND -> A-side BLUE", "never USB + battery"),
        ("ESP32 3.3 V out", "3V3 -> J-side PINK (3.3 V)", "other GND -> J-side BLUE", ""),
        ("HC-SR04 x3", "VCC -> A-side PINK (5 V)", "GND -> A-side BLUE", "ECHO via 1k / 2k"),
        ("HC-020K x2", "VCC -> A-side PINK (5 V)", "GND -> A-side BLUE", "OUT via 1k / 2k"),
        ("GPS NEO-6M", "VCC -> A-side PINK (5 V)", "GND -> A-side BLUE", ""),
        ("IR modules x2", "VCC -> J-side PINK (3.3 V)", "GND -> J-side BLUE", ""),
        ("MPU-6050", "VCC -> J-side PINK (3.3 V)", "GND -> J-side BLUE", "AD0 -> BLUE too"),
        ("Both BLUE lines", "-", "one black wire joins A-side BLUE to J-side BLUE", "one common GND"),
        ("TT motors x4", "either wire -> OUT screw", "other wire -> the other OUT screw", "no polarity: swap if backwards"),
    ]
    cols = [36, 150, 390, 640, 812]
    heads = ["part", "RED (+) wire", "BLACK (- / GND) wire", "note"]
    y0, rh = 92, 26
    s.box(cols[0], y0, cols[-1] - cols[0], rh, INK, fill=(0.88, 0.90, 0.96), width=1, passes=1, fill_op=0.9)
    for i, h in enumerate(heads):
        col = WIRE["red"] if i == 1 else INK
        s.text(cols[i] + 5, y0 + 17, h, 8.4, col, bold=True, rot=0)
    for r, row in enumerate(rows):
        y = y0 + rh * (r + 1)
        s.box(cols[1], y, cols[2] - cols[1], rh, INK, fill=(1, 0.88, 0.88), width=0.01, passes=1, fill_op=0.6)
        s.box(cols[2], y, cols[3] - cols[2], rh, INK, fill=(0.88, 0.88, 0.9), width=0.01, passes=1, fill_op=0.6)
        s.checkbox(cols[0] + 6, y + 18, 8)
        s.text(cols[0] + 18, y + 17, row[0], 7.6, INK, bold=True, rot=0)
        s.text(cols[1] + 5, y + 17, row[1], 7.2, dk(WIRE["red"], 0.85), rot=0)
        s.text(cols[2] + 5, y + 17, row[2], 7.2, INK, rot=0)
        s.text(cols[3] + 5, y + 17, row[3], 6.8, REDPEN if row[3] else INK, rot=0)
    yb = y0 + rh * (len(rows) + 1)
    for c in cols:
        s.line((c, y0), (c, yb), INK, 0.8, 1, over=1)
    for r in range(len(rows) + 2):
        s.line((cols[0], y0 + rh * r), (cols[-1], y0 + rh * r), INK, 0.6, 1, over=1)
    s.text(36, yb + 16, "Before plugging the battery: multimeter beep between any RED and any BLACK point -> must NOT beep.",
           7.6, REDPEN, bold=True, rot=0)
    tblock(s, n, total, "all power + sensor pages")
    s.done()


def main():
    ft, bt = titles(FINAL), titles(BREAD)
    book = plan(ft, bt)
    total = 1 + len(book)
    fdoc, bdoc = pymupdf.open(FINAL), pymupdf.open(BREAD)
    doc = pymupdf.open()
    contents(doc, total, book)
    toc = [[1, "Contents", 1]]
    last = None
    for pg, (sec, src, idx, title) in enumerate(book, start=2):
        if sec != last:
            toc.append([1, sec, pg])
            last = sec
        toc.append([2, title, pg])
        if src == "N":
            (power_map if idx == "flow" else power_table)(doc, total, pg)
        else:
            doc.insert_pdf(fdoc if src == "F" else bdoc, from_page=idx, to_page=idx)
    assert doc.page_count == total
    doc.set_toc(toc)
    doc.subset_fonts()
    doc.save(OUT, garbage=4, deflate=True)
    print("wrote", OUT, doc.page_count, "pages")


if __name__ == "__main__":
    main()
