// ROBOCAR_Drive.ino - drive the ROBOCAR from a phone over Wi-Fi (Group 1)
//
// The ESP32 makes its own Wi-Fi network. Connect the phone to it, open
// http://192.168.4.1 in the browser and hold the arrow buttons to drive.
//
//   Wi-Fi name: ROBOCAR-G1      password: robocar123
//
// Safety built in:
//   - release a button -> the car stops
//   - no command for 0.5 s (Wi-Fi lost, phone locked) -> the car stops
//   - "stop before front wall": forward is blocked when the front
//     ultrasonic sees something closer than STOP_CM
//   - motor speed is capped at PWM_MAX (pins_final.h)
// Hard stop: unplug the battery.
//
// Board: "ESP32 Dev Module" (or "DOIT ESP32 DEVKIT V1"), ESP32 core 3.x or newer.
// pins_final.h in this folder is a copy of ROBOCAR_Wiring_Sketches_src\pins_final.h.

#include <WiFi.h>
#include <WebServer.h>
#include "pins_final.h"

const char* AP_SSID = "ROBOCAR-G1";
const char* AP_PASS = "robocar123";        // at least 8 characters

// If a side drives backwards when you press forward, set it to true
// (or swap that side's motor wires on the L298N).
const bool LEFT_INVERT  = false;
const bool RIGHT_INVERT = false;

// The real car has the LEFT motors on OUT3/OUT4 (channel B: IN3 IN4 ENB = TX2, D5, D19)
// and the RIGHT motors on OUT1/OUT2 (channel A: IN1 IN2 ENA = D26, D25, D18) on both
// L298N - the opposite of the wiring PDF. true = swap in code, no rewiring needed.
// Set false if you move the motor wires to match the PDF.
const bool SWAP_SIDES = true;

const unsigned long CMD_TIMEOUT_MS = 500;  // no command for this long -> stop
const int STOP_CM = 15;                    // front-wall guard distance (cm)

WebServer server(80);

volatile long encL = 0, encR = 0;          // HC-020K pulse counts
// ignore edges closer than 1 ms (divider gives slow edges that can double-count)
volatile unsigned long tEncL = 0, tEncR = 0;
void IRAM_ATTR isrL() { unsigned long t = micros(); if (t - tEncL > 1000) { encL++; tEncL = t; } }
void IRAM_ATTR isrR() { unsigned long t = micros(); if (t - tEncR > 1000) { encR++; tEncR = t; } }

int speedVal = 120;                        // 0..PWM_MAX, set by the slider
char dir = 'S';                            // F B L R Q(fwd-left) E(fwd-right) S(stop)
unsigned long lastCmd = 0;
bool guardOn = true;
float distF = -1, distL = -1, distR = -1;  // cm, -1 = no echo
float pitchDeg = 0;                        // nose up = positive (ramp)
bool mpuOk = false;
int cmdL = 0, cmdR = 0;                    // last channel A / channel B value sent to drive() (shown on the page)

// ---------------------------------------------------------------- sensors
float readCm(int trig, int echo) {
  digitalWrite(trig, LOW);
  delayMicroseconds(2);
  digitalWrite(trig, HIGH);
  delayMicroseconds(10);
  digitalWrite(trig, LOW);
  unsigned long us = pulseIn(echo, HIGH, 25000UL);   // 25 ms = about 4 m
  if (us == 0) return -1;
  return us / 58.0;
}

void mpuInit() {
  Wire.beginTransmission(0x68);
  Wire.write(0x6B);            // PWR_MGMT_1
  Wire.write(0);               // wake up
  mpuOk = (Wire.endTransmission() == 0);
}

int16_t read16() {
  uint8_t hi = Wire.read();
  uint8_t lo = Wire.read();
  return (int16_t)((hi << 8) | lo);
}

void mpuRead() {
  if (!mpuOk) return;
  Wire.beginTransmission(0x68);
  Wire.write(0x3B);            // ACCEL_XOUT_H
  if (Wire.endTransmission(false) != 0) return;
  if (Wire.requestFrom(0x68, 6) != 6) return;
  int16_t ax = read16();
  int16_t ay = read16();
  int16_t az = read16();
  pitchDeg = atan2((float)ax, sqrtf((float)ay * ay + (float)az * az)) * 180.0f / PI;
}

// ---------------------------------------------------------------- motors
bool forwardish(char d) { return d == 'F' || d == 'Q' || d == 'E'; }

