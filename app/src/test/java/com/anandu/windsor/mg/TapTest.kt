package com.anandu.windsor.mg

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Captured MG Windsor charging frames from mg-ismart-india-client's test suite
 * (identifiers sanitised, charging payload untouched). Expected values are the ones
 * the MG app showed on screen at capture time.
 */
class TapTest {
    private val charging70 =
        "100C721750000000000000000000000000000000000F0F983060C183060C183060C183" +
            "060C183060C183060C183060C183060C183060C183060C183060C183060C183060C183" +
            "060C18305AC183060B5A3060C16B860C182D60C183060C183060C1830C38B1E46AC58D" +
            "48B4EA56933983060C183060C183109000000000000000000FC0201400000D4FEA4B6A" +
            "BA9500ABA95000190043E801E000000002F3C30004100AF308B6020114D4FDE781AAEB" +
            "CE11373017E13730026415A401600002F4D008200038FE5"

    private val charging74 =
        "100C721750000000000000000000000000000000000F0F983060C183060C183060C183" +
            "060C183060C183060C183060C183060C183060C183060C183060C183060C183060C183" +
            "060C18305AC183060B5A3060C16B860C182D60C183060C183060C1830C38B1E46AC58D" +
            "48B4EA56933983060C183060C183109000000000000000000FC0201400000D4FEBAF0A" +
            "BA9500ABA95000192303E801A000000002F3C30004440B93091A0200F7D4FDE781AAEB" +
            "CE11373817E53738026415A4012C00034DB808880038FE5"

    private val idle100 =
        "100C721750000000000000000000000000000000000F0F983060C183060C183060C183" +
            "060C183060C183060C183060C183060C183060C183060C183060C183060C183060C183" +
            "060C18305AC183060B5A3060C16B860C182D60C183060C183060C1830C38B1E46AC58D" +
            "48B4EA56933983060C183060C183109000000000000000000FC0201400000D4FFAA0AA" +
            "BA9500ABA95000191D63E8025600000002F3C30005D40FA10C8006FFFF000000000000" +
            "0001388018B93880027800000000000000000BA80038FE5"

    private val charging17aSoc45 =
        "100C721750000000000000000000000000000000000F0F983060C183060C183060C183" +
            "060C183060C183060C183060C183060C183060C183060C183060C183060C183060C183" +
            "060C18305AC183060B5A3060C16B860C182D60C183060C183060C1830C38B1E46AC58D" +
            "48B4EA56933983060C183060C183109000000000000000000FC0201400000D508C250A" +
            "BA9500ABA95000191CA3E801E000000002F3C3000298070B058C0201ACD508C125AB01" +
            "8159332817A13328025C0E800218000004B005300039634"

    private val charging11a =
        "100C721750000000000000000000000000000000000F0F983060C183060C183060C183" +
            "060C183060C183060C183060C183060C183060C183060C183060C183060C183060C183" +
            "060C18305AC183060B5A3060C16B860C182D60C183060C183060C1830C38B1E46AC58D" +
            "48B4EA56933983060C183060C183109000000000000000000FC0201400000D5010A08A" +
            "BA9500ABA950001926E3E801A000000002F3C30004A80C8309F60200B7D501081DAAF2" +
            "0F49352017E5352002640ABC012C000007B009500039294"

    private fun charge(raw: String): ChargeStatus {
        val answer = Tap.decodeStatusAndCharge(raw)
        assertNull(answer.status)
        return assertNotNull(answer.charge).let { answer.charge!! }
    }

    private fun near(expected: Double, actual: Double?) = assertEquals(expected, actual!!, 1e-6)

