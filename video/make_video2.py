"""ROBOCAR wiring video v2: real part photos, wires drawn onto pins, narrated.

1. writes every narration line to speech/NN.wav with Windows SAPI (Zira voice)
2. lays out scenes from the measured speech lengths
3. mixes speech + a click each time a wire lands into assets/voice.wav
4. writes compositions/*.html + index.html
    python make_video2.py
"""
import json
import os
import subprocess
import wave

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
SR = 22050
COL = {"red": "#e5261b", "dred": "#8c0a2b", "black": "#aeb3bf", "yellow": "#ffc80a",
       "green": "#1a9e38", "blue": "#1f66e5", "orange": "#fa8c0d", "grey": "#8c8c94"}

ESP = ("ESP32 DevKit", "assets/p_esp32.jpg")
# scene: id, title, left (name, photo), right (name, photo), intro line, [(lpin, rpin, colour, line)]
SCENES = [
    ("power", "Power: buck converter 5 V", ("LM2596S buck", "assets/p_buck.jpg"), ("Power side", "assets/p_fuse.jpg"),
     "Start with power. Battery plus goes through the fuse and the master switch. Before wiring anything else, "
     "turn the buck trimmer until the display reads five volts.",
     [("IN+", "Batt + (after switch)", "red", "Buck input plus goes to battery plus, after the master switch, before the E-stop."),
      ("IN-", "GND bus", "black", "Buck input minus goes to the ground bus."),
      ("OUT+", "ESP32 VIN", "dred", "Buck output plus, five volts, goes to the ESP32 V-in pin."),
      ("OUT-", "ESP32 GND", "black", "Buck output minus goes to ESP32 ground.")]),
    ("l298n", "L298N motor driver", ("L298N", "assets/p_l298n.jpg"), ESP,
     "Next the L298N motor driver. First pull off the E-N-A and E-N-B jumpers.",
     [("IN1", "D26", "yellow", "IN 1 goes to pin 26."),
      ("IN2", "D25", "yellow", "IN 2 goes to pin 25."),
      ("IN3", "TX2 (17)", "yellow", "IN 3 goes to pin 17, printed T-X-2."),
      ("IN4", "D5", "yellow", "IN 4 goes to pin 5."),
      ("ENA", "D18", "orange", "E-N-A, left speed, goes to pin 18."),
      ("ENB", "D19", "orange", "E-N-B, right speed, goes to pin 19."),
      ("GND", "GND", "black", "Driver ground goes to ESP32 ground."),
      ("12V", "E-stop out", "red", "The twelve volt screw takes battery plus, after the E-stop. Motors go on OUT 1 to OUT 4.")]),
    ("motors", "Both TT motors", ("L298N", "assets/p_l298n.jpg"), ("TT motors + wheels", None),
     "Now the two motors. The left motor goes on the left screw block, the right motor on the right block.",
     [("OUT1", "Left motor red", "red", "OUT 1 goes to the left motor red wire."),
      ("OUT2", "Left motor black", "black", "OUT 2 goes to the left motor black wire."),
      ("OUT3", "Right motor red", "red", "OUT 3 goes to the right motor red wire."),
      ("OUT4", "Right motor black", "black", "OUT 4 goes to the right motor black wire. If a wheel spins backwards, swap its two wires.")]),
    ("hcsr04", "HC-SR04 ultrasonic x3", ("HC-SR04", "assets/p_hcsr04.jpg"), ESP,
     "Three ultrasonic sensors. Front shown here. Left and right are the same with their own pins.",
     [("VCC", "5 V rail", "dred", "V-C-C goes to the five volt rail."),
      ("Trig", "D13", "yellow", "Trig goes straight to pin 13. Left uses 14, right uses 27."),
      ("Echo", "1k -> D32", "yellow", "Echo is five volts. Put a one k resistor in series, and a two k to ground, then pin 32. Left uses 33, right uses 12."),
      ("Gnd", "GND", "black", "Ground to ground.")]),
    ("ir", "IR obstacle x2", ("IR module", "assets/p_ir.jpg"), ESP,
     "Two infrared obstacle sensors. Power them from three point three volts only.",
     [("VCC", "3V3", "red", "V-C-C goes to three V three."),
      ("GND", "GND", "black", "Ground to ground."),
      ("OUT", "VP (36)", "yellow", "Left out goes to V-P, pin 36. Right out goes to V-N, pin 39.")]),
    ("mpu", "MPU-6050 motion sensor", ("MPU-6050", "assets/p_mpu.jpg"), ESP,
     "The MPU six thousand fifty detects tilt and falls. Solder the header first.",
     [("VCC", "3V3", "red", "V-C-C to three V three."),
      ("GND", "GND", "black", "Ground to ground."),
      ("SCL", "D22", "green", "S-C-L to pin 22."),
      ("SDA", "D21", "green", "S-D-A to pin 21."),
      ("AD0", "GND", "black", "A-D zero to ground, so the address is hex sixty eight.")]),
    ("gps", "NEO-6M GPS", ("GY-GPS6MV2", "assets/p_gps.jpg"), ESP,
     "The GPS gives the robot's position. Plug the antenna into the tiny socket.",
     [("VCC", "5 V rail", "dred", "V-C-C to the five volt rail."),
      ("GND", "GND", "black", "Ground to ground."),
      ("TX", "RX2 (16)", "blue", "GPS T-X goes to R-X-2, pin 16. GPS R-X stays empty.")]),
    ("safety", "Bumpers, E-stop, siren, LED", ("Safety parts", None), ESP,
     "Last, the safety parts. Switches go to ground and use the internal pull-up.",
     [("Bumper loop", "D15", "yellow", "Both bumper switches in series, to pin 15. A hit or a cut wire means stop."),
      ("E-stop aux", "D4", "yellow", "The E-stop auxiliary contact goes to pin 4. Its main contact cuts motor power."),
      ("Siren MOSFET", "D23 via 100R", "yellow", "Pin 23 drives the siren MOSFET through a hundred ohm resistor."),
      ("LED", "D2 via 220R", "yellow", "Pin 2 drives the status LED through two hundred twenty ohms.")]),
]
OUTRO = ("Finally, place the parts like this map. Battery low and centred, sensors at the front, "
         "E-stop where you can reach it. Test each part before driving.")
