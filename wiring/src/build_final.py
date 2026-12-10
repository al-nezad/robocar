"""Build ROBOCAR_FINAL_Wiring.pdf - final wiring for the parts actually on the bench.

Parts come from the photos of 27 Nov 2026 (ESP32 DevKit 30-pin CP2102, 2x L298N
red modules (#1 = front pair, #2 = rear pair, 4WD: 4 TT motors), 3x HC-SR04, 2x MH-series IR (3-pin), MPU-6050 GY-521, GY-GPS6MV2
NEO-6M, LM2596S buck with voltmeter (ZX-052), blade fuse holder, 830 + 400
breadboards, yellow TT motors). New pin map uses every ESP32 pin once so that
3 ultrasonics + 2 IR + 2 encoders all fit. Master switch, E-stop, bumpers + siren removed 1 Dec. Wheel encoders = 2x HC-020K (OUT via 1k/2k); GPIO4, 15, 23 spare.
Battery sits in the first-aid box for now.

    python build_final.py
"""
import os
import sys

import pymupdf

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from sketchlib import *  # noqa: E402,F401,F403

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "ROBOCAR_FINAL_Wiring.pdf")
DATE = "1 Dec 2026"

# ------------------------------------------------------------------ final pins
P = dict(
    in1=26, in2=25, in3=17, in4=5, ena=18, enb=19,
    trig_f=13, echo_f=32, trig_l=14, echo_l=33, trig_r=27, echo_r=12,
    ir_l=36, ir_r=39, enc_l=34, enc_r=35,
    gps_rx=16, sda=21, scl=22, led=2,
)
assert len(set(P.values())) == len(P), "pin used twice"

TOTAL = 12
SHEETS = []


def sheet(fn):
    SHEETS.append(fn)
    return fn


def tblock(s, n, src):
    x, y, w, h = 560, 536, 266, 45
    s.box(x, y, w, h, INK, fill=PAPER, width=1.1, fill_op=1, passes=1)
    s.line((x, y + 16), (x + w, y + 16), INK, 0.8, 1, over=1)
    s.line((x + 158, y), (x + 158, y + 16), INK, 0.8, 1, over=1)
    s.text(x + 5, y + 12, "ROBOCAR · Group 1 · FINAL wiring", 7, INK, bold=True, rot=0)
    s.text(x + 163, y + 12, f"sheet {n}/{TOTAL} · {DATE}", 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 29, "source: " + src, 6.6, PENCIL, rot=0)
    s.text(x + 5, y + 41, "Engineering Design & Analysis · Taylor's", 6.6, PENCIL, rot=0)


def espbox(s, x, y, names, w=120, dy=22, side="l", title="ESP32 DevKit"):
    """ESP32 block with only the used pins on one edge. Returns pin coords."""
    h = 70 + dy * len(names)
    s.module(x, y, w, h, title, "30-pin · CP2102", fill=(0.24, 0.27, 0.33))
    px = x if side == "l" else x + w
    return s.pins(px, y + 50, names, side="l" if side == "l" else "r", dy=dy)


def run(s, a, b, col, label=None, midx=None, lab_at=None, dashes=None, size=7):
    """Wire from a to b with one vertical jog at midx."""
    (x0, y0), (x1, y1) = a, b
    if y0 == y1:
        pts = [a, b]
    else:
        mx = midx if midx is not None else (x0 + x1) / 2
        pts = [a, (mx, y0), (mx, y1), b]
    s.wire(pts, col, dashes=dashes)
    if label:
        lo, hi = sorted((pts[-2][0], x1))
        lx = lab_at if lab_at is not None and lo + 20 < lab_at < hi - 20 else (lo + hi) / 2
        s.text(lx, y1 - 4, label, size, dk(WIRE[col], 0.6), bold=True, align="c")


# ====================================================================== 1
@sheet
def parts(doc, n):
    s = Sketch(doc, 101)
    s.header(n, TOTAL, "ROBOCAR · FINAL Wiring", "Made for the parts in your photos (27 Nov). This set replaces every earlier pin map.")
    s.text(40, 108, "Parts used  ->  what each one does", 12, INK, bold=True)
    rows = [
        ("ESP32 DevKit (30-pin, CP2102)", "USED", "brain: sensors, motors, Wi-Fi"),
        ("L298N motor driver  x2", "USED", "#1 = front left + right, #2 = rear left + right"),
        ("HC-SR04 ultrasonic  x3", "USED", "front / left / right distance (5 V, ECHO via 1k/2k)"),
        ("MH IR obstacle module  x2", "USED", "close range left / right (3 pins: OUT GND VCC)"),
        ("MPU-6050 (GY-521)", "USED", "tilt + turning (fall detection), I2C 0x68"),
        ("GY-GPS6MV2 (u-blox NEO-6M) + patch antenna", "USED", "position, UART 9600 baud"),
        ("LM2596S buck with voltmeter (ZX-052)", "USED", "battery -> 5.0 V for ESP32 + sensors"),
        ("11.1 V battery pack (yours)", "USED", "powers everything; fits in the first-aid box? VERIFY"),
        ("Blade fuse holder (standard) + 5 A fuse", "USED", "fuse ORDERED; within 5 cm of battery +"),
        ("Breadboard 400 (830 = spare)", "USED", "logic wiring only; ESP32 off-board on F-M jumpers"),
        ("TT geared motors + wheels  x4 (yellow)", "USED", "4WD. Rated ~3-6 V -> PWM limit in code"),
        ("4WD aluminium chassis (2 plates + standoffs)", "USED", "lower plate: power + drivers, top: logic (sheet 12)"),
        ("HC-020K speed sensor + disc  x2", "TO BUY", "wheel encoders, 5 V, OUT via 1k/2k (sheet 7)"),
        ("KY-040 rotary encoder", "NOT USED", "hand knob, replaced by the HC-020K"),
        ("4x AA battery holder", "NOT USED", "too weak (~6 V): use your 11.1 V pack"),
    ]
    y = 132
    for name, st, what in rows:
        col = {"USED": (0.1, 0.5, 0.15), "USE 1": (0.1, 0.5, 0.15), "NOT USED": PENCIL, "TO BUY": REDPEN}[st]
        s.text(42, y, name, 7.8, INK, bold=True)
        s.text(262, y, st, 7.6, col, bold=True)
        s.text(322, y, what, 7.6, INK)
        y += 17
    s.note(40, 382, 470, "Still to buy",
           "2 HC-020K speed sensors with 20-slot discs (TT shaft) · "
           "resistors 5x 1k, 5x 2k (or 2.2k) · jumper wires M-M, M-F, F-F · 18 AWG red + black wire · "
           "4 longer M3 standoffs (40-50 mm) · cable ties.", "warn", 7.2)
    s.note(40, 462, 470, "Extras (optional)",
           "LiPo fire bag for the pack in the box; charger if your 11.1 V pack has none; spare 7.5 A fuse; "
           ""
           "3x 18650 + holder + 3S BMS only if you replace the pack.", "info", 7.0)
    s.note(560, 108, 262, "Why a new pin map?",
           "The manual's §22 map had pins for only 1 ultrasonic and no IR. You have 3 ultrasonics + 2 IR, so every "
           "usable ESP32 pin had a job; now 20 of 23 (GPIO4, GPIO15, GPIO23 spare).\n"
           "GPS RX only (ESP32 never needs to talk TO the GPS).\n"
           "Strapping pins got safe jobs: GPIO12 = ECHO (2k divider holds it LOW at boot), GPIO2 = on-board LED only. "
           "GPIO15 stays unconnected.",
           "info", 7.2)
    s.note(560, 345, 262, "Golden rules",
           "1. Never put 5 V on an ESP32 pin.  2. All grounds join one bus.  3. Set the buck to 5.0 V BEFORE plugging "
           "the ESP32.  4. Motors never run from the buck.  5. Battery unplugged while wiring.", "note", 7.4)
    tblock(s, n, "parts photos 27 Nov + build manual")
    s.done()