    @Test
    fun charging70() {
        val s = charge(charging70)
        assertTrue(s.isCharging)
        assertTrue(s.isPluggedIn)
        near(70.0, s.soc)
        near(223.0, s.rangeKm)
        near(382.0, s.chargingVoltage)
        near(4.2, s.chargingCurrent)
        assertEquals(24218L, s.chargeTimeElapsedS)
        assertEquals(1786704832L, s.startTime)
        assertEquals(1786729051L, s.statusTime)
        near(26.0, s.batteryEnergyKwh)
        assertEquals(276, s.chargeTimeRemainingMin)
        near(8.8, s.powerUsageSinceLastChargeKwh)
        near(23344.5, s.odometerKm)
        near(138.5, s.distanceSinceLastChargeKm)
        near(1.6044, s.chargingPowerKw)
    }

    @Test
    fun charging74() {
        val s = charge(charging74)
        near(74.0, s.soc)
        near(233.0, s.rangeKm)
        assertEquals(382.25, s.chargingVoltage, 0.0)
        near(4.1, s.chargingCurrent)
        near(27.3, s.batteryEnergyKwh)
        assertEquals(1786704832L, s.startTime)
    }

    @Test
    fun charging11a() {
        val s = charge(charging11a)
        near(80.0, s.soc)
        near(10.8, s.chargingCurrent)
        near(29.8, s.batteryEnergyKwh)
        near(7.5, s.powerUsageSinceLastChargeKwh)
    }

    @Test
    fun charging17aSoc45() {
        val s = charge(charging17aSoc45)
        near(45.0, s.soc)
        near(17.1, s.chargingCurrent)
        near(16.6, s.batteryEnergyKwh)
    }

    @Test
    fun idleFull() {
        val s = charge(idle100)
        assertFalse(s.isCharging)
        assertTrue(s.isPluggedIn)
        near(100.0, s.soc)
        near(320.0, s.rangeKm)
        assertEquals(395.5, s.chargingVoltage, 0.0)
        near(0.0, s.chargingCurrent)
        near(37.3, s.batteryEnergyKwh)
        near(0.0, s.powerUsageSinceLastChargeKwh)
        assertNull(s.startTime)
        assertNull(s.chargeTimeRemainingMin)
    }

    /** The strongest check on the schema transcription: decode then re-encode gives the same bytes. */
    @Test
    fun chargingFramesReencodeByteForByte() {
        for (raw in listOf(charging70, charging74, charging11a, charging17aSoc45, idle100)) {
            val app = Tap.appPayload(raw)!!
            val decoded = Uper.decode(Schemas.chargingResp, app)
            assertArrayEquals(app, Uper.encode(Schemas.chargingResp, decoded))
        }
    }

    @Test
    fun dispatcherReencodesByteForByte() {
        val data = MgCrypto.unhex(charging70.substring(5))
        val end = 16 + (data[1].toInt() and 0xFF)
        val dispatcher = data.copyOfRange(19, end)
        val decoded = Uper.decode(Schemas.dispatcherV21, dispatcher)
        assertEquals("511", decoded["applicationID"])
        assertArrayEquals(dispatcher, Uper.encode(Schemas.dispatcherV21, decoded))
    }

    @Test
    fun requestsRoundTripThroughOurOwnDecoder() {
        val body = Tap.encodeStatusRequest("1".repeat(50), "2".repeat(40), "3".repeat(17), 7)
        val data = MgCrypto.unhex(body.substring(5))
        assertEquals(33, data[0].toInt())
        val end = 16 + (data[1].toInt() and 0xFF)
        val disp = Uper.decode(Schemas.dispatcherV21, data.copyOfRange(19, end))
        assertEquals("3".repeat(17), disp["vin"])
        assertEquals(7L, disp["eventID"])
        assertEquals(1L, disp["applicationDataLength"])
        assertEquals(2.toByte(), data[end])
    }