INTRO = "ROBOCAR wiring guide. Every part, one wire at a time."


def tts(lines):
    os.makedirs(os.path.join(HERE, "speech"), exist_ok=True)
    jobs = []
    for i, txt in enumerate(lines):
        p = os.path.join(HERE, "speech", f"{i:02d}.wav")
        jobs.append({"t": txt, "p": p})
    jp = os.path.join(HERE, "speech", "jobs.json")
    json.dump(jobs, open(jp, "w", encoding="utf-8"))
    ps = ("Add-Type -AssemblyName System.Speech; $s=New-Object System.Speech.Synthesis.SpeechSynthesizer; "
          "$s.SelectVoice('Microsoft Zira Desktop'); $s.Rate=0; "
          "$fmt=New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(22050,[System.Speech.AudioFormat.AudioBitsPerSample]::Sixteen,[System.Speech.AudioFormat.AudioChannel]::Mono); "
          f"foreach($j in (Get-Content -Raw -Encoding UTF8 '{jp}' | ConvertFrom-Json)){{$s.SetOutputToWaveFile($j.p,$fmt); $s.Speak($j.t)}}; $s.SetOutputToNull()")
    subprocess.run(["powershell", "-NoProfile", "-Command", ps], check=True)
    out = []
    for j in jobs:
        with wave.open(j["p"]) as w:
            a = np.frombuffer(w.readframes(w.getnframes()), dtype=np.int16).astype(np.float32) / 32768
        out.append(a)
    return out


