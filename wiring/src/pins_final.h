// ROBOCAR FINAL pin map - matches ROBOCAR_FINAL_Wiring.pdf (27 Nov 2026).
// Replaces pins.h. 20 of 23 usable GPIOs used; GPIO4, GPIO15, GPIO23 spare.
#pragma once
#include <Arduino.h>
#include <Wire.h>

// 2x L298N, 4WD: #1 = FRONT axle, #2 = REAR axle. On BOTH boards channel A
// (IN1, IN2, ENA -> OUT1/OUT2) = LEFT motor, channel B (IN3, IN4, ENB -> OUT3/OUT4)
// = RIGHT motor. Each GPIO below goes to the same pin on both boards.
// Pull BOTH EN jumpers on both boards. Keep 5V-EN jumpers; never join the 5V pins.
#define PIN_IN1   26   // IN1 of both L298N (left dir A)
#define PIN_IN2   25   // IN2 of both L298N (left dir B)
#define PIN_IN3   17   // IN3 of both L298N (right dir A, TX2 print)
#define PIN_IN4    5   // IN4 of both L298N (right dir B)
#define PIN_ENA   18   // ENA of both L298N (left PWM)
#define PIN_ENB   19   // ENB of both L298N (right PWM)
#define PWM_FREQ 1000
#define PWM_BITS    8
#define PWM_MAX   150  // TT motors 3-6 V; L298N gives ~9 V at 255

// HC-SR04 x3 (ECHO through 1k / 2k divider)
#define TRIG_F 13
#define ECHO_F 32
#define TRIG_L 14
#define ECHO_L 33
#define TRIG_R 27
#define ECHO_R 12   // strapping pin: 2k divider keeps it LOW at boot

// Input-only pins (modules have their own pull-ups)
#define IR_L   36   // VP, LOW = obstacle
#define IR_R   39   // VN
// Wheel encoders = 2x HC-020K slot sensors (5 V), OUT through 1k / 2k divider
#define ENC_L     34   // left  HC-020K OUT (input-only)
#define ENC_R     35   // right HC-020K OUT (input-only)

// Bumpers removed 1 Dec: GPIO15 is free, leave it unconnected.
// GPIO4 free: E-stop removed 1 Dec

// Bus
#define GPS_RX 16   // RX2 <- GPS TX, 9600 baud
#define PIN_SDA 21  // MPU-6050 0x68
#define PIN_SCL 22

// Outputs
#define PIN_LED    2   // on-board blue LED only - no external LED
// GPIO23 free: siren removed 1 Dec

inline void setupPins() {
  const int outs[] = {PIN_IN1, PIN_IN2, PIN_IN3, PIN_IN4,
                      TRIG_F, TRIG_L, TRIG_R, PIN_LED};
  for (int p : outs) { pinMode(p, OUTPUT); digitalWrite(p, LOW); }
  const int ins[] = {ECHO_F, ECHO_L, ECHO_R, IR_L, IR_R, ENC_L, ENC_R};
  for (int p : ins) pinMode(p, INPUT);
  ledcAttach(PIN_ENA, PWM_FREQ, PWM_BITS);  // Arduino-ESP32 core 3.x
  ledcAttach(PIN_ENB, PWM_FREQ, PWM_BITS);
  ledcWrite(PIN_ENA, 0);
  ledcWrite(PIN_ENB, 0);
  Wire.begin(PIN_SDA, PIN_SCL);
  Serial2.begin(9600, SERIAL_8N1, GPS_RX, -1);  // RX only
}

// speed -255..255 per side (front + rear together), clamped to PWM_MAX
inline void drive(int left, int right) {
  auto one = [](int v, int a, int b, int en) {
    v = constrain(v, -PWM_MAX, PWM_MAX);
    digitalWrite(a, v > 0);
    digitalWrite(b, v < 0);
    ledcWrite(en, abs(v));
  };
  one(left, PIN_IN1, PIN_IN2, PIN_ENA);
  one(right, PIN_IN3, PIN_IN4, PIN_ENB);
}