# ====================================================================== 2
@sheet
def pinmap(doc, n):
    s = Sketch(doc, 102)
    s.header(n, TOTAL, "Final GPIO map", "Every pin once. Copy this table into pins_final.h (sheet 11). Left = pin print on YOUR board.")
    rows = [
        ("D26", 26, "IN1 of BOTH L298N", "out", "left motors dir A (front + rear)"),
        ("D25", 25, "IN2 of BOTH L298N", "out", "left motors dir B"),
        ("TX2", 17, "IN3 of BOTH L298N", "out", "right motors dir A (front + rear)"),
        ("D5", 5, "IN4 of BOTH L298N", "out", "right motors dir B"),
        ("D18", 18, "ENA of BOTH L298N", "PWM", "left speed (pull all EN jumpers)"),
        ("D19", 19, "ENB of BOTH L298N", "PWM", "right speed (pull all EN jumpers)"),
        ("D13", 13, "US front TRIG", "out", "HC-SR04 #1"),
        ("D32", 32, "US front ECHO", "in", "via 1k / 2k divider"),
        ("D14", 14, "US left TRIG", "out", "HC-SR04 #2"),
        ("D33", 33, "US left ECHO", "in", "via 1k / 2k divider"),
        ("D27", 27, "US right TRIG", "out", "HC-SR04 #3"),
        ("D12", 12, "US right ECHO", "in", "via 1k / 2k  (strapping - divider keeps LOW)"),
        ("VP", 36, "IR left OUT", "in", "3.3 V module, LOW = obstacle"),
        ("VN", 39, "IR right OUT", "in", "3.3 V module, LOW = obstacle"),
        ("D34", 34, "HC-020K left OUT", "in", "via 1k / 2k divider (5 V module)"),
        ("D35", 35, "HC-020K right OUT", "in", "via 1k / 2k divider (5 V module)"),
        ("D15", 15, "FREE (bumpers removed)", "free", "spare - strapping pin, leave unconnected"),
        ("D4", 4, "FREE", "free", "spare, leave unconnected"),
        ("RX2", 16, "GPS TX", "in", "UART2 RX, 9600 baud"),
        ("D21", 21, "MPU-6050 SDA", "I2C", "0x68"),
        ("D22", 22, "MPU-6050 SCL", "I2C", ""),
        ("D2", 2, "on-board LED only", "free", "leave unconnected (code can blink it)"),
        ("D23", 23, "FREE", "free", "spare, leave unconnected"),
    ]
    x = [40, 92, 140, 290, 336]
    y = 108
    for i, hd in enumerate(["print", "GPIO", "goes to", "type", "note"]):
        s.text(x[i], y, hd, 8.5, INK, bold=True)
    s.line((36, y + 5), (545, y + 5), INK, 1, 1)
    y += 18
    tc = {"out": "yellow", "in": "yellow", "PWM": "orange", "I2C": "green", "free": "grey"}
    for pr, g, to, t, note in rows:
        s.text(x[0], y, pr, 7.8, INK, bold=True, mono=True)
        s.text(x[1], y, str(g), 7.8, REDPEN, bold=True, mono=True)
        s.text(x[2], y, to, 7.6, INK)
        s.wire([(x[3] - 6, y - 3), (x[3] + 2, y - 3)], "blue" if g == 16 else tc[t], width=1.6, dots=(False, False))
        s.text(x[3] + 8, y, t, 7.2, PENCIL)
        s.text(x[4], y, note, 7.0, INK)
        y += 17.3
    s.note(570, 100, 252, "Do NOT use",
           "GPIO0 (BOOT button), GPIO1 / GPIO3 (TX0 / RX0 = USB upload), GPIO6-11 (flash chip, not on header). "
           "EN = reset button.", "warn", 7.2)
    s.note(570, 190, 252, "Input-only pins",
           "VP(36), VN(39), D34, D35 can only read. They have no internal pull-up - the IR and encoder modules "
           "already have one on board, so it works.", "info", 7.2)
    s.note(570, 290, 252, "Strapping pins - why this is safe",
           "GPIO12 must be LOW at boot: the 2k ECHO divider resistor pulls it to GND.  GPIO2 must be LOW for "
           "flashing: nothing is wired to it (on-board LED only), so it is safe.  GPIO15 is now free: leave it unconnected. "
           "GPIO5 / 14 may twitch at boot: harmless, the EN pins (18/19) are LOW so motors stay still.",
           "note", 7.0)
    tblock(s, n, "ESP32 datasheet + parts photos")
    s.done()


# ====================================================================== 3
@sheet
def overview(doc, n):
    s = Sketch(doc, 103)
    s.header(n, TOTAL, "System overview", "Who connects to whom. Each box = one sheet with the details.")
    ex, ey, ew, eh = 340, 170, 160, 250
    s.esp32(ex, ey, ew, eh, "ESP32 DevKit", "brain · Wi-Fi to phone app")
    boxes_l = [
        (40, 100, "3x HC-SR04 ultrasonic", "TRIG 13/14/27 · ECHO 32/33/12", "yellow", 6),
        (40, 175, "2x IR obstacle", "OUT -> 36 / 39", "yellow", 7),
        (40, 250, "2x HC-020K wheel encoder", "OUT -> 34 / 35 (via 1k/2k)", "yellow", 7),
        (40, 325, "MPU-6050 + GPS", "I2C 21/22 · GPS TX -> 16", "green", 8),
    ]
    for x, y, t, sub, col, sh in boxes_l:
        s.module(x, y, 200, 50, t, sub, fill=BLUEFILL, tsize=8.6)
        s.text(x + 200 - 4, y + 46, f"sheet {sh}", 6.4, PENCIL, align="r")
        run(s, (x + 200, y + 25), (ex, ey + 40 + (y - 100) * 0.45), col)
    boxes_r = [
        (610, 120, "2x L298N (#1 front, #2 rear)", "A: 26/25 EN 18 (left) · B: 17/5 EN 19 (right)", "orange", 5),
    ]
    for x, y, t, sub, col, sh in boxes_r:
        s.module(x, y, 190, 50, t, sub, fill=BLUEFILL, tsize=8.6)
        s.text(x + 190 - 4, y + 46, f"sheet {sh}", 6.4, PENCIL, align="r")
        run(s, (ex + ew, ey + 30 + (y - 120) * 0.6), (x, y + 25), col)
    for (mx, my, lab) in ((630, 205, "FL"), (630, 262, "RL"), (720, 205, "FR"), (720, 262, "RR")):
        s.motor(mx, my, 11, None)
        s.text(mx, my + 25, lab, 6.6, INK, bold=True, align="c")
    s.wire([(640, 170), (640, 186), (612, 186), (612, 262), (619, 262)], "red", dots=(True, True))
    s.wire([(612, 205), (619, 205)], "red", dots=(True, True))
    s.wire([(745, 170), (745, 186), (700, 186), (700, 262), (709, 262)], "red", dots=(True, True))
    s.wire([(700, 205), (709, 205)], "red", dots=(True, True))
    s.text(705, 300, "4WD: #1 -> front pair, #2 -> rear pair", 6.4, PENCIL, align="c")
    s.module(330, 470, 420, 50, "POWER:  battery (in first-aid box) -> fuse -> both L298N + buck", "unplug the battery = everything OFF (no switch, no E-stop)  (sheet 4)",
             fill=WARNFILL, tsize=8.4)
    s.wire([(420, 470), (420, 425)], "darkred", dots=(False, True))
    s.text(426, 455, "5 V -> VIN", 7, dk(WIRE["darkred"]), bold=True)
    s.wire([(705, 470), (705, 490), (815, 490), (815, 140), (800, 140)], "red", dots=(False, True))
    s.text(800, 300, "VM", 7, dk(WIRE["red"]), bold=True)
    s.text(40, 490, "All GND = one common bus (black).", 8.5, INK, bold=True)
    s.text(40, 505, "Phone app talks over Wi-Fi - no wire.", 8, PENCIL)
    tblock(s, n, "sheets 4-10 of this set")
    s.done()