def click():
    n = int(0.06 * SR)
    t = np.arange(n) / SR
    return (0.35 * np.sin(2 * np.pi * 1900 * t) * np.exp(-t * 90)
            + 0.25 * np.sin(2 * np.pi * 700 * t) * np.exp(-t * 60)).astype(np.float32)


def pins_html(names, side, top, gap):
    out = []
    for i, nm in enumerate(names):
        y = top + i * gap
        out.append(f'<div class="pin {side}" style="top:{y - 24}px">{nm}</div>')
    return "".join(out)


def card(name, photo, x):
    img = f'<img src="{photo}" alt="">' if photo else '<div class="noimg">no photo yet</div>'
    return f'<div class="card" style="left:{x}px">{img}<div class="cap">{name}</div></div>'


def scene_html(sid, title, left, right, conns, t_lines, dur):
    n = len(conns)
    gap = min(82, 620 / max(1, n - 1)) if n > 1 else 0
    top = 540 - gap * (n - 1) / 2
    LX, RX = 880, 1040            # wire ends (pin dots)
    paths, js = [], []
    order_r = [c[1] for c in conns]
    for i, (lp, rp, col, _) in enumerate(conns):
        y0 = top + i * gap
        y1 = top + order_r.index(rp) * gap
        d = f"M{LX},{y0:.0f} C{LX + 80},{y0:.0f} {RX - 80},{y1:.0f} {RX},{y1:.0f}"
        paths.append(f'<path id="w{i}" d="{d}" stroke="{COL[col]}" stroke-width="12" fill="none" '
                     f'stroke-linecap="round" pathLength="1" stroke-dasharray="1 1.2" stroke-dashoffset="1.1"/>'
                     f'<circle id="d{i}" cx="{RX}" cy="{y1:.0f}" r="13" fill="{COL[col]}" opacity="0"/>')
        t = t_lines[i]
        js.append(f'tl.to("#w{i}", {{attr:{{"stroke-dashoffset":0}}, duration:0.8, ease:"power2.inOut"}}, {t:.2f});')
        js.append(f'tl.fromTo("#d{i}", {{opacity:0, scale:2.2, transformOrigin:"50% 50%"}}, {{opacity:1, scale:1, duration:0.25}}, {t + 0.8:.2f});')
        js.append(f'tl.fromTo("#lp{i}, #rp{i}", {{backgroundColor:"#2a2e38"}}, {{backgroundColor:"{COL[col]}", duration:0.2}}, {t:.2f});')
    lpins = "".join(f'<div class="pin l" id="lp{i}" style="top:{top + i * gap - 24:.0f}px">{c[0]}</div>' for i, c in enumerate(conns))
    rpins = "".join(f'<div class="pin r" id="rp{i}" style="top:{top + order_r.index(c[1]) * gap - 24:.0f}px">{c[1]}</div>'
                    for i, c in enumerate(conns))
    subs = "".join(f'<div class="sub" id="s{i}">{c[3]}</div>' for i, c in enumerate(conns))
    for i in range(n):
        t = t_lines[i]
        end = t_lines[i + 1] if i + 1 < n else dur - 0.3
        js.append(f'tl.fromTo("#s{i}", {{opacity:0, y:20}}, {{opacity:1, y:0, duration:0.3}}, {t:.2f});')
        js.append(f'tl.to("#s{i}", {{opacity:0, duration:0.2}}, {end - 0.2:.2f});')
    html = f"""<template>
  <style>
    #root {{ position:absolute; inset:0; background:#14161c; font-family:Inter; color:#f3f1ea; overflow:hidden; }}
    #ttl {{ position:absolute; left:80px; top:50px; font-size:56px; font-weight:900; color:#ffcc0a; }}
    .card {{ position:absolute; top:230px; width:560px; height:560px; background:#fff; border-radius:24px; overflow:hidden; box-shadow:0 20px 60px rgba(0,0,0,.5); }}
    .card img {{ width:100%; height:490px; object-fit:cover; display:block; }}
    .noimg {{ height:490px; display:flex; align-items:center; justify-content:center; text-align:center; color:#666; font-size:34px; background:#e9e6dc; }}
    .cap {{ height:70px; line-height:70px; text-align:center; color:#14161c; font-size:32px; font-weight:700; }}
    .pin {{ position:absolute; height:48px; line-height:48px; padding:0 18px; border-radius:24px; background:#2a2e38; font-size:26px; font-weight:700; white-space:nowrap; }}
    .pin.l {{ right:{1920 - LX + 20}px; }}
    .pin.r {{ left:{RX + 20}px; }}
    svg {{ position:absolute; left:0; top:0; }}
    .sub {{ position:absolute; left:160px; right:160px; bottom:60px; text-align:center; font-size:34px; line-height:1.3; opacity:0; }}
    #introsub {{ position:absolute; left:160px; right:160px; bottom:60px; text-align:center; font-size:34px; line-height:1.3; color:#ffcc0a; }}
  </style>
  <div id="root" data-composition-id="{sid}" data-width="1920" data-height="1080" data-layout-allow-overlap>
    <div id="ttl">{title}</div>
    <div id="lcard">{card(left[0], left[1], 60)}</div>
    <div id="rcard">{card(right[0], right[1], 1300)}</div>
    <svg width="1920" height="1080">{''.join(paths)}</svg>
    {lpins}{rpins}
    <div id="introsub">{SCENE_INTRO[sid]}</div>
    {subs}
  </div>
  <script>
    const tl = gsap.timeline({{ paused: true }});
    tl.fromTo("#ttl", {{opacity:0, x:-40}}, {{opacity:1, x:0, duration:0.5, ease:"power3.out"}}, 0.1);
    tl.fromTo("#lcard", {{opacity:0, y:60}}, {{opacity:1, y:0, duration:0.6, ease:"power3.out"}}, 0.2);
    tl.fromTo("#rcard", {{opacity:0, y:60}}, {{opacity:1, y:0, duration:0.6, ease:"power3.out"}}, 0.35);
    tl.fromTo(".pin", {{opacity:0}}, {{opacity:1, duration:0.4, stagger:0.04}}, 0.6);
    tl.fromTo("#introsub", {{opacity:0}}, {{opacity:1, duration:0.3}}, 0.3);
    tl.to("#introsub", {{opacity:0, duration:0.2}}, {t_lines[0] - 0.25:.2f});
    {chr(10).join('    ' + j for j in js)}
    tl.to({{}}, {{duration:0.01}}, {dur - 0.05:.2f});
    window.__timelines["{sid}"] = tl;
  </script>
</template>
"""
    open(os.path.join(HERE, "compositions", sid + ".html"), "w", encoding="utf-8").write(html)