void applyDrive() {
  int s = constrain(speedVal, 0, PWM_MAX);
  int l = 0, r = 0;
  switch (dir) {
    case 'F': l = s;     r = s;     break;
    case 'B': l = -s;    r = -s;    break;
    case 'L': l = -s;    r = s;     break;   // spin left on the spot
    case 'R': l = s;     r = -s;    break;   // spin right on the spot
    case 'Q': l = s / 3; r = s;     break;   // curve forward-left
    case 'E': l = s;     r = s / 3; break;   // curve forward-right
    // motor test (no wall guard): one side only, forward / backward.
    // With SWAP_SIDES = true, LEFT = channel B (IN3 IN4 ENB) and RIGHT = channel A (IN1 IN2 ENA).
    case 'a': l = s;     r = 0;     break;   // LEFT only forward
    case 'z': l = -s;    r = 0;     break;   // LEFT only backward
    case 'k': l = 0;     r = s;     break;   // RIGHT only forward
    case 'm': l = 0;     r = -s;    break;   // RIGHT only backward
    default:  l = 0;     r = 0;     break;
  }
  if (guardOn && forwardish(dir) && distF > 0 && distF < STOP_CM) { l = 0; r = 0; }
  if (LEFT_INVERT)  l = -l;
  if (RIGHT_INVERT) r = -r;
  cmdL = SWAP_SIDES ? r : l;   // channel A value (IN1 IN2 ENA)
  cmdR = SWAP_SIDES ? l : r;   // channel B value (IN3 IN4 ENB)
  drive(cmdL, cmdR);           // from pins_final.h (both boards, front + rear)
}

