"""Generate one HyperFrames scene per wiring sheet + index.html.

Each scene: the sketch sheet on the left; a camera zooms to each wire group
while the matching step appears on the right. Rects are in PDF points (842x595).
    python make_scenes.py
"""
import json
import os

HERE = os.path.dirname(os.path.abspath(__file__))
K = 1080 / 595          # pt -> px
IMG_W = 842 * K         # 1528
CX, CY = IMG_W / 2, 540
STEP = 3.2              # seconds per step
INTRO = 1.6

SCENES = [
    ("overview", "s3", "01  System overview", [
        ("ESP32 in the middle: the brain. Wi-Fi to the phone app.", (330, 160, 520, 430)),
        ("Left: every sensor. Ultrasonic, IR, encoders, IMU, GPS, bumpers.", (30, 90, 300, 460)),
        ("Right: L298N drives the 2 wheels. Siren + LED warn people.", (600, 110, 830, 390)),
        ("Bottom: power. Battery, fuse, switch, E-stop. All GND joined.", (320, 455, 760, 525)),
    ]),
    ("power", "s4", "02  Power path", [
        ("Battery + goes to the FUSE first, within 5 cm of the battery.", (30, 110, 250, 230)),
        ("Then the MASTER switch, then the E-STOP (NC).", (280, 110, 480, 200)),
        ("E-stop output -> L298N 12V screw. Keep the 5V jumper ON.", (450, 120, 830, 290)),
        ("Branch BEFORE the E-stop -> buck IN+. Set the buck to 5.0 V first!", (170, 270, 400, 380)),
        ("Buck OUT+ -> ESP32 VIN. Every GND -> one common bus.", (40, 380, 560, 520)),
    ]),
    ("motors", "s5", "03  L298N + motors", [
        ("Pull the ENA and ENB jumpers off the L298N.", (320, 110, 540, 160)),
        ("Direction: GPIO26, 25, 17, 5 -> IN1, IN2, IN3, IN4.", (30, 160, 340, 330)),
        ("Speed (PWM): GPIO18 -> ENA, GPIO19 -> ENB. Plus GND.", (30, 340, 340, 400)),
        ("OUT1/OUT2 -> left motor. OUT3/OUT4 -> right motor.", (520, 140, 720, 360)),
        ("TT motors are 3-6 V: code caps PWM at 150. Wrong way? Swap 2 wires.", (300, 395, 560, 470)),
    ]),
    ("ultrasonic", "s6", "04  3x HC-SR04", [
        ("Each sensor: VCC -> 5 V rail, GND -> GND.", (30, 100, 240, 210)),
        ("TRIG goes straight to the ESP32: 13, 14, 27.", (150, 100, 660, 300)),
        ("ECHO is 5 V! 1k in series, 2k to GND -> 3.3 V.", (230, 140, 380, 210)),
        ("Front ECHO 32, left ECHO 33, right ECHO 12.", (380, 120, 830, 300)),
        ("Same wiring on all three. Fire them one at a time.", (30, 100, 400, 560)),
    ]),
    ("ir_enc", "s7", "05  IR + encoders", [
        ("All four modules: VCC -> 3.3 V rail (never 5 V).", (30, 60, 620, 300)),
        ("GND of each -> GND rail.", (30, 100, 650, 520)),
        ("IR left OUT -> GPIO36 (VP), IR right OUT -> GPIO39 (VN).", (30, 100, 830, 280)),
        ("Encoder left OUT -> GPIO34, right OUT -> GPIO35.", (30, 280, 830, 480)),
        ("Turn the blue trimmer: IR triggers at ~10 cm.", (630, 340, 830, 420)),
    ]),
    ("imu_gps", "s8", "06  MPU-6050 + GPS", [
        ("MPU VCC -> 3V3, GND -> GND, AD0 -> GND (address 0x68).", (30, 100, 400, 330)),
        ("SDA -> GPIO21, SCL -> GPIO22. Green wires.", (200, 120, 640, 240)),
        ("GPS VCC -> 5 V, GND -> GND.", (30, 340, 640, 480)),
        ("GPS TX -> RX2 (GPIO16). GPS RX stays empty.", (200, 360, 640, 450)),
        ("Antenna faces the sky. Test outdoors.", (620, 390, 830, 470)),
    ]),
    ("safety", "s9", "07  Bumpers, E-stop, siren, LED", [
        ("2 bumper switches (NC) in series: GND -> loop -> GPIO15.", (30, 110, 370, 240)),
        ("E-stop AUX contact: GND -> GPIO4. Main contact cuts the motors.", (30, 255, 370, 350)),
        ("GPIO23 -> 100 ohm -> MOSFET gate. 10k gate to GND.", (540, 300, 700, 400)),
        ("Siren between +V and the MOSFET drain. Diode across it.", (600, 160, 830, 320)),
        ("GPIO2 -> 220 ohm -> LED long leg. Short leg -> GND.", (540, 420, 760, 510)),
    ]),
    ("pinout", "s10", "08  Final check on the ESP32", [
        ("Left header, top half: sensors on input-only pins.", (190, 85, 520, 300)),
        ("Left header, lower half: motors, ultrasonics, GND, VIN.", (190, 290, 520, 520)),
        ("Right header: siren, I2C, PWM, GPS, E-stop, LED, bumpers.", (330, 85, 830, 520)),
        ("Never use TX0, RX0, EN. Tick each wire, then test step by step.", (330, 120, 830, 230)),
    ]),
]