    @Test
    fun pinRequestDecodesAsV11() {
        val body = Tap.encodePinRequest("1".repeat(50), "2".repeat(40), "3".repeat(17), "A".repeat(32))
        val payload = MgCrypto.unhex(body.substring(5))
        val len = payload[2].toInt() and 0xFF
        val disp = Uper.decode(Schemas.dispatcherV11, payload.copyOfRange(4, len))
        assertEquals("313", disp["applicationID"])
        assertEquals("12345678901234567890", disp["iccID"])
        assertEquals("A".repeat(32), Uper.decode(Schemas.pinReq, payload.copyOfRange(len, payload.size))["pin"])
    }

    @Test
    fun loginErrorMessageIsSurfaced() {
        val body = Uper.encode(
            Schemas.dispatcherV11,
            mapOf(
                "applicationID" to "501",
                "eventCreationTime" to 1L,
                "messageID" to 1L,
                "iccID" to "12345678901234567890",
                "applicationDataLength" to 0L,
                "applicationDataProtocolVersion" to 513L,
                "result" to 15030L,
                "errorMessage" to "Incorrect password. You may have another 2 attempts".toByteArray(),
            ),
        )
        val payload = byteArrayOf(17, 0, (body.size + 4).toByte(), 0) + body
        val raw = "00001" + MgCrypto.hex(payload)
        val e = runCatching { Tap.decodeLoginResponse(raw) }.exceptionOrNull()
        assertTrue(e is MgLoginRejected)
        assertTrue(e!!.message!!.contains("Incorrect password"))
    }

    @Test
    fun loginSuccessShape() {
        val dispatcher = ByteArray(50).also { it[2] = 50 }
        val w = BitWriter()
        w.write(0, 6)
        repeat(2) { "T".repeat(40).forEach { c -> w.write(c.code.toLong(), 7) } }
        val raw = "00001" + MgCrypto.hex(dispatcher + w.toByteArray())
        val (uid, token) = Tap.decodeLoginResponse(raw)
        assertEquals("T".repeat(40), token)
        assertEquals(50, uid.length)
    }

    @Test
    fun loginBodyKeepsTheTemplateShape() {
        val body = Tap.buildLoginBody("9876543210", "secret123", MgCrypto.deviceId("9876543210"))
        assertEquals(body.length, body.substring(0, 4).toInt(16))
        assertEquals('1', body[4])
        // Password trimmed to the app's 16-character cap.
        assertArrayEquals(
            Tap.encodeLoginApp("0123456789ABCDEF", "d"),
            Tap.encodeLoginApp("0123456789ABCDEFextra", "d"),
        )
    }

    @Test
    fun cryptoHelpers() {
        assertEquals("9876543210", MgCrypto.normalizePhone("+91 98765 43210"))
        assertEquals(32, MgCrypto.hashControlPin("1234").length)
        assertEquals(103, MgCrypto.deviceId("9876543210").length)
        assertEquals(64, MgCrypto.tapSignature("0123456789ABCDEF").length)
        assertEquals(0, bitsFor(0))
        assertEquals(5, bitsFor(24))
        assertEquals(32, bitsFor(4294967295))
    }

    @Test
    fun tyreAndWindowQuirks() {
        val s = Tap.parseStatus(
            mapOf(
                "statusTime" to 1L,
                "basicVehicleStatus" to mapOf(
                    "lockStatus" to true,
                    "driverWindow" to true,
                    "frontRrightTyrePressure" to 179L,
                    "frontLeftTyrePressure" to 169L,
                    "rearRightTyrePressure" to 177L,
                    "rearLeftTyrePressure" to 0L,
                    "fuelLevelPrc" to 50L,
                    "batteryVoltage" to 140L,
                ),
            ),
        )
        assertEquals(33.8, s.tyreFrontLeftPsi!!, 0.0)
        assertEquals(35.8, s.tyreFrontRightPsi!!, 0.0)
        assertEquals(35.4, s.tyreRearRightPsi!!, 0.0)
        assertNull(s.tyreRearLeftPsi)
        assertEquals(false, s.driverWindowOpen)
        assertEquals(14.0, s.auxBatteryVoltage!!, 0.0)
    }
}
