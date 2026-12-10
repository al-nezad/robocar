<h1 align="center">ROBOCAR</h1>

<p align="center">A camera-free, 4WD park rescue robot built on an ESP32: driven from a phone over Wi-Fi, with
ultrasonic + IR obstacle sensing, wheel encoders, tilt sensing and GPS, plus a companion Android fall-detection app.</p>

<p align="center"><sub>Group 1 · Engineering Design and Analysis · Taylor's University · 2026</sub></p>

<p align="center">
  <img src="photos/build-03.jpg" alt="ROBOCAR chassis during the build: aluminium 4WD frame, yellow TT motors and an L298N motor driver" width="420">
</p>

---

## What's in this repo

The project from first parts list to a car you can drive:

| Stage | Where | What |
|---|---|---|
| 1. Parts | [`docs/ROBOCAR_Component_Inventory.pdf`](docs/ROBOCAR_Component_Inventory.pdf) | What we had, what we needed to buy, budget (RM400) |
| 2. Design and build | **Hardware Build Manual** (28 pages, in the [Releases](../../releases)) | Every module explained with infographics: ESP32, sensors, drivers, power, mounting |
| 3. Wiring | [`wiring/`](wiring/) | Final wiring set (12 sheets), complete wiring, breadboard layout, plus the Python scripts that draw them |
| 4. Wiring video | **ROBOCAR_Wiring_Video_v2.mp4** (in the [Releases](../../releases)) | Narrated walk-through of the wiring, module by module. Source in [`video/`](video/) |
| 5. Firmware | [`firmware/ROBOCAR_Drive/`](firmware/ROBOCAR_Drive/) | ESP32 Arduino sketch: Wi-Fi drive page, sensors, safety stops |
| 6. Drive it | [`firmware/ROBOCAR_Drive/HOW_TO_DRIVE.md`](firmware/ROBOCAR_Drive/HOW_TO_DRIVE.md) | Upload, first run with wheels lifted, driving, troubleshooting |
| 7. Fall detection app | [`app/`](app/) | Android (Kotlin, Jetpack Compose) fall detector with alarm and webhook alerts. Design in [`app/DETECTION.md`](app/DETECTION.md) |
| Photos | [`photos/`](photos/) | Build photos |

## Hardware

| Part | Qty | Job |
|---|---|---|
| ESP32 DevKit V1 (30-pin, CP2102) | 1 | Brain: sensors, motors, Wi-Fi access point |
| L298N motor driver | 2 | #1 = front axle, #2 = rear axle |
| TT geared motor + wheel | 4 | 4WD, speed capped in code (rated ~3–6 V) |
| HC-SR04 ultrasonic | 3 | Front / left / right distance (ECHO through 1k/2k divider) |
| MH IR obstacle module | 2 | Close-range left / right |
| HC-020K speed sensor + 20-slot disc | 2 | Wheel encoders (OUT through 1k/2k divider) |
| MPU-6050 (GY-521) | 1 | Tilt and turning, I2C 0x68 |
| GY-GPS6MV2 (u-blox NEO-6M) | 1 | Position, UART 9600 baud |
| LM2596S buck converter | 1 | 11.1 V battery → 5.0 V for ESP32 and sensors |
| 11.1 V battery pack + 5 A blade fuse | 1 | Powers everything; fuse within 5 cm of battery + |
| 4WD aluminium chassis + breadboard | 1 | Lower plate: power and drivers. Top plate: logic |

## Pin map (ESP32)

From [`firmware/ROBOCAR_Drive/pins_final.h`](firmware/ROBOCAR_Drive/pins_final.h). 20 of 23 usable GPIOs used; GPIO4, 15, 23 spare.

| GPIO | Connects to | | GPIO | Connects to |
|---|---|---|---|---|
| 26 / 25 | IN1 / IN2 of both L298N (left direction) | | 13 / 32 | Front ultrasonic TRIG / ECHO |
| 17 / 5 | IN3 / IN4 of both L298N (right direction) | | 14 / 33 | Left ultrasonic TRIG / ECHO |
| 18 | ENA of both L298N (left PWM) | | 27 / 12 | Right ultrasonic TRIG / ECHO |
| 19 | ENB of both L298N (right PWM) | | 36 / 39 | IR left / IR right |
| 21 / 22 | MPU-6050 SDA / SCL | | 34 / 35 | Encoder left / right |
| 16 | GPS TX → RX2 | | 2 | On-board LED |

## Drive it

1. Battery **unplugged**, USB plugged in. Open `firmware/ROBOCAR_Drive/ROBOCAR_Drive.ino` in Arduino IDE
   (board: *ESP32 Dev Module*, ESP32 core 3.x) and upload.
2. Unplug USB, put the car on a box with the wheels in the air, plug in the battery.
3. On your phone join Wi-Fi **ROBOCAR-G1** (password in the sketch), open **http://192.168.4.1** and hold the arrows.

Safety built in: releasing a button stops the car, losing Wi-Fi for 0.5 s stops the car, forward is blocked
when something is closer than 15 cm in front, and motor speed is capped. Full guide:
[HOW_TO_DRIVE.md](firmware/ROBOCAR_Drive/HOW_TO_DRIVE.md).

**Golden rule:** never connect USB and the battery at the same time.

## Fall detection app

`app/` is an Android app (Kotlin, Jetpack Compose, Material 3) that uses the accelerometer and gyroscope to
tell real falls from throws, drops and jumps. It scores evidence from the impact, free-fall, rotation and
posture change, then shows a red alert, vibrates, rings after 10 s and can send an event to a webhook.

To build it, open `app/` in Android Studio. The webhook URL is read from `app/local.properties`, which is
not in this repo; add your own:

```properties
ababilx.webhookUrl=https://your-webhook-url
```

## Wiring sheet sources

The wiring PDFs are generated from Python (`wiring/src/`), so a pin change only needs one edit in
`pins_final.h` and a rebuild:

```bash
pip install pymupdf
python wiring/src/build_final.py      # writes wiring/ROBOCAR_FINAL_Wiring.pdf
```

## Credits

Built by Group 1 for PRJ65104 Engineering Design and Analysis at Taylor's University.
Repository maintained by [Ahmadi Al Nezad Prodhan](https://github.com/al-nezad). Firmware, wiring sheets,
video and app were built with AI-assisted development (Claude Code).