def still_html(sid, img, text, dur, title):
    html = f"""<template>
  <style>
    #root {{ position:absolute; inset:0; background:#14161c; font-family:Inter; color:#f3f1ea; overflow:hidden; }}
    #ttl {{ position:absolute; left:0; right:0; top:{'420' if not img else '40'}px; text-align:center; font-size:{'96' if not img else '52'}px; font-weight:900; color:#ffcc0a; }}
    #pic {{ position:absolute; left:50%; top:120px; width:1160px; margin-left:-580px; border-radius:16px; }}
    #txt {{ position:absolute; left:160px; right:160px; bottom:50px; text-align:center; font-size:34px; line-height:1.3; }}
  </style>
  <div id="root" data-composition-id="{sid}" data-width="1920" data-height="1080">
    <div id="ttl">{title}</div>
    {f'<img id="pic" src="{img}" alt="">' if img else ''}
    <div id="txt">{text}</div>
  </div>
  <script>
    const tl = gsap.timeline({{ paused: true }});
    tl.fromTo("#ttl", {{opacity:0, y:30}}, {{opacity:1, y:0, duration:0.7, ease:"power3.out"}}, 0.1);
    {'tl.fromTo("#pic", {opacity:0, scale:0.94}, {opacity:1, scale:1, duration:0.8, ease:"power2.out"}, 0.3);' if img else ''}
    tl.fromTo("#txt", {{opacity:0}}, {{opacity:1, duration:0.4}}, 0.4);
    tl.to({{}}, {{duration:0.01}}, {dur - 0.05:.2f});
    window.__timelines["{sid}"] = tl;
  </script>
</template>
"""
    open(os.path.join(HERE, "compositions", sid + ".html"), "w", encoding="utf-8").write(html)