def cam(r):
    x0, y0, x1, y1 = r
    w, h = (x1 - x0) * K, (y1 - y0) * K
    s = max(1.0, min(2.1, min(IMG_W * 0.86 / w, 1080 * 0.86 / h)))
    cx, cy = (x0 + x1) / 2 * K, (y0 + y1) / 2 * K
    return s, CX - cx * s, CY - cy * s, (x0 * K, y0 * K, w, h)


def scene(sid, img, title, steps):
    dur = INTRO + STEP * len(steps) + 1.6
    lis, boxes, js = [], [], []
    for i, (txt, r) in enumerate(steps):
        t = INTRO + i * STEP
        s, x, y, (bx, by, bw, bh) = cam(r)
        lis.append(f'<li id="st{i}"><b>{i + 1}</b><span>{txt}</span></li>')
        boxes.append(f'<div class="hl" id="hl{i}" style="left:{bx:.0f}px;top:{by:.0f}px;width:{bw:.0f}px;height:{bh:.0f}px"></div>')
        js.append(f'tl.to("#cam", {{scale:{s:.3f}, x:{x:.0f}, y:{y:.0f}, duration:0.9, ease:"power2.inOut"}}, {t:.2f});')
        js.append(f'tl.fromTo("#hl{i}", {{opacity:0}}, {{opacity:1, duration:0.35}}, {t + 0.6:.2f});')
        js.append(f'tl.to("#hl{i}", {{opacity:0, duration:0.3}}, {t + STEP - 0.2:.2f});')
        js.append(f'tl.fromTo("#st{i}", {{opacity:0, x:40}}, {{opacity:1, x:0, duration:0.5, ease:"power3.out"}}, {t + 0.2:.2f});')
        if i:
            js.append(f'tl.to("#st{i - 1}", {{opacity:0.35, duration:0.3}}, {t + 0.2:.2f});')
    end = INTRO + STEP * len(steps)
    js.append(f'tl.to("#cam", {{scale:1, x:0, y:0, duration:1, ease:"power2.inOut"}}, {end:.2f});')
    js.append(f'tl.to("#steps li", {{opacity:1, duration:0.4}}, {end:.2f});')
    html = f"""<template>
  <style>
    #root {{ position:absolute; inset:0; background:#14161c; overflow:hidden; font-family:Inter; }}
    #view {{ position:absolute; left:0; top:0; width:{IMG_W:.0f}px; height:1080px; overflow:hidden; background:#fdf9ec; }}
    #cam {{ position:absolute; left:0; top:0; width:{IMG_W:.0f}px; height:1080px; transform-origin:0 0; }}
    #cam img {{ width:100%; height:100%; display:block; }}
    .hl {{ position:absolute; border:6px solid #ff3b30; border-radius:14px; box-shadow:0 0 0 4000px rgba(20,22,28,0.28); opacity:0; }}
    #panel {{ position:absolute; left:{IMG_W:.0f}px; top:0; right:0; bottom:0; padding:70px 34px 0 30px; color:#f3f1ea; }}
    #ttl {{ font-size:40px; font-weight:900; line-height:1.1; color:#ffcc0a; margin-bottom:40px; }}
    #steps {{ list-style:none; }}
    #steps li {{ display:flex; gap:14px; font-size:25px; line-height:1.3; margin-bottom:26px; opacity:0; }}
    #steps b {{ flex:none; width:40px; height:40px; border-radius:50%; background:#ff3b30; color:#fff; font-size:22px; display:flex; align-items:center; justify-content:center; }}
  </style>
  <div id="root" data-composition-id="{sid}" data-width="1920" data-height="1080">
    <div id="view"><div id="cam"><img src="assets/{img}.png" alt="">{''.join(boxes)}</div></div>
    <div id="panel"><div id="ttl">{title}</div><ul id="steps">{''.join(lis)}</ul></div>
  </div>
  <script>
    const tl = gsap.timeline({{ paused: true }});
    tl.fromTo("#ttl", {{opacity:0, y:-20}}, {{opacity:1, y:0, duration:0.6, ease:"power3.out"}}, 0.2);
    {chr(10).join('    ' + j for j in js)}
    tl.to({{}}, {{duration:0.01}}, {dur - 0.05:.2f});
    window.__timelines["{sid}"] = tl;
  </script>
</template>
"""
    with open(os.path.join(HERE, "compositions", sid + ".html"), "w", encoding="utf-8") as f:
        f.write(html)
    return dur


def main():
    hosts, t = [], 0.0
    for sid, img, title, steps in SCENES:
        d = scene(sid, img, title, steps)
        hosts.append(f'      <div id="h_{sid}" class="clip" data-composition-id="{sid}" data-composition-src="compositions/{sid}.html" '
                     f'data-start="{t:.2f}" data-duration="{d:.2f}" data-track-index="1" data-track-kind="graphics" '
                     f'data-width="1920" data-height="1080"></div>')
        t += d
    index = f"""<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=1920, height=1080" />
    <script src="https://cdn.jsdelivr.net/npm/gsap@3.15.0/dist/gsap.min.js"></script>
    <style>
      * {{ margin:0; padding:0; box-sizing:border-box; }}
      html, body {{ width:1920px; height:1080px; overflow:hidden; background:#14161c; }}
      #root {{ position:relative; width:100%; height:100%; }}
    </style>
  </head>
  <body>
    <div id="root" data-composition-id="main" data-start="0" data-duration="{t:.2f}" data-width="1920" data-height="1080">
{chr(10).join(hosts)}
    </div>
    <script>
      window.__timelines["main"] = gsap.timeline({{ paused: true }});
    </script>
  </body>
</html>
"""
    with open(os.path.join(HERE, "index.html"), "w", encoding="utf-8") as f:
        f.write(index)
    print("total", round(t, 1), "s")


if __name__ == "__main__":
    main()
