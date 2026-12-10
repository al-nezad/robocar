                                                                                                          # Fall detection: design and limits

## Pipeline (`app/src/main/java/com/example/falldetector/detection/`, `FallDetector.kt`)

| Stage | Where | What |
|---|---|---|
| A. Motion context | `FallDetector`, `FeatureExtractor.context` | 7 s sample buffer; context before the event (resting / still / light / active / vigorous); resting detection for low-power sampling |
| B. Candidate | `FallDetector` | any sample >= 2.0 g; a larger peak within 1 s re-anchors (stumble then fall, throw then landing); later impacts are queued as their own candidates |
| C. Fall sequence | `FeatureExtractor` | falling phase (< 0.65 g), partial dip (< 0.8 g), weightless time (< 0.25 g), downward-speed estimate, launch spike, rotation before impact, impact peak |
| D. After impact | `FeatureExtractor` | movement 1.0-3.0 s after impact, orientation change vs before, lying flat on a surface |
| E. Score | `FallClassifier` | points per piece of evidence (`EvidenceWeights`); >= 6 fall, 5 ask, else reject. No single peak decides; free-fall and rotation are not required |
| F. Alert | `FallMonitorService` | fall: red screen + webhook. Ambiguous: "Are you OK?" for 30 s, then alert unless dismissed. 30 s cooldown; one alert per event |

All thresholds live in `DetectionConfig`. Every candidate is logged under the `FallCandidate` tag with its features, score and evidence:

```
adb logcat -s FallCandidate
```

## Evidence

| Evidence | Points | Why |
|---|---|---|
| impact >= 4.0 g / >= 2.5 g | +3 / +2 | sensitive: cushioned field falls landed at 2.6-3.1 g |
| falling phase >= 80 ms / partial dip >= 60 ms | +2 / +1 | |
| downward speed >= 1.8 / >= 1.0 m/s | +2 / +1 | |
| rotation 4-15 / 1.5-4 rad/s before impact | +2 / +1 | body tipping over (field falls 4-9) vs sitting down (~2) |
| orientation changed >= 35° | +1 | posture change |
| moving a little after impact (person down) | +1 | |
| phone weightless >= 180 ms | -8 | the phone itself was airborne: thrown, dropped, jump |
| launch spike >= 3 g before the fall | -4 | throw. Counts as push-off (-1) when the event ends lying down* |
| rotation > 15 / > 20 rad/s | -3 / -6 | phone spinning on its own (field: tosses 23-40, falls 4-9) |
| moving a lot after impact (std > 0.40 g) | -5 | walking, running, got up |
| phone lay flat and motionless before | -4 | not on a person |
| dead still and flat afterwards | -2 | lying alone on a surface |
| orientation unchanged (< 20°) | -3 | ended in the same posture: jump, bump, vibration (field jumps 7-11°, falls 25-86°) |
| weightless 80-179 ms | -3 | body briefly airborne: hop or jump (field jumps 141 ms). Waived when the event ends lying down* |
| push-off 2-3 g before the fall | -1 | jump take-off |
| vigorous movement before | -2 | jumping, running |

**Soft landing (2.0-2.5 g)** with a posture change >= 30°, a dip or downward speed (or a posture change >= 60°)
and stillness afterwards: asks "Are you OK?" from a score of 3, even below the normal 5.

* Ends lying down: orientation changed >= 35° and slight movement afterwards (0.005-0.08 g, breathing),
unlike a phone lying alone (<= 0.004 g) or someone standing again. A deliberate drop onto a mattress
with the phone in a pocket is nearly weightless at the hip (field: 179 ms) after a knee-buckle spike.

## Validation

- `FallDetectorTest`: 33 end-to-end scenarios on synthetic streams (pocket, hand, bag falls; tosses, throws, drops, knocks off a table; walking, running, jumping, stairs, sitting down, lying down, vehicle, cycling, bumps; cooldown; 50 Hz; no gyroscope).
- `FallClassifierTest`: replay of 28 field recordings (Galaxy S24 Ultra; trouser pocket and hand; chair and standing falls onto a mattress, throws, tosses, 7 ft drops).
- Synthetic signals are simplified; real accuracy has to be measured with field tests per placement.

## Known ambiguous cases

- **Phone leaves the hand during a fall** and lies alone afterwards: looks like a dropped phone, usually rejected.
- **Unconscious person, phone in a bag lying flat**: after-fall stillness looks like a phone lying alone (-2); may only reach "Are you OK?".
- **Deliberately flopping onto a bed or sofa** with a hard landing: can look like a fall; may trigger the prompt or an alert.
- **Sitting down hard (phone in a pocket)**: looks like a soft fall onto a bed. Below 2.5 g it asks "Are you OK?" (tap "I'm OK"); 2.5 g or more with a big posture change can alert.
- **Soft pocket falls below 2.5 g** (mattress): ask "Are you OK?" when the posture changes >= 30° and the person stays still; the alert follows after 30 s without an answer. Below 2.0 g they are not noticed at all.
- **Hand-held falls with arm swings above 15 rad/s**: counted as phone spinning, may be missed.
- **No gyroscope**: spinning tosses cannot be recognised; detection relies on the accelerometer only.
- **Phone not on the person** (on a table while the person falls elsewhere): cannot be detected.
- **Sensor range**: impacts above 16 g are clipped (reported as at least 16 g).

## Battery

- Foreground service with a partial wake lock; 200 Hz accelerometer + gyroscope while moving.
- After 60 s lying flat and still: 50 Hz accelerometer only, gyroscope off; full rate on the first movement.
- Sensor processing runs on a background thread (`FallSensors`), not the main thread.

## Testing on a mattress

A mattress keeps impacts around 2.5-3 g; these count as impacts (>= 2.5 g), so a test fall with
tipping over and lying still usually alerts; weaker ones show "Are you OK?" (alert after 30 s without an answer).
Falls onto a hard floor land harder and alert immediately. Lie still for at least 3 s after a test
fall: getting up within 3 s counts as recovered.

A phone dropped or thrown on its own (e.g. from 7 ft) is rejected by design.