# ====================================================================== 4
@sheet
def power(doc, n):
    s = Sketch(doc, 104)
    s.header(n, TOTAL, "Power path + common ground", "Thick 18 AWG for the battery side. No switch, no E-stop: unplug the battery to cut ALL power.")
    y = 170
    s.module(40, 120, 100, 100, "BATTERY", "your 11.1 V pack", fill=(1, 0.9, 0.7))
    s.text(90, 160, "11.1 V nom.", 8, INK, align="c")
    s.text(90, 173, "12.6 V full", 8, INK, align="c")
    s.text(90, 196, "in the first-aid", 6.6, REDPEN, bold=True, align="c")
    s.text(90, 207, "box (3rd level)", 6.6, REDPEN, bold=True, align="c")
    s.wire([(140, 140), (170, 140)], "red")
    s.fuse((170, 140), (240, 140))
    s.text(205, 128, "FUSE 5 A (tan)", 7.5, INK, bold=True, align="c")
    s.text(205, 160, "at the pack, in the box", 6.5, PENCIL, align="c")
    s.text(205, 170, "cut the red loop in half", 6.5, PENCIL, align="c")
    s.box(144, 133, 10, 14, INK, fill=(1, 0.85, 0.2), width=1, passes=1, fill_op=1)
    s.box(156, 133, 10, 14, INK, fill=(1, 0.85, 0.2), width=1, passes=1, fill_op=1)
    s.text(205, 186, "battery plug at the pack:", 6.6, REDPEN, bold=True, align="c")
    s.text(205, 196, "unplug = ALL OFF", 6.6, REDPEN, bold=True, align="c")
    s.wire([(240, 140), (530, 140), (530, 262), (560, 262)], "red")
    s.dot((380, 140))
    s.wire([(530, 187), (560, 187)], "red", dots=(True, True))
    s.text(460, 133, "VM", 7, dk(WIRE["red"]), bold=True, align="c")
    # two L298N boards
    s.module(560, 155, 120, 64, "L298N #1  FRONT", "front left + front right", fill=(0.98, 0.78, 0.78), tsize=8.4)
    s.pins(560, 187, ["12V", "GND"], side="l", dy=18)
    s.module(560, 230, 120, 64, "L298N #2  REAR", "rear left + rear right", fill=(0.98, 0.78, 0.78), tsize=8.4)
    s.pins(560, 262, ["12V", "GND"], side="l", dy=18)
    s.note(690, 150, 136, "5V pins",
           "KEEP the 5V-EN jumper ON on BOTH boards. Leave both 5V screws EMPTY. NEVER join the two boards' 5V pins.",
           "warn", 6.4)
    # buck branch
    s.wire([(380, 140), (380, 300), (300, 300)], "red")
    s.module(180, 280, 120, 90, "LM2596S buck", "ZX-052 with display", fill=BLUEFILL)
    s.pins(300, 300, ["IN+"], side="r")
    s.pins(300, 340, ["IN-"], side="r")
    s.pins(180, 312, ["OUT+"], side="l")
    s.pins(180, 340, ["OUT-"], side="l")
    s.text(240, 362, "set 5.0 V", 8, REDPEN, bold=True, align="c")
    s.wire([(180, 312), (120, 312), (120, 420), (160, 420)], "darkred")
    s.text(126, 380, "5.0 V", 7.5, dk(WIRE["darkred"]), bold=True)
    s.esp32(160, 395, 90, 70, "ESP32", None)
    s.text(166, 424, "VIN", 7.5, INK, bold=True, rot=0)
    s.text(270, 425, "also: 5 V rail of the breadboard", 7, PENCIL)
    s.text(270, 437, "(ultrasonics, GPS, HC-020K)", 7, PENCIL)
    # ground bus
    gy = 505
    s.wire([(40, gy), (520, gy)], "black", width=3)
    s.text(530, gy + 3, "COMMON GND BUS", 8.5, INK, bold=True)
    s.wire([(70, 220), (70, gy)], "black", dots=(True, True))
    s.text(76, 240, "batt -", 7, INK, bold=True)
    s.wire([(300, 340), (330, 340), (330, gy)], "black")
    s.wire([(180, 340), (150, 340), (150, gy)], "black")
    s.wire([(235, 465), (235, gy)], "black")
    s.text(241, 488, "GND", 6.8, INK)
    s.wire([(560, 205), (500, 205), (500, gy)], "black")
    s.wire([(560, 280), (500, 280)], "black", dots=(True, True))
    s.note(560, 300, 262, "No switch, no E-stop",
           "The ONLY way to cut power is to unplug the battery - keep its plug quick to reach (first-aid lid easy "
           "to open). The Wi-Fi software stop only works while the code runs; motors stop on Wi-Fi loss only if the "
           "code does it. Keep the fuse.", "warn", 6.8)
    s.note(560, 418, 262, "Order of the + wire (red)",
           "Battery + (in the box) -> 5 A fuse within 5 cm of + -> junction: (a) 12V screw of BOTH L298N, "
           "(b) buck IN+. The L298N '12V' screw = motor supply 5-35 V; ~2 V drop, wheels see ~9 V.", "info", 6.8)
    tblock(s, n, "manual §12-15, §21 + photos")
    s.done()