// ---------------------------------------------------------------- web page
const char PAGE[] PROGMEM = R"rawliteral(
<!DOCTYPE html><html><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">
<title>ROBOCAR</title><style>
body{font-family:sans-serif;background:#111;color:#eee;text-align:center;margin:0;padding:10px;
touch-action:none;user-select:none;-webkit-user-select:none}
.g{display:grid;grid-template-columns:repeat(3,92px);gap:10px;justify-content:center;margin:14px auto}
button{height:84px;font-size:30px;border:0;border-radius:14px;background:#2b6cb0;color:#fff}
button:active{background:#63b3ed}
button.s{background:#c53030;font-size:20px}
input[type=range]{width:70%}
.t{grid-template-columns:repeat(2,140px)}.t button{height:60px;font-size:17px;background:#6b46c1}
.st{font-size:15px;line-height:1.7;margin-top:10px}
</style></head><body>
<h2>ROBOCAR G1</h2>
<div class="g">
<button data-d="Q">&#8598;</button><button data-d="F">&#9650;</button><button data-d="E">&#8599;</button>
<button data-d="L">&#9664;</button><button class="s" id="stop">STOP</button><button data-d="R">&#9654;</button>
<div></div><button data-d="B">&#9660;</button><div></div>
</div>
Speed <input type="range" id="sp" min="40" max="150" value="120"> <b id="sv">120</b><br><br>
<label><input type="checkbox" id="gd" checked> stop before front wall</label>
<div class="st" id="st">connecting...</div>
<h3>Motor test (hold)</h3>
<div class="g t">
<button data-d="a">LEFT fwd</button><button data-d="k">RIGHT fwd</button>
<button data-d="z">LEFT back</button><button data-d="m">RIGHT back</button>
</div>
<div class="st" id="mt"></div>
<script>
let cur='S',timer=null;
const sp=document.getElementById('sp'),sv=document.getElementById('sv'),gd=document.getElementById('gd');
sp.oninput=()=>{sv.textContent=sp.value;};
let busy=false;
function send(d){
 if(busy&&d!=='S')return;   // one drive request in flight at a time; STOP always goes
 busy=true;
 fetch('/cmd?d='+d+'&s='+sp.value+'&g='+(gd.checked?1:0)).catch(()=>{}).finally(()=>{busy=false;});
}
function go(d){cur=d;send(d);clearInterval(timer);timer=setInterval(()=>send(cur),150);}
function stop(){cur='S';clearInterval(timer);timer=null;send('S');}
document.querySelectorAll('button[data-d]').forEach(b=>{
 b.addEventListener('pointerdown',e=>{e.preventDefault();b.setPointerCapture(e.pointerId);go(b.dataset.d);});
 ['pointerup','pointercancel','lostpointercapture'].forEach(ev=>b.addEventListener(ev,stop));
});
document.getElementById('stop').addEventListener('pointerdown',stop);
document.addEventListener('visibilitychange',()=>{if(document.hidden)stop();});
setInterval(()=>{fetch('/status').then(r=>r.json()).then(j=>{
 document.getElementById('st').innerHTML=
 'Front <b>'+j.f+'</b> cm &nbsp; Left <b>'+j.l+'</b> cm &nbsp; Right <b>'+j.r+'</b> cm<br>'+
 'IR left '+(j.irl?'<b>BLOCK</b>':'clear')+' &nbsp; IR right '+(j.irr?'<b>BLOCK</b>':'clear')+'<br>'+
 'Encoder L '+j.el+' &nbsp; R '+j.er+'<br>'+
 'Tilt '+j.p+'&deg; '+(j.mpu?'':'(MPU-6050 not found)');
 document.getElementById('mt').innerHTML=
 'Pins read back from the ESP32:<br>'+
 'Ch A OUT1/2: IN1(D26)='+j.i1+' IN2(D25)='+j.i2+' ENA(D18) PWM='+j.ea+'<br>'+
 'Ch B OUT3/4: IN3(TX2)='+j.i3+' IN4(D5)='+j.i4+' ENB(D19) PWM='+j.eb;
}).catch(()=>{});},500);
</script></body></html>
)rawliteral";

void handleRoot() { server.send(200, "text/html", PAGE); }

void handleCmd() {
  if (server.hasArg("d") && server.arg("d").length() > 0) dir = server.arg("d")[0];
  if (server.hasArg("s")) speedVal = server.arg("s").toInt();
  if (server.hasArg("g")) guardOn = (server.arg("g") == "1");
  lastCmd = millis();
  applyDrive();
  server.send(200, "text/plain", "ok");
}

void handleStatus() {
  char buf[320];
  snprintf(buf, sizeof(buf),
           "{\"f\":%.0f,\"l\":%.0f,\"r\":%.0f,\"irl\":%d,\"irr\":%d,\"el\":%ld,\"er\":%ld,\"p\":%.1f,\"mpu\":%d,"
           "\"i1\":%d,\"i2\":%d,\"ea\":%d,\"i3\":%d,\"i4\":%d,\"eb\":%d}",
           distF, distL, distR, digitalRead(IR_L) == LOW, digitalRead(IR_R) == LOW,
           (long)encL, (long)encR, pitchDeg, mpuOk ? 1 : 0,
           // IN pins: real pad level (pinMode OUTPUT = 0x03 keeps the input buffer on in
           // core 4.x), so a pin shorted to GND / 5 V shows a value that differs from the
           // command. EN pins: PWM duty register.
           digitalRead(PIN_IN1), digitalRead(PIN_IN2), (int)ledcRead(PIN_ENA),
           digitalRead(PIN_IN3), digitalRead(PIN_IN4), (int)ledcRead(PIN_ENB));
  server.send(200, "application/json", buf);
}

// ---------------------------------------------------------------- setup / loop
void setup() {
  Serial.begin(115200);
  setupPins();                 // pins_final.h: every motor pin LOW, PWM 0
  drive(0, 0);
  attachInterrupt(digitalPinToInterrupt(ENC_L), isrL, RISING);
  attachInterrupt(digitalPinToInterrupt(ENC_R), isrR, RISING);
  mpuInit();

  WiFi.mode(WIFI_AP);
  WiFi.softAP(AP_SSID, AP_PASS);
  server.on("/", handleRoot);
  server.on("/cmd", handleCmd);
  server.on("/status", handleStatus);
  server.begin();

  Serial.printf("ROBOCAR ready. Wi-Fi: %s  password: %s  open http://%s\n",
                AP_SSID, AP_PASS, WiFi.softAPIP().toString().c_str());
  Serial.printf("MPU-6050: %s\n", mpuOk ? "found" : "NOT found (check SDA 21 / SCL 22)");
  // PWM self-check: ledcWrite() returns false if that EN pin has no PWM attached
  // (software fault, not wiring). ledcReadFreq() can't be used: it returns 0 at duty 0.
  bool pwmA = ledcWrite(PIN_ENA, 0), pwmB = ledcWrite(PIN_ENB, 0);
  Serial.printf("PWM ENA(D18) %s, ENB(D19) %s, SWAP_SIDES=%d\n",
                pwmA ? "OK" : "NOT ATTACHED", pwmB ? "OK" : "NOT ATTACHED", SWAP_SIDES);
}

// USB serial test (115200): send a, z, k, m, F, B, L, R or S - runs that command at
// speed 150 and prints the pins read back. Holds for CMD_TIMEOUT_MS, then stops.
void serialTest() {
  if (!Serial.available()) return;
  char c = Serial.read();
  if (!strchr("azkmFBLRS", c)) return;
  dir = c;
  speedVal = PWM_MAX;
  lastCmd = millis();
  applyDrive();
  Serial.printf("cmd %c -> A: IN1=%d IN2=%d ENA=%lu | B: IN3=%d IN4=%d ENB=%lu\n", c,
                digitalRead(PIN_IN1), digitalRead(PIN_IN2), (unsigned long)ledcRead(PIN_ENA),
                digitalRead(PIN_IN3), digitalRead(PIN_IN4), (unsigned long)ledcRead(PIN_ENB));
}

void loop() {
  server.handleClient();
  serialTest();
  unsigned long now = millis();

  // stop when commands stop arriving (button released late, Wi-Fi lost)
  if (dir != 'S' && now - lastCmd > CMD_TIMEOUT_MS) {
    dir = 'S';
    applyDrive();
  }

  // one ultrasonic every 40 ms, in turn: no cross-talk
  static unsigned long tUs = 0;
  static uint8_t which = 0;
  if (now - tUs >= 40) {
    tUs = now;
    if (which == 0)      distF = readCm(TRIG_F, ECHO_F);
    else if (which == 1) distL = readCm(TRIG_L, ECHO_L);
    else                 distR = readCm(TRIG_R, ECHO_R);
    which = (which + 1) % 3;
    if (forwardish(dir)) applyDrive();       // re-check the front-wall guard
  }

  static unsigned long tM = 0;
  if (now - tM >= 100) {
    tM = now;
    mpuRead();
  }

  // on-board blue LED: on while driving, slow blink while waiting
  digitalWrite(PIN_LED, dir != 'S' ? HIGH : ((now / 500) % 2));
}
