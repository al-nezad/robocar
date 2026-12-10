# ROBOCAR - upload the code and drive it from your phone

Golden rule: **never have the USB cable and the battery plugged in at the same time.**
USB = uploading code. Battery = driving.

## 1. One-time PC setup
1. Arduino IDE is already installed, and so is the ESP32 board package (esp32 by Espressif, 4.0.0).
2. Plug the ESP32 into the PC with a micro-USB **data** cable. If no new COM port appears under
   Tools > Port, install the Silicon Labs **CP210x** USB driver, then re-plug.

## 2. Upload the code (battery UNPLUGGED, USB plugged in)
1. Battery unplugged. The ESP32 can stay wired to the breadboard (the motors can't move without the battery).
2. Open `ROBOCAR_Drive\ROBOCAR_Drive.ino` (keep `pins_final.h` in the same folder).
3. Tools > Board > esp32 > **ESP32 Dev Module**. Tools > Port > the COM port that appeared.
4. Click **Upload** (arrow). If it hangs on `Connecting....____`, hold the **BOOT** button on the ESP32
   until the percentage starts.
5. Tools > Serial Monitor, 115200 baud, press **EN** (reset). You should see
   `ROBOCAR ready. Wi-Fi: ROBOCAR-G1 ...` and `MPU-6050: found`.
6. **Unplug the USB cable.**

## 3. First run on the battery (wheels lifted!)
1. Buck must already be set to 5.0 V (wiring PDF sheet 11, step 2).
2. Put the car on a box so all 4 wheels are in the air.
3. Plug in the battery. The ESP32's blue LED blinks slowly = waiting.
4. Phone: Wi-Fi settings > **ROBOCAR-G1**, password **robocar123**. If the phone says "no internet",
   choose to stay connected.
5. Phone browser: **http://192.168.4.1**
6. Hold the up arrow: all 4 wheels should turn forward. Let go: they stop.
   - A whole side runs backwards: set `LEFT_INVERT` or `RIGHT_INVERT` to `true` at the top of the code
     and re-upload (section 2), or swap that side's motor wires.
   - Only the front or only the rear wheel of a side runs backwards: swap that motor's 2 wires on its
     L298N screw terminal.
7. Check the readings on the page: distances change when you move your hand, IR shows BLOCK,
   encoder counts go up when a wheel turns, tilt changes when you tilt the car.
8. Test the stops: let go of a button (stops); turn the phone's Wi-Fi off (stops within 0.5 s).

## 4. Drive on the course
- Start with speed about 100, then raise it. Max is 150 (motor safety cap).
- Diagonal buttons curve; left / right spin on the spot.
- "stop before front wall" blocks forward when something is closer than 15 cm. Untick it to push
  up to a wall or over the ramp if it gets in the way.
- Emergency: let go / press STOP. Hard stop: **unplug the battery**.

## 5. Changing the code later
Unplug the battery > plug USB > upload > unplug USB > plug the battery.

## If something is wrong
| Problem | Fix |
|---|---|
| No COM port | Install CP210x driver; try another USB cable (some are charge-only). |
| Upload fails | Hold BOOT during `Connecting...`; lower Tools > Upload Speed to 115200. |
| Can't find ROBOCAR-G1 | Battery plugged in? Blue LED blinking? Move closer. |
| Page doesn't open | Type exactly `http://192.168.4.1`; turn off mobile data. |
| Distance shows -1 | Nothing in range, or check that sensor's TRIG / ECHO wires and divider. |
| MPU-6050 not found | Check SDA 21, SCL 22, VCC 3.3 V, GND. |
| ESP32 restarts when motors start | Check the buck holds 5.0 V and all grounds are joined. |