# ====================================================================== 5
@sheet
def motors(doc, n):
    s = Sketch(doc, 105)
    s.header(n, TOTAL, "2x L298N + 4 TT motors (4WD)",
             "#1 = FRONT axle, #2 = REAR axle. On both boards: channel A (OUT1/OUT2) = LEFT motor, channel B (OUT3/OUT4) = RIGHT motor.")

    def board(bx, title, sub, outs_x, pwr_x, side):
        by, bw, bh = 110, 150, 230
        s.box(bx, by, bw, bh, INK, fill=(0.98, 0.72, 0.72), width=1.6)
        s.box(bx + 35, by + 10, 80, 46, INK, fill=(0.3, 0.3, 0.32), width=1.2, passes=1, fill_op=0.8)
        s.text(bx + 75, by + 37, "heatsink", 7, (1, 1, 1), bold=True, align="c", rot=0)
        s.text(bx + 75, by + 80, title, 10.5, INK, bold=True, align="c")
        s.text(bx + 75, by + 94, sub, 6.8, PENCIL, align="c")
        outs = {}
        for nm, y in (("OUT1", 150), ("OUT2", 175), ("OUT3", 260), ("OUT4", 285)):
            s.box(outs_x - 12, y - 10, 24, 20, INK, fill=(0.3, 0.5, 0.9), width=1, passes=1, fill_op=1)
            s.circle(outs_x, y, 5, INK, 1, fill=(0.85, 0.85, 0.88), fill_op=1)
            tx = outs_x + 18 if side == "l" else outs_x - 18
            s.text(tx, y + 3, nm, 7.2, INK, bold=True, align="l" if side == "l" else "r", rot=0)
            outs[nm] = (outs_x, y)
        pw = {}
        for nm, y in (("12V", 200), ("GND", 225), ("5V", 250)):
            s.box(pwr_x - 12, y - 10, 24, 20, INK, fill=(0.3, 0.5, 0.9), width=1, passes=1, fill_op=1)
            s.circle(pwr_x, y, 5, INK, 1, fill=(0.85, 0.85, 0.88), fill_op=1)
            tx = pwr_x - 18 if side == "l" else pwr_x + 18
            s.text(tx, y + 3, nm, 7.2, INK, bold=True, align="r" if side == "l" else "l", rot=0)
            pw[nm] = (pwr_x, y)
        jx = bx + 75
        s.box(jx - 10, 262, 20, 10, INK, fill=(0.1, 0.1, 0.1), width=1, passes=1, fill_op=1)
        s.text(jx, 284, "5V-EN jumper: KEEP", 6.2, (0.1, 0.5, 0.15), bold=True, align="c")
        hd = {}
        for i, nm in enumerate(["ENA", "IN1", "IN2", "IN3", "IN4", "ENB"]):
            x = bx + 15 + i * 24
            s.circle(x, by + bh - 12, 3.2, INK, 1, fill=(1, 0.85, 0.2), fill_op=1)
            s.text(x, by + bh - 20, nm, 6, INK, bold=True, align="c", rot=0)
            hd[nm] = (x, by + bh)
        for nm in ("ENA", "ENB"):
            x, _ = hd[nm]
            s.nc_cross((x, by + bh - 36), 5)
        s.text(bx + 75, by + bh - 42, "EN jumpers: PULL BOTH", 6.2, REDPEN, bold=True, align="c")
        return outs, pw, hd

    o1, p1, h1 = board(150, "L298N #1", "FRONT axle", 150, 300, "l")
    o2, p2, h2 = board(540, "L298N #2", "REAR axle", 690, 540, "r")

    # motors
    def mot_left(cx, cy, name, a, b):
        s.motor(cx, cy, 15, name)
        t1, t2 = (cx + 44, cy - 6), (cx + 44, cy + 6)
        s.wire([a, (a[0] - 20, a[1]), (a[0] - 20, t1[1]), t1], "red", dots=(True, True))
        s.wire([b, (b[0] - 15, b[1]), (b[0] - 15, t2[1]), t2], "black", dots=(True, True))

    def mot_right(cx, cy, name, a, b):
        s.motor(cx, cy, 15, name)
        t1, t2 = (cx - 15, cy - 6), (cx - 15, cy + 6)
        s.wire([a, (a[0] + 20, a[1]), (a[0] + 20, t1[1]), t1], "red", dots=(True, True))
        s.wire([b, (b[0] + 15, b[1]), (b[0] + 15, t2[1]), t2], "black", dots=(True, True))

    mot_left(55, 162, "FRONT LEFT", o1["OUT1"], o1["OUT2"])
    mot_left(55, 272, "FRONT RIGHT", o1["OUT3"], o1["OUT4"])
    mot_right(760, 162, "REAR LEFT", o2["OUT1"], o2["OUT2"])
    mot_right(760, 272, "REAR RIGHT", o2["OUT3"], o2["OUT4"])
    s.text(55, 318, "0.1 uF across each", 6.2, PENCIL, align="c")
    s.text(55, 327, "motor (optional)", 6.2, PENCIL, align="c")

    # power feed in the middle
    s.tag(420, 100, "12V <- battery + after the fuse (one wire, both boards)", 6.6, border=WIRE["red"])
    s.wire([(420, 107), (420, 200)], "red", dots=(False, True))
    s.wire([(420, 200), p1["12V"]], "red", dots=(False, True))
    s.wire([(420, 200), p2["12V"]], "red", dots=(False, True))
    s.wire([p1["GND"], (420, 225), p2["GND"]], "black", dots=(True, True))
    s.wire([(420, 225), (420, 330)], "black", dots=(True, False))
    s.text(426, 300, "GND -> common bus", 6.8, INK, bold=True)
    s.text(426, 310, "(battery -, ESP32 GND)", 6.4, PENCIL)
    s.text(p1["5V"][0] + 18, 262, "5V: empty", 6.4, PENCIL)
    s.text(p2["5V"][0] - 18, 262, "5V: empty", 6.4, PENCIL, align="r")
    s.text(420, 252, "never join the two 5V pins", 6.6, REDPEN, bold=True, align="c")

    # ESP32 + logic wires: each GPIO feeds the SAME pin on both boards
    s.module(260, 452, 260, 50, "ESP32 DevKit", None, fill=(0.24, 0.27, 0.33))
    lanes = [("ENA", 352, 300, 18, "orange"), ("IN1", 367, 320, 26, "yellow"), ("IN2", 382, 340, 25, "yellow"),
             ("IN3", 397, 420, 17, "yellow"), ("IN4", 412, 440, 5, "yellow"), ("ENB", 427, 460, 19, "orange")]
    for nm, ly, ex, g, col in lanes:
        xa, xb = h1[nm][0], h2[nm][0]
        s.wire([h1[nm], (xa, ly), (xb, ly), h2[nm]], col, width=1.5, dots=(True, True))
        s.dot((ex, ly), dk(WIRE[col], 0.6))
        s.wire([(ex, ly), (ex, 452)], col, width=1.5, dots=(False, True))
        s.text(ex, 471, str(g), 8, REDPEN, bold=True, align="c", rot=0)
        s.text(140, ly + 3, f"GPIO{g} -> {nm} (both)", 6.2, INK, bold=True, align="r")
    s.text(390, 492, "GPIO numbers", 6.4, PENCIL, align="c")
    s.note(36, 445, 215, "Left vs right",
           "Channel A (IN1, IN2, ENA, OUT1/OUT2) = LEFT motors, channel B (IN3, IN4, ENB, OUT3/OUT4) = RIGHT motors, "
           "on both boards. A wheel spins the wrong way? Swap that motor's 2 wires.", "info", 6.2)
    s.note(560, 440, 260, "Current (VERIFY)",
           "TT motor ~0.2 A running, ~1 A stalled; one motor per L298N channel (2 A max) is fine. 4 stalled motors may "
           "blow a 5 A fuse: measure first.", "warn", 6.2)
    tblock(s, n, "your L298N photos + manual §07-08")
    s.done()