SCENE_INTRO = {}


def main():
    lines = [INTRO]
    for sc in SCENES:
        lines.append(sc[4])
        lines += [c[3] for c in sc[5]]
    lines.append(OUTRO)
    audio = tts(lines)
    L = [len(a) / SR for a in audio]
    PAUSE = 0.45
    ck = click()
    track = []      # (time, samples)
    hosts = []
    t0 = 0.0
    k = 0

    # intro
    d = 0.6 + L[k] + 1.0
    still_html("intro", None, INTRO, d, "ROBOCAR wiring guide")
    track.append((t0 + 0.6, audio[k])); k += 1
    hosts.append(("intro", t0, d)); t0 += d

    for sid, title, left, right, intro, conns in SCENES:
        SCENE_INTRO[sid] = intro
        t = 1.0
        track.append((t0 + t, audio[k])); t += L[k] + PAUSE; k += 1
        tl = []
        for c in conns:
            tl.append(t)
            track.append((t0 + t, audio[k]))
            track.append((t0 + t + 0.8, ck))
            t += max(L[k], 1.3) + PAUSE
            k += 1
        d = t + 1.0
        scene_html(sid, title, left, right, conns, tl, d)
        hosts.append((sid, t0, d)); t0 += d

    d = 0.8 + L[k] + 2.0
    still_html("outro", "assets/s12.png", OUTRO, d, "Where to put what")
    track.append((t0 + 0.8, audio[k])); k += 1
    hosts.append(("outro", t0, d)); t0 += d

    mix = np.zeros(int((t0 + 1) * SR), dtype=np.float32)
    for t, a in track:
        i = int(t * SR)
        mix[i:i + len(a)] += a[: len(mix) - i]
    mix = np.clip(mix / max(1.0, np.abs(mix).max() / 0.95), -1, 1)
    with wave.open(os.path.join(HERE, "assets", "voice.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes((mix * 32767).astype(np.int16).tobytes())

    for f in os.listdir(os.path.join(HERE, "compositions")):
        if f.replace(".html", "") not in [h[0] for h in hosts]:
            os.remove(os.path.join(HERE, "compositions", f))
    hs = "\n".join(
        f'      <div id="h_{s}" class="clip" data-composition-id="{s}" data-composition-src="compositions/{s}.html" '
        f'data-start="{a:.2f}" data-duration="{b:.2f}" data-track-index="1" data-track-kind="graphics" '
        f'data-width="1920" data-height="1080"></div>' for s, a, b in hosts)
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
    <div id="root" data-composition-id="main" data-start="0" data-duration="{t0:.2f}" data-width="1920" data-height="1080">
{hs}
      <audio id="voice" class="clip" src="assets/voice.wav" data-start="0" data-duration="{t0:.2f}" data-track-index="2"></audio>
    </div>
    <script>
      window.__timelines["main"] = gsap.timeline({{ paused: true }});
    </script>
  </body>
</html>
"""
    open(os.path.join(HERE, "index.html"), "w", encoding="utf-8").write(index)
    print("total", round(t0, 1), "s,", len(lines), "lines")


if __name__ == "__main__":
    main()
