package com.example.falldetector.alert

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FallEventJsonTest {

    private val sensors = SensorSnapshot(
        freeFallMs = 240,
        freeFallMinG = 0.12f,
        gyroscopeAvailable = true,
        gyroBeforeImpact = Vector3(4f, 0.5f, -3f),
        rotationBeforeImpactRadS = 5.2f,
        accelerometer = Vector3(1.5f, -2.25f, 29.5f),
        accelMagnitudeG = 3.1f,
        peakImpactG = 3.4f,
        gyroAfterImpact = Vector3(0f, 1f, 8f),
        rotationAfterImpactRadS = 8.1f,
    )

    private fun event(
        location: LocationInfo,
        sensors: SensorSnapshot = this.sensors,
        battery: BatteryInfo? = BatteryInfo(levelPercent = 76, charging = false),
        network: NetworkInfo? = NetworkInfo(connected = true, type = "wifi", validated = true),
        deviceId: String? = "phone-01",
    ) = FallEvent(
        eventId = "evt-123",
        timestampMs = 1_760_000_000_000,
        sensors = sensors,
        location = location,
        battery = battery,
        network = network,
        deviceId = deviceId,
        appVersionName = "1.1",
        appVersionCode = 2,
    )

    private fun parse(e: FallEvent) = JSONObject(FallEventJson.toJson(e))

    @Test
    fun fullEvent_containsAllFields() {
        val json = parse(
            event(
                LocationInfo.Available(
                    latitude = 23.8103,
                    longitude = 90.4125,
                    accuracyM = 8.5f,
                    fixTimeMs = 1_760_000_000_000 - 2_000,
                    provider = "fused",
                    source = LocationInfo.Source.CURRENT,
                ),
            ),
        )

        assertEquals("evt-123", json.getString("event_id"))
        assertEquals("fall_detected", json.getString("event_type"))
        assertEquals("2025-10-09T08:53:20Z", json.getString("timestamp"))
        assertEquals(1_760_000_000_000, json.getLong("timestamp_ms"))
        assertEquals("phone-01", json.getString("device_id"))
        assertEquals("1.1", json.getString("app_version"))
        assertEquals(2, json.getInt("app_version_code"))

        val loc = json.getJSONObject("location")
        assertTrue(loc.getBoolean("available"))
        assertEquals("current_fix", loc.getString("source"))
        assertEquals(23.8103, loc.getDouble("latitude"), 1e-9)
        assertEquals(90.4125, loc.getDouble("longitude"), 1e-9)
        assertEquals(8.5, loc.getDouble("accuracy_m"), 1e-9)
        assertEquals(2_000, loc.getLong("fix_age_ms"))

        assertEquals(2, json.getInt("schema_version"))
        val s = json.getJSONObject("sensors")
        assertTrue(s.getBoolean("gyroscope_available"))

        val before = s.getJSONObject("before_impact")
        assertEquals(240, before.getLong("free_fall_ms"))
        assertEquals(0.12, before.getDouble("free_fall_min_g"), 1e-9)
        assertEquals(5.2, before.getDouble("rotation_rad_s"), 1e-9)
        assertEquals(4.0, before.getJSONObject("gyroscope").getDouble("x"), 1e-9)
        assertEquals(-3.0, before.getJSONObject("gyroscope").getDouble("z"), 1e-9)

        val after = s.getJSONObject("after_impact")
        assertEquals(3.4, after.getDouble("peak_impact_g"), 1e-9)
        val accel = after.getJSONObject("accelerometer")
        assertEquals(1.5, accel.getDouble("x"), 1e-9)
        assertEquals(-2.25, accel.getDouble("y"), 1e-9)
        assertEquals(29.5, accel.getDouble("z"), 1e-9)
        assertEquals(8.1, after.getDouble("rotation_rad_s"), 1e-9)
        assertEquals(8.0, after.getJSONObject("gyroscope").getDouble("z"), 1e-9)

        assertEquals(76, json.getJSONObject("battery").getInt("level_percent"))
        assertFalse(json.getJSONObject("battery").getBoolean("charging"))
        assertEquals("wifi", json.getJSONObject("network").getString("type"))
    }

    @Test
    fun lastKnownLocation_isMarkedAsSuch() {
        val json = parse(
            event(
                LocationInfo.Available(
                    latitude = 1.0,
                    longitude = 2.0,
                    accuracyM = null,
                    fixTimeMs = 1_760_000_000_000 - 600_000,
                    provider = null,
                    source = LocationInfo.Source.LAST_KNOWN,
                ),
            ),
        )
        val loc = json.getJSONObject("location")
        assertEquals("last_known", loc.getString("source"))
        assertTrue(loc.isNull("accuracy_m"))
        assertTrue(loc.isNull("provider"))
        assertEquals(600_000, loc.getLong("fix_age_ms"))
    }

    @Test
    fun unavailableLocation_isExplicit() {
        val json = parse(event(LocationInfo.Unavailable(LocationInfo.Reason.PERMISSION_DENIED)))
        val loc = json.getJSONObject("location")
        assertFalse(loc.getBoolean("available"))
        assertEquals("permission_denied", loc.getString("reason"))
        assertTrue(loc.isNull("latitude"))
        assertTrue(loc.isNull("longitude"))
        assertTrue(loc.isNull("accuracy_m"))
    }

    @Test
    fun missingOptionalData_isNullNotOmitted() {
        val noGyro = sensors.copy(
            gyroscopeAvailable = false,
            gyroBeforeImpact = null,
            rotationBeforeImpactRadS = null,
            gyroAfterImpact = null,
            rotationAfterImpactRadS = null,
        )
        val json = parse(
            event(
                LocationInfo.Unavailable(LocationInfo.Reason.NO_CONSENT),
                sensors = noGyro,
                battery = null,
                network = null,
                deviceId = "  ",
            ),
        )
        assertTrue(json.has("device_id") && json.isNull("device_id"))
        assertTrue(json.has("battery") && json.isNull("battery"))
        assertTrue(json.has("network") && json.isNull("network"))
        val s = json.getJSONObject("sensors")
        assertFalse(s.getBoolean("gyroscope_available"))
        assertTrue(s.getJSONObject("before_impact").isNull("rotation_rad_s"))
        assertTrue(s.getJSONObject("before_impact").getJSONObject("gyroscope").isNull("x"))
        assertTrue(s.getJSONObject("after_impact").isNull("rotation_rad_s"))
        val content = json.getString("content")
        assertTrue("Before impact: free-fall 240 ms (min 0.12 g), rotation n/a (no gyroscope)" in content)
        assertTrue("After impact: impact 3.4 g, rotation n/a (no gyroscope)" in content)
    }

    @Test
    fun content_summarizesAvailableLocation() {
        val json = parse(
            event(
                LocationInfo.Available(
                    latitude = 23.8103,
                    longitude = 90.4125,
                    accuracyM = 8.5f,
                    fixTimeMs = 1_760_000_000_000,
                    provider = "fused",
                    source = LocationInfo.Source.CURRENT,
                ),
            ),
        )
        val content = json.getString("content")
        assertTrue(content.startsWith("🚨 FALL DETECTED"))
        assertTrue("Location: 23.810300, 90.412500 ±9 m (current fix)" in content)
        assertTrue("https://maps.google.com/?q=23.810300,90.412500" in content)
        assertTrue("Before impact: free-fall 240 ms (min 0.12 g), rotation 5.2 rad/s" in content)
        assertTrue("After impact: impact 3.4 g, rotation 8.1 rad/s" in content)
        assertTrue("Battery: 76% (not charging)" in content)
        assertTrue("Device: phone-01" in content)
        assertTrue("Event ID: evt-123" in content)
    }

    @Test
    fun content_reportsUnavailableLocation() {
        val content = parse(event(LocationInfo.Unavailable(LocationInfo.Reason.PERMISSION_DENIED)))
            .getString("content")
        assertTrue("Location: unavailable (permission_denied)" in content)
        assertFalse("maps.google.com" in content)
    }

    @Test
    fun saturatedImpact_isFlaggedInJsonAndContent() {
        val json = parse(
            event(
                LocationInfo.Unavailable(LocationInfo.Reason.NO_FIX),
                sensors = sensors.copy(
                    peakImpactG = 16f,
                    accelMaxRangeG = 16f,
                    impactSaturated = true,
                    sampleRateHz = 200,
                ),
            ),
        )
        val s = json.getJSONObject("sensors")
        assertTrue(s.getJSONObject("after_impact").getBoolean("impact_saturated"))
        assertEquals(16.0, s.getDouble("accel_max_range_g"), 1e-9)
        assertEquals(200, s.getInt("sample_rate_hz"))
        assertTrue("After impact: impact ≥16.0 g (sensor limit reached" in json.getString("content"))
    }

    @Test
    fun isClipped_detectsAnyAxisAtRangeLimit() {
        val range = 156.9f // 16 g
        assertTrue(Vector3(0f, -156.9f, 3f).isClipped(range))
        assertTrue(Vector3(155f, 0f, 0f).isClipped(range))
        assertFalse(Vector3(100f, 100f, 100f).isClipped(range)) // large magnitude, no axis clipped
    }

    @Test
    fun detection_isAddedWithoutChangingExistingFields() {
        val plain = parse(event(LocationInfo.Unavailable(LocationInfo.Reason.NO_FIX)))
        assertTrue(plain.has("detection") && plain.isNull("detection"))

        val detection = DetectionInfo(
            decision = "needs_confirmation",
            score = 5,
            confidence = 0.6f,
            motionContextBefore = "still",
            evidence = listOf("falling_phase" to 2, "orientation_changed" to 1),
            confirmation = DetectionInfo.Confirmation.NO_RESPONSE,
        )
        val json = JSONObject(
            FallEventJson.toJson(event(LocationInfo.Unavailable(LocationInfo.Reason.NO_FIX)).copy(detection = detection)),
        )
        val d = json.getJSONObject("detection")
        assertEquals("needs_confirmation", d.getString("decision"))
        assertEquals(5, d.getInt("score"))
        assertEquals("no_response_timeout", d.getString("confirmation"))
        assertEquals(2, d.getJSONObject("evidence").getInt("falling_phase"))
        assertTrue("possible fall: no response" in json.getString("content"))
        assertEquals(2, json.getInt("schema_version"))
        assertEquals(3.4, json.getJSONObject("sensors").getJSONObject("after_impact").getDouble("peak_impact_g"), 1e-9)
    }

    @Test
    fun nanSensorValue_becomesNull() {
        val json = parse(
            event(
                LocationInfo.Unavailable(LocationInfo.Reason.NO_FIX),
                sensors = sensors.copy(accelMagnitudeG = Float.NaN),
            ),
        )
        assertTrue(
            json.getJSONObject("sensors").getJSONObject("after_impact")
                .getJSONObject("accelerometer").isNull("magnitude_g"),
        )
    }
}