# ====================================================================== 6
@sheet
def ultrasonics(doc, n):
    s = Sketch(doc, 106)
    s.header(n, TOTAL, "3x HC-SR04 ultrasonic", "5 V sensors. TRIG goes straight in. ECHO (5 V) MUST pass a 1k / 2k divider -> 3.3 V.")
    pe = espbox(s, 650, 110, ["D13", "D32", "D14", "D33", "D27", "D12"], side="l", dy=24)
    names = [("FRONT", "D13", "D32"), ("LEFT", "D14", "D33"), ("RIGHT", "D27", "D12")]
    for i, (nm, tr, ec) in enumerate(names):
        y = 110 + i * 135
        s.module(40, y, 120, 110, f"HC-SR04  {nm}", None, fill=BLUEFILL)
        s.circle(70, y + 45, 13, INK, 1.1)
        s.circle(130, y + 45, 13, INK, 1.1)
        pp = s.pins(160, y + 30, ["VCC", "Trig", "Echo", "Gnd"], side="r", dy=18)
        s.wire([pp["VCC"], (210, y + 30)], "darkred")
        s.text(214, y + 33, "5 V rail", 7, dk(WIRE["darkred"]), bold=True)
        s.wire([pp["Gnd"], (205, y + 84), (205, y + 100)], "black", dots=(True, False))
        s.ground(205, y + 100)
        # trig
        run(s, pp["Trig"], (pe[tr][0], pe[tr][1]), "yellow", f"TRIG  GPIO{P['trig_' + nm[0].lower()]}", midx=470 + i * 14)
        # echo divider
        ey = y + 66
        s.wire([pp["Echo"], (250, ey)], "yellow")
        s.resistor((250, ey), (320, ey), "1k")
        s.dot((340, ey))
        s.wire([(320, ey), (340, ey)], "yellow", dots=(False, False))
        s.resistor((340, ey), (340, ey + 40), "2k", side=1)
        s.ground(340, ey + 40)
        run(s, (340, ey), pe[ec], "yellow", f"ECHO ~3.3 V  GPIO{P['echo_' + nm[0].lower()]}", midx=430 + i * 14)
    s.note(650, 330, 175, "Divider math",
           "5 V x 2k / (1k + 2k) = 3.33 V.  No 2k? Use 2.2k (3.4 V ok) or two 1k in series.", "info", 7)
    s.note(650, 420, 175, "Fire one at a time",
           "Code pings front, waits ~30 ms, then left, then right - stops cross-talk.", "note", 7)
    tblock(s, n, "manual §02 + photos (3 sensors)")
    s.done()


# ====================================================================== 7
@sheet
def ir_enc(doc, n):
    s = Sketch(doc, 107)
    s.header(n, TOTAL, "IR obstacle x2 + HC-020K wheel encoders x2",
             "IR on 3.3 V. HC-020K on 5 V, so its OUT goes through a 1k / 2k divider (like the ultrasonic ECHO).")
    pe = espbox(s, 660, 110, ["3V3", "VP", "VN", "D34", "D35", "GND"], side="l", dy=30)
    k = 0
    for nm, pin, lab, y in (("IR LEFT", "VP", "OUT -> GPIO36", 100), ("IR RIGHT", "VN", "OUT -> GPIO39", 175)):
        s.module(40, y, 150, 60, nm, "MH-series · VCC GND OUT", fill=BLUEFILL, tsize=8.4)
        pp = s.pins(190, y + 22, ["VCC", "GND", "OUT"], side="r", dy=13, size=7)
        s.wire([pp["VCC"], (300, pp["VCC"][1])], "red", dots=(True, True))
        s.wire([pp["GND"], (330, pp["GND"][1])], "black", dots=(True, True))
        run(s, pp["OUT"], pe[pin], "yellow", lab, midx=560 + k * 10, size=6.6)
        k += 1
    s.wire([(300, 250), (300, 92), (630, 92), (630, pe["3V3"][1]), pe["3V3"]], "red", dots=(False, True))
    s.text(460, 88, "3.3 V rail (breadboard J-side +)", 7.2, dk(WIRE["red"]), bold=True, align="c")
    for nm, pin, y in (("HC-020K LEFT", "D34", 290), ("HC-020K RIGHT", "D35", 400)):
        s.module(40, y, 150, 80, nm, "slot speed sensor + 20-slot disc", fill=BLUEFILL, tsize=8.4)
        s.box(60, y + 40, 12, 30, INK, fill=(0.1, 0.1, 0.1), width=1, passes=1, fill_op=0.8)
        s.box(80, y + 40, 12, 30, INK, fill=(0.1, 0.1, 0.1), width=1, passes=1, fill_op=0.8)
        pp = s.pins(190, y + 30, ["VCC", "GND", "OUT"], side="r", dy=15, size=7)
        s.wire([pp["VCC"], (240, pp["VCC"][1])], "darkred", dots=(True, False))
        s.tag(242, pp["VCC"][1], "5 V rail", 6.4, align="l", border=WIRE["darkred"])
        s.wire([pp["GND"], (330, pp["GND"][1])], "black", dots=(True, True))
        oy = pp["OUT"][1]
        s.wire([pp["OUT"], (380, oy)], "yellow", dots=(True, False))
        s.resistor((380, oy), (440, oy), "1k")
        s.wire([(440, oy), (470, oy)], "yellow", dots=(False, False))
        s.dot((470, oy), dk(WIRE["yellow"], 0.6), 3)
        s.resistor((470, oy), (470, oy + 38), "2k", side=1)
        s.ground(470, oy + 38)
        run(s, (470, oy), pe[pin], "yellow", None, midx=580 + k * 10)
        s.text(530, oy - 5, f"~3.3 V -> GPIO{pin[1:]}", 6.6, dk(WIRE["yellow"], 0.6), bold=True, align="c")
        k += 1
    s.wire([(330, 120), (330, 515), (640, 515), (640, pe["GND"][1]), pe["GND"]], "black", dots=(False, True))
    s.text(560, 510, "GND rail", 7.4, INK, bold=True, align="c")
    s.note(660, 345, 165, "HC-020K (VERIFY)",
           "Rated ~5 V, so OUT can be 5 V: always use the divider. If your module works on 3.3 V, power it from "
           "3.3 V and skip the divider. distance = pulses / 20 x pi x wheel dia.", "warn", 6.1)
    tblock(s, n, "manual §03-04 + HC-020K")
    s.done()


# ====================================================================== 8
@sheet
def imu_gps(doc, n):
    s = Sketch(doc, 108)
    s.header(n, TOTAL, "MPU-6050 + NEO-6M GPS", "IMU on I2C (2 wires), GPS on UART2 (1 wire needed: GPS TX -> ESP32 RX2).")
    pe = espbox(s, 620, 110, ["3V3", "D22", "D21", "GND", "VIN", "RX2"], side="l", dy=32)
    s.module(40, 110, 170, 190, "MPU-6050 (GY-521)", "solder the 8-pin header", fill=BLUEFILL)
    pm = s.pins(210, 160, ["VCC", "GND", "SCL", "SDA", "XDA", "XCL", "AD0", "INT"], side="r", dy=17)
    run(s, pm["VCC"], pe["3V3"], "red", "3.3 V", midx=500, lab_at=420)
    run(s, pm["SDA"], pe["D21"], "green", "SDA -> GPIO21", midx=520, lab_at=420)
    run(s, pm["SCL"], pe["D22"], "green", "SCL -> GPIO22", midx=540, lab_at=420)
    s.wire([pm["GND"], (260, 177), (260, 290)], "black", dots=(True, False))
    s.wire([pm["AD0"], (250, 262), (250, 290), (260, 290)], "black", dots=(True, False))
    s.ground(260, 290)
    s.text(232, 320, "AD0 -> GND = address 0x68", 7, INK, bold=True)
    s.text(232, 245, "XDA XCL INT: empty", 6.6, PENCIL)
    s.module(40, 350, 170, 120, "GY-GPS6MV2 (NEO-6M)", "pins: VCC RX TX GND", fill=BLUEFILL)
    pg = s.pins(210, 390, ["VCC", "RX", "TX", "GND"], side="r", dy=18)
    run(s, pg["VCC"], pe["VIN"], "darkred", "5 V (board has own 3.3 V reg.)", midx=560, lab_at=420)
    run(s, pg["TX"], pe["RX2"], "blue", "GPS TX -> RX2 (GPIO16)", midx=580, lab_at=420)
    s.wire([pg["GND"], (250, 444), (250, 470)], "black", dots=(True, False))
    s.ground(250, 470)
    s.text(218, 411, "<- leave empty", 6.6, PENCIL)
    s.note(620, 400, 205, "Notes",
           "Patch antenna: plug into the tiny u.FL socket, ceramic side up to the sky. First fix outdoors can take "
           "1-5 min. MPU: screw down near the centre; check with I2C scanner -> 0x68.", "info", 6.8)
    tblock(s, n, "manual §05-06 + photos")
    s.done()


# ====================================================================== 9
@sheet
def safety(doc, n):
    s = Sketch(doc, 109)
    s.header(n, TOTAL, "Safety without an E-stop",
             "Master switch + E-stop removed (1 Dec). Unplugging the battery is now the only way to cut power.")
    # sketch: battery plug pulled apart -> fuse -> loads
    s.module(40, 120, 110, 70, "BATTERY", "in first-aid box", fill=(1, 0.9, 0.7))
    s.box(150, 135, 22, 20, INK, fill=(1, 0.85, 0.2), width=1.2, passes=1, fill_op=1)
    s.box(196, 135, 22, 20, INK, fill=(1, 0.85, 0.2), width=1.2, passes=1, fill_op=1)
    s.text(184, 127, "battery plug", 7, INK, bold=True, align="c")
    s.arrow((178, 172), (152, 172), REDPEN, 1.4, 6)
    s.arrow((190, 172), (216, 172), REDPEN, 1.4, 6)
    s.text(240, 192, "PULL APART = ALL OFF", 8, REDPEN, bold=True, align="c")
    s.wire([(218, 145), (250, 145)], "red", dots=(False, False))
    s.fuse((250, 145), (310, 145))
    s.text(280, 133, "FUSE 5 A", 7.4, INK, bold=True, align="c")
    s.wire([(310, 145), (360, 145)], "red", dots=(False, False))
    s.text(365, 140, "-> both L298N 12V", 7, dk(WIRE["red"]), bold=True)
    s.text(365, 152, "-> buck IN+ (sheet 4)", 7, dk(WIRE["red"]), bold=True)
    s.note(40, 225, 360, "No hardware stop any more",
           "Without the master switch and the E-stop, the ONLY way to cut power is to unplug the battery. Keep its "
           "plug easy to reach: first-aid lid quick to open, plug on top, not buried under supplies. "
           "Keep the 5 A fuse at the pack.", "warn", 7.2)
    s.note(40, 330, 360, "Software stop has limits",
           "The app STOP and the Wi-Fi-loss stop only work while the code is running. The motors stop on Wi-Fi loss "
           "ONLY if your code does it - write and test that first (§24). A crash or bad upload can leave them running.",
           "warn", 7.2)
    s.note(440, 225, 380, "Manual check",
           "The build manual (§11, §24, p.28) asks for a hardware E-stop that cuts motor power. This build drops it - "
           "confirm with your lecturer / group that this is allowed for the demo.", "conflict", 7.2)
    s.note(440, 320, 380, "Spare pins now",
           "GPIO4, GPIO15 and GPIO23 are spare - leave them unconnected. GPIO2 drives only "
           "the board's own blue LED. Obstacle stop relies on the 3 ultrasonics + 2 IR.", "note", 7.2)
    s.note(40, 440, 520, "Test habit",
           "First drives: wheels lifted, one person ready to unplug the battery, open floor, people clear.", "info", 7.2)
    tblock(s, n, "your decision 1 Dec + manual §24-25")
    s.done()


# ====================================================================== 10
@sheet
def boardmap(doc, n):
    s = Sketch(doc, 110)
    s.header(n, TOTAL, "ESP32 header - real pin order", "Exactly as printed on your board (USB at the bottom, antenna at the top). Tick each wire as you plug it.")
    L = [("EN", "-", "reset, leave"), ("VP", 36, "IR left OUT"), ("VN", 39, "IR right OUT"), ("D34", 34, "HC-020K L OUT*"),
         ("D35", 35, "HC-020K R OUT*"), ("D32", 32, "US front ECHO*"), ("D33", 33, "US left ECHO*"),
         ("D25", 25, "IN2 both L298N"), ("D26", 26, "IN1 both L298N"), ("D27", 27, "US right TRIG"),
         ("D14", 14, "US left TRIG"), ("D12", 12, "US right ECHO*"), ("D13", 13, "US front TRIG"),
         ("GND", "-", "GND bus"), ("VIN", "-", "5.0 V from buck")]
    R = [("D23", "-", "free - leave empty"), ("D22", 22, "MPU SCL"), ("TX0", "-", "USB - leave"),
         ("RX0", "-", "USB - leave"), ("D21", 21, "MPU SDA"), ("D19", 19, "ENB both L298N"), ("D18", 18, "ENA both L298N"),
         ("D5", 5, "IN4 both L298N"), ("TX2", 17, "IN3 both L298N"), ("RX2", 16, "GPS TX"), ("D4", "-", "free - leave empty"),
         ("D2", "-", "on-board LED only - leave empty"), ("D15", "-", "free - leave empty"), ("GND", "-", "GND bus"), ("3V3", "-", "3.3 V rail")]
    bx, by, bw = 330, 100, 180
    dy = 27
    s.box(bx, by, bw, dy * 15 + 30, INK, fill=(0.24, 0.27, 0.33), fill_op=0.18, width=1.5)
    s.box(bx + 40, by + 8, 100, 50, INK, fill=(0.82, 0.82, 0.84), width=1, passes=1, fill_op=0.9)
    s.text(bx + 90, by + 38, "ESP-32 module", 7.5, PENCIL, bold=True, align="c", rot=0)
    s.box(bx + 75, by + dy * 15 + 25, 30, 12, INK, fill=(0.75, 0.75, 0.78), width=1, passes=1)
    s.text(bx + 90, by + dy * 15 + 52, "micro-USB", 6.5, PENCIL, align="c")

    def col(c):
        return {"-": INK}.get(c, REDPEN)
    for i, (pr, g, what) in enumerate(L):
        y = by + 30 + i * dy
        s.circle(bx, y, 3, INK, 1, fill=(1, 1, 1), fill_op=1)
        s.text(bx + 8, y + 3, pr, 7.4, INK, bold=True, rot=0)
        s.line((bx - 4, y), (bx - 40, y), PENCIL, 0.9, 1, over=0)
        s.text(bx - 46, y + 3, what, 7.6, INK, align="r", bold=g != "-")
        s.checkbox(40, y + 4)
    for i, (pr, g, what) in enumerate(R):
        y = by + 30 + i * dy
        s.circle(bx + bw, y, 3, INK, 1, fill=(1, 1, 1), fill_op=1)
        s.text(bx + bw - 8, y + 3, pr, 7.4, INK, bold=True, align="r", rot=0)
        s.line((bx + bw + 4, y), (bx + bw + 40, y), PENCIL, 0.9, 1, over=0)
        s.text(bx + bw + 46, y + 3, what, 7.6, INK, bold=g != "-")
        s.checkbox(795, y + 4)
    s.text(40, 545, "* ECHO and HC-020K OUT always through a 1k / 2k divider.", 7.4, REDPEN, bold=True)
    tblock(s, n, "your ESP32 photo (pin print)")
    s.done()


# ====================================================================== 11
@sheet
def bringup(doc, n):
    s = Sketch(doc, 111)
    s.header(n, TOTAL, "Build + test order", "Do one block, test it, then the next. Wheels lifted until step 9.")
    steps = [
        ("1  Power path, no loads", "Battery -> fuse (L298Ns not yet). Multimeter: 11-12.6 V after the fuse."),
        ("2  Set the buck", "Battery plugged in. Turn the brass trimmer until the display + multimeter read 5.0 V. Unplug it."),
        ("3  ESP32", "Buck OUT+ -> VIN, OUT- -> GND. Plug in the battery: red LED on, 3V3 pin = 3.3 V. Upload blink on GPIO2."),
        ("4  Breadboard rails", "400 board: A-side + = 5 V (buck), J-side + = 3.3 V (ESP32 3V3). Both - rails joined to GND."),
        ("5  IMU + GPS", "I2C scanner finds 0x68. Serial Monitor shows $GPGGA lines from GPS (outdoors for a fix)."),
        ("6  Ultrasonics", "Measure each ECHO at the ESP32 side: below 3.4 V. Read 3 distances, hand at 20 cm."),
        ("7  IR + encoders", "IR: LOW when hand near. HC-020K: count rises as the disc passes the slot."),
        ("8  Stops", "App STOP -> motors stop. Practise unplugging the battery quickly - it is the only hard stop."),
        ("9  Motors (wheels up)", "Both L298N wired, all 4 EN jumpers off. Forward: all 4 wheels forward. Left button: left wheels back, right forward. Unplug battery -> all stop."),
        ("10 Status LED", "The board's own blue LED (GPIO2) blinks with your test code. Nothing is wired to D2."),
        ("11 Wi-Fi loss", "Phone hotspot off while driving -> robot stops; waits for new command after reconnect."),
        ("12 Short drive", "Open floor, people clear. Straight, turns, obstacle stop (ultrasonic + IR)."),
    ]
    y = 105
    for t, b in steps:
        s.checkbox(40, y + 2)
        s.text(55, y, t, 8.6, INK, bold=True)
        s.para(215, y, b, 330, 7.4)
        y += 34
    code = [
        "// pins_final.h  (file next to this PDF's source)",
        "#define PIN_IN1 26   PIN_IN2 25  // left",
        "#define PIN_IN3 17   PIN_IN4  5  // right",
        "#define PIN_ENA 18   PIN_ENB 19  // L/R",
        "#define TRIG_F 13  ECHO_F 32",
        "#define TRIG_L 14  ECHO_L 33",
        "#define TRIG_R 27  ECHO_R 12",
        "#define IR_L 36   IR_R 39",
        "#define ENC_L 34  ENC_R 35 // HC-020K",
        "// GPIO4, GPIO15, GPIO23 free",
        "#define GPS_RX 16  SDA 21  SCL 22",
        "#define LED 2  // on-board LED only",
        "#define PWM_MAX 150  // TT motor limit",
    ]
    s.box(570, 100, 255, 18 + 15 * len(code), INK, fill=(0.95, 0.95, 0.95), width=1, passes=1, fill_op=1)
    for i, c in enumerate(code):
        s.text(578, 116 + i * 15, c, 7.2, INK, mono=True, rot=0)
    s.note(570, 330, 255, "Never",
           "bypass the fuse · power motors from the buck · plug 5 V into a GPIO · wire with the battery plugged in.",
           "warn", 7.2)
    tblock(s, n, "manual §25 test plan")
    s.done()


# ====================================================================== 12
@sheet
def layout(doc, n):
    s = Sketch(doc, 112)
    s.header(n, TOTAL, "Where to put what - your 4WD chassis (top view)",
             "Plate shape from your photos. Sizes ESTIMATED (wheel = 65 mm as ruler): about 255 x 150 mm. Measure yours.")
    k = 1.2
    # plate outline in mm (x across, y along; front = y 0 = top of page)
    OUT = [(25, 110), (25, 42), (12, 40), (8, 28), (14, 12), (30, 3), (55, 0), (95, 0), (120, 3), (136, 12),
           (142, 28), (138, 40), (125, 42), (125, 110), (150, 112), (150, 145), (125, 147), (125, 213),
           (138, 215), (142, 227), (136, 243), (120, 252), (95, 255), (55, 255), (30, 252), (14, 243),
           (8, 227), (12, 215), (25, 213), (25, 147), (0, 145), (0, 112), (25, 110)]

    def plate(dx, dy, title, wheels=True):
        pts = [(dx + x * k, dy + y * k) for x, y in OUT]
        s.sh.draw_polyline(pts)
        s.sh.finish(fill=(0.86, 0.87, 0.89), color=None, fill_opacity=0.9, closePath=True, width=0)
        s.poly(pts, INK, 1.5, 0.5)
        for cy in (18, 237):
            s.circle(dx + 75 * k, dy + cy * k, 10 * k, PENCIL, 0.9)
        for (x0, y0, x1, y1) in ((30, 10, 120, 10), (30, 245, 120, 245)):
            s.line((dx + x0 * k, dy + y0 * k), (dx + x1 * k, dy + y1 * k), PENCIL, 0.8, 1, over=0)
        if wheels:
            for wx, wy in ((-4, 46), (128, 46), (-4, 147), (128, 147)):
                s.box(dx + wx * k, dy + wy * k, 26 * k, 64 * k, INK, fill=(0.15, 0.15, 0.17), width=1.1, passes=1,
                      fill_op=0.75)
        s.text(dx + 75 * k, dy - 22, title, 9.5, INK, bold=True, align="c")
        s.arrow((dx - 22, dy + 70), (dx - 22, dy + 15), INK, 1.2)
        s.text(dx - 27, dy + 85, "FRONT", 6.8, INK, bold=True, rot=90)

    def part(dx, dy, x, y, w, h, t, sub=None, fill=BLUEFILL, size=6.6):
        s.box(dx + x * k, dy + y * k, w * k, h * k, INK, fill=fill, width=1.1, passes=1, fill_op=0.92)
        s.text(dx + (x + w / 2) * k, dy + (y + h / 2) * k + (0 if sub else 2.5), t, size, INK, bold=True,
               align="c", rot=0)
        if sub:
            s.text(dx + (x + w / 2) * k, dy + (y + h / 2) * k + 9, sub, 5.4, PENCIL, align="c", rot=0)

    LX, LY = 60, 125
    UX, UY = 340, 125
    plate(LX, LY, "LOWER PLATE (motors under it)")
    plate(UX, UY, "TOP PLATE (on standoffs)", wheels=False)

    # lower plate
    part(LX, LY, 12, 13, 24, 14, "IR L", size=6)
    part(LX, LY, 114, 13, 24, 14, "IR R", size=6)
    for (x, y, t, sub) in ((26, 48, "FL", "motor"), (100, 48, "FR", "motor"),
                           (26, 149, "RL", "+ HC-020K"), (100, 149, "RR", "+ HC-020K")):
        part(LX, LY, x, y, 24, 62, t, sub, fill=(1, 0.86, 0.25))
    part(LX, LY, 53, 48, 44, 44, "L298N #1", "front motors", fill=(0.98, 0.78, 0.78))
    part(LX, LY, 53, 166, 44, 44, "L298N #2", "rear motors", fill=(0.98, 0.78, 0.78))
    part(LX, LY, 42, 110, 66, 38, "BUCK 5 V", "display up", fill=(0.82, 0.9, 1))
    part(LX, LY, 14, 219, 50, 20, "lead from box", "18 AWG, tied", fill=(1, 0.9, 0.7), size=5.6)

    # top plate
    part(UX, UY, 6, 12, 40, 18, "US LEFT", "angled 45", size=6)
    part(UX, UY, 55, 3, 40, 18, "US FRONT", None, size=6)
    part(UX, UY, 104, 12, 40, 18, "US RIGHT", "angled 45", size=6)
    s.box(UX + 47 * k, UY + 50 * k, 56 * k, 84 * k, INK, fill=(0.97, 0.97, 0.95), width=1.2, passes=1, fill_op=0.95)
    s.text(UX + 75 * k, UY + 62 * k, "BREADBOARD 400", 6.2, INK, bold=True, align="c", rot=0)
    s.text(UX + 75 * k, UY + 70 * k, "55 x 83 mm", 5.6, PENCIL, align="c", rot=0)
    s.box(UX + 70 * k, UY + 98 * k, 21 * k, 16 * k, INK, fill=(0.35, 0.55, 0.92), width=1, passes=1, fill_op=0.8)
    s.text(UX + 80 * k, UY + 124 * k, "MPU-6050", 5.6, INK, bold=True, align="c", rot=0)
    s.box(UX + 60 * k, UY + 142 * k, 30 * k, 52 * k, INK, fill=(0.24, 0.27, 0.33), width=1, passes=1, fill_op=0.7)
    s.text(UX + 75 * k, UY + 202 * k, "ESP32 on insulated pads", 5.8, INK, bold=True, align="c", rot=0)
    part(UX, UY, 128, 116, 22, 26, "GPS", "board", size=5.6)

    # 3rd level box
    tx, ty = 600, 125
    s.text(tx + 100, ty - 22, "3rd LEVEL (longer standoffs)", 9.5, INK, bold=True, align="c")
    s.box(tx, ty, 200, 120, INK, fill=GREENFILL, width=1.4, fill_op=0.8)
    s.text(tx + 100, ty + 18, "FIRST-AID BOX", 9, INK, bold=True, align="c")
    s.text(tx + 100, ty + 31, "lid opens upward, latch", 6.6, PENCIL, align="c")
    s.box(tx + 64, ty + 42, 72, 34, INK, fill=(1, 0.9, 0.7), width=1, passes=1, fill_op=1)
    s.text(tx + 100, ty + 56, "11.1 V pack", 6.4, INK, bold=True, align="c", rot=0)
    s.text(tx + 100, ty + 67, "in LiPo bag (extra)", 5.6, PENCIL, align="c", rot=0)
    s.box(tx + 78, ty + 84, 44, 16, INK, fill=WARNFILL, width=1, passes=1, fill_op=1)
    s.text(tx + 100, ty + 95, "FUSE 5 A", 6, INK, bold=True, align="c", rot=0)
    s.text(tx + 100, ty + 114, "unplug the pack here = ALL OFF", 6.2, REDPEN, bold=True, align="c", rot=0)
    s.box(tx + 10, ty + 82, 50, 28, INK, fill=(0.93, 0.88, 0.75), width=1, passes=1, fill_op=1)
    s.text(tx + 35, ty + 99, "GPS antenna", 5.8, INK, bold=True, align="c", rot=0)

    s.note(600, 265, 225, "Why a 3rd level",
           "First-aid box (battery inside for now) + GPS antenna one level up; antenna on top = clear sky. If the box fits "
           "on the top plate's rear half, mount it there instead and skip this level - lower is safer.", "info", 6.3)
    s.note(600, 360, 225, "Check on YOUR car (VERIFY)",
           "Aluminium plates conduct: put the L298Ns, buck and ESP32 on nylon spacers or an insulating sheet, or their "
           "solder joints / pins short on the metal. Standoff gap must clear the L298N heatsink (~27 mm).", "warn", 6.1)
    s.note(600, 438, 225, "Battery in the box = TEMPORARY",
           "3rd level is the highest point: this raises the centre of gravity. Move the pack back to the lower plate, "
           "centred, when space allows. Pack in a fire-resistant LiPo bag, check it has protection (BMS); give the box "
           "some ventilation.", "warn", 6.0)
    s.note(36, 470, 520, "Reach + wires",
           "Fuse at the pack (within 5 cm of +). Cable-tie the 18 AWG lead so the lid can't pull it; route it down away from the "
           "breadboard and logic jumpers. Battery + and motor wires NEVER on the breadboard (it only gets 5 V from buck OUT+). "
           "Battery plug at the box: unplug = ALL OFF, so keep the lid quick to open. USB at an edge. Heatsinks UP.", "note", 6.4)
    tblock(s, n, "your chassis photos (sizes estimated)")
    s.done()


def main():
    doc = pymupdf.open()
    for i, fn in enumerate(SHEETS, 1):
        fn(doc, i)
    assert len(SHEETS) == TOTAL, len(SHEETS)
    doc.subset_fonts()
    doc.save(OUT, garbage=4, deflate=True)
    print("wrote", OUT, doc.page_count, "pages")


if __name__ == "__main__":
    main()
