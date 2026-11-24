package com.anandu.windsor.mg

import kotlin.math.roundToLong

/**
 * TAP framing: how requests are wrapped and how the car's answers are unwrapped.
 * A line-by-line port of tap.py and the framing parts of client.py.
 */
object Tap {
    private const val RESERVED_SIZE = 16
    private const val PROTOCOL_VERSION = 33
    private const val V11_PROTOCOL_VERSION = 17
    private const val APP_PROTOCOL = 513L
    const val STATUS_APP_ID = "511"
    const val CONTROL_APP_ID = "510"
    const val PIN_APP_ID = "313"

    /** The charging frame answers its own request: messageID 8 with an empty payload. */
    private const val CHARGE_MESSAGE_ID = 8L
    private const val CHARGE_APP_LEN = 63
    private const val PASSWORD_MAX_LEN = 16
    private const val TYRE_PSI_PER_UNIT = 0.2

    private const val LOGIN_DISPATCHER_TEMPLATE_HEX =
        "11005600882c60c183060c183060c183060c183060c183060c183060c183060c183060c183" +
            "060c183060c183060c183060c1ab06200000000020200468acf134468acf1342468acf134" +
            "2468acf1342000000000100a0"

    data class Dispatcher(val fields: Map<String, Any?>) {
        val result: Long get() = (fields["result"] as Long?) ?: 0L
        val eventId: Long? get() = fields["eventID"] as Long?
        val vin: String? get() = fields["vin"] as String?
        val applicationId: String? get() = fields["applicationID"] as String?
    }

    private fun nowSeconds() = System.currentTimeMillis() / 1000

    // ---------------------------------------------------------------- encoders

    private fun frameV21(dispatcher: ByteArray, app: ByteArray): String {
        val dispatcherLength = dispatcher.size + 3
        if (dispatcherLength > 255) throw MgException("TAP dispatcher too large")
        val payload = byteArrayOf(PROTOCOL_VERSION.toByte(), dispatcherLength.toByte(), 0) +
            ByteArray(RESERVED_SIZE) + dispatcher + app
        return "1" + "%04X".format(payload.size + 3) + MgCrypto.hex(payload).uppercase()
    }

    private fun dispatcher(
        uid: String, token: String, vin: String, appId: String, app: ByteArray, eventId: Long, messageId: Long = 1,
    ): ByteArray = Uper.encode(
        Schemas.dispatcherV21,
        mapOf(
            "uid" to uid,
            "token" to token,
            "applicationID" to appId,
            "vin" to vin,
            "messageID" to messageId,
            "eventCreationTime" to nowSeconds(),
            "eventID" to eventId,
            "ulMessageCounter" to 0L,
            "dlMessageCounter" to 0L,
            "ackMessageCounter" to 0L,
            "ackRequired" to false,
            "applicationDataLength" to app.size.toLong(),
            "applicationDataEncoding" to "perUnaligned",
            "applicationDataProtocolVersion" to APP_PROTOCOL,
            "testFlag" to 2L,
            "result" to 0L,
        ),
    )

    fun encodeStatusRequest(uid: String, token: String, vin: String, eventId: Long): String {
        val app = Uper.encode(Schemas.statusReq, mapOf("vehStatusReqType" to 2L))
        return frameV21(dispatcher(uid, token, vin, STATUS_APP_ID, app, eventId), app)
    }

    fun encodeChargeRequest(uid: String, token: String, vin: String, eventId: Long): String {
        val app = ByteArray(0)
        return frameV21(dispatcher(uid, token, vin, STATUS_APP_ID, app, eventId, CHARGE_MESSAGE_ID), app)
    }

    fun encodeControlRequest(
        uid: String, token: String, vin: String, eventId: Long, type: Int, params: List<Pair<Int, ByteArray>>,
    ): String {
        val request = mutableMapOf<String, Any?>("rvcReqType" to byteArrayOf(type.toByte()))
        if (params.isNotEmpty()) {
            request["rvcParams"] = params.map { (id, value) -> mapOf("paramId" to id.toLong(), "paramValue" to value) }
        }
        val app = Uper.encode(Schemas.rvcReq, request)
        return frameV21(dispatcher(uid, token, vin, CONTROL_APP_ID, app, eventId), app)
    }

    fun encodePinRequest(uid: String, token: String, vin: String, pinHash: String): String {
        val app = Uper.encode(Schemas.pinReq, mapOf("pin" to pinHash))
        val body = Uper.encode(
            Schemas.dispatcherV11,
            mapOf(
                "uid" to uid,
                "token" to token,
                "applicationID" to PIN_APP_ID,
                "vin" to vin,
                "eventCreationTime" to nowSeconds(),
                "messageID" to 1L,
                "messageCounter" to mapOf("uplinkCounter" to 1L, "downlinkCounter" to 0L),
                "simInfo" to "1234567890987654321",
                "iccID" to "12345678901234567890",
                "applicationDataLength" to app.size.toLong(),
                "applicationDataEncoding" to "perUnaligned",
                "applicationDataProtocolVersion" to APP_PROTOCOL,
                "testFlag" to 2L,
            ),
        )
        val dispatcherLength = body.size + 4
        if (dispatcherLength > 255) throw MgException("TAP PIN dispatcher too large")
        val payload = byteArrayOf(V11_PROTOCOL_VERSION.toByte(), 0, dispatcherLength.toByte(), 0) + body + app
        return "%04X".format(payload.size * 2 + 5) + "1" + MgCrypto.hex(payload).uppercase()
    }

    fun encodeLoginApp(password: String, deviceId: String): ByteArray {
        val w = BitWriter()
        w.write(1, 1)
        writeString(w, password.take(PASSWORD_MAX_LEN), 6, 30)
        writeString(w, deviceId, 1, 200)
        return w.toByteArray()
    }

    private fun writeString(w: BitWriter, value: String, min: Int, max: Int) {
        if (value.length !in min..max) {
            throw MgException(if (max == 30) "Password must be 6 to 16 characters" else "string length out of range")
        }
        w.write((value.length - min).toLong(), bitsFor((max - min).toLong()))
        value.forEach { w.write(it.code.toLong(), 7) }
    }

    fun buildLoginBody(phone: String, password: String, deviceId: String): String {
        val dispatcher = MgCrypto.unhex(LOGIN_DISPATCHER_TEMPLATE_HEX)
        val app = encodeLoginApp(password, deviceId)
        setFixed7bit(dispatcher, 48, phone.padStart(50, '0'))
        setMsbBits(dispatcher, 419, 32, nowSeconds())
        val n = dispatcher.size
        val appHexLength = app.size * 2
        for (i in 0 until 4) dispatcher[n - 7 + i] = (appHexLength ushr (8 * (3 - i))).toByte()
        dispatcher[n - 3] = 1
        dispatcher[n - 2] = 0
        dispatcher[n - 1] = 160.toByte()
        val rawWithoutLength = "1" + MgCrypto.hex(dispatcher + app).uppercase()
        return "%04X".format(rawWithoutLength.length + 4) + rawWithoutLength
    }

    // ---------------------------------------------------------------- decoders

    private fun decodeV21(raw: String): Pair<Dispatcher, ByteArray?> {
        val text = raw.trim()
        if (text.length < 5 || text[0] != '1') throw MgException("unexpected TAP v2.1 response framing")
        val data = MgCrypto.unhex(text.substring(5))
        if (data.size < 19) throw MgException("short TAP v2.1 response")
        if (data[0].toInt() != PROTOCOL_VERSION) throw MgException("unsupported TAP response protocol")
        val dispatcherLength = data[1].toInt() and 0xFF
        val dispatcherEnd = RESERVED_SIZE + dispatcherLength
        if (dispatcherLength < 3 || dispatcherEnd > data.size) throw MgException("invalid TAP dispatcher length")
        val disp = try {
            Dispatcher(Uper.decode(Schemas.dispatcherV21, data.copyOfRange(19, dispatcherEnd)))
        } catch (e: AsnException) {
            throw MgException("invalid TAP dispatcher", e)
        }
        val encoding = disp.fields["applicationDataEncoding"]
        if (encoding != null && encoding != "perUnaligned") throw MgException("unsupported TAP app encoding")
        val protocol = disp.fields["applicationDataProtocolVersion"]
        if (protocol != null && protocol != APP_PROTOCOL) throw MgException("unsupported TAP app protocol")
        if (disp.result !in listOf(0L, 4L, 6L)) return disp to null
        val appLength = ((disp.fields["applicationDataLength"] as Long?) ?: 0L).toInt()
        if (appLength == 0) return disp to null
        if (dispatcherEnd + appLength > data.size) throw MgException("truncated TAP app data")
        return disp to data.copyOfRange(dispatcherEnd, dispatcherEnd + appLength)
    }

    /** One status-endpoint answer: either the full status, or the charging frame, or neither (still pending). */
    data class StatusAnswer(val dispatcher: Dispatcher, val status: CarStatus?, val charge: ChargeStatus?)

    fun decodeStatusAndCharge(raw: String): StatusAnswer {
        val (disp, app) = decodeV21(raw)
        if (disp.applicationId != STATUS_APP_ID) throw MgException("unexpected status application identity")
        if (app == null || app.isEmpty()) return StatusAnswer(disp, null, null)
        decodeChargeApp(app)?.let { return StatusAnswer(disp, null, it) }
        val status = try {
            parseStatus(Uper.decode(Schemas.statusResp, app))
        } catch (e: Exception) {
            null
        }
        return StatusAnswer(disp, status, null)
    }

    data class ControlAnswer(val dispatcher: Dispatcher, val reqType: Int?, val reqStatus: Int?)

    fun decodeControlResponse(raw: String): ControlAnswer {
        val (disp, app) = decodeV21(raw)
        if (disp.applicationId != CONTROL_APP_ID) throw MgException("unexpected control application identity")
        if (app == null || app.isEmpty()) return ControlAnswer(disp, null, null)
        val control = try {
            Uper.decode(Schemas.rvcStatus, app)
        } catch (e: AsnException) {
            throw MgException("invalid TAP control payload", e)
        }
        val type = (control["rvcReqType"] as ByteArray?)?.firstOrNull()?.toInt()?.and(0xFF)
        val sts = (control["rvcReqSts"] as ByteArray?)?.firstOrNull()?.toInt()?.and(0xFF)
        return ControlAnswer(disp, type, sts)
    }

    fun decodePinResponse(raw: String): Dispatcher {
        val text = raw.trim()
        val payload = MgCrypto.unhex(if (text.length >= 5 && text[4] == '1') text.substring(5) else text)
        if (payload.size < 4) throw MgException("short TAP PIN header")
        val dispatcherLength = (payload[2].toInt() and 0xFF) + ((payload[3].toInt() and 0xFF) shl 8)
        if (payload[0].toInt() != V11_PROTOCOL_VERSION || dispatcherLength <= 4 || dispatcherLength > payload.size) {
            throw MgException("invalid TAP PIN dispatcher header")
        }
        val disp = try {
            Dispatcher(Uper.decode(Schemas.dispatcherV11, payload.copyOfRange(4, dispatcherLength)))
        } catch (e: AsnException) {
            throw MgException("invalid TAP PIN dispatcher", e)
        }
        if (disp.applicationId != PIN_APP_ID) throw MgException("unexpected PIN application identity")
        return disp
    }

    /** Returns (uid, token) or throws the server's own rejection message. */
    fun decodeLoginResponse(raw: String): Pair<String, String> {
        val text = raw.trim()
        if (text.length < 5 || text[4] != '1') throw MgException("Unexpected TAP login response framing")
        val payload = MgCrypto.unhex(text.substring(5))
        if (payload.size < 4) throw MgException("TAP login response is too short")
        val dispatcherLength = (payload[2].toInt() and 0xFF) + ((payload[3].toInt() and 0xFF) shl 8)
        if (dispatcherLength < 4 || dispatcherLength > payload.size) throw MgException("Invalid TAP login dispatcher length")
        loginError(payload, dispatcherLength)?.let { throw it }
        val dispatcher = payload.copyOfRange(0, dispatcherLength)
        val app = payload.copyOfRange(dispatcherLength, payload.size)
        if (dispatcher.size < 50 || app.size * 8 < 6 + 40 * 7 + 40 * 7) {
            throw MgException(
                "Login rejected by MG India server (check phone/password, or the account may not be authorised for this app)",
            )
        }
        val uid = readFixed7bit(dispatcher, 300, 14).padStart(50, '0')
        val reader = BitReader(app)
        reader.read(6)
        val token = reader.readString(40, 40)
        val refresh = reader.readString(40, 40)
        if (token != refresh) throw MgException("Login token and refresh token differ")
        return uid to token
    }

    private fun loginError(payload: ByteArray, dispatcherEnd: Int): MgException? {
        if (dispatcherEnd <= 4) return null
        val disp = try {
            Uper.decode(Schemas.dispatcherV11, payload.copyOfRange(4, dispatcherEnd))
        } catch (e: Exception) {
            return null
        }
        val result = disp["result"] as Long? ?: return null
        if (result == 0L) return null
        val message = (disp["errorMessage"] as ByteArray?)?.let { String(it).trim() }
        val detail = message?.takeIf { it.isNotEmpty() } ?: "result $result"
        if (Regex("multi[\\s-]?factor|\\bmfa\\b", RegexOption.IGNORE_CASE).containsMatchIn(detail)) {
            return MgMfaRequired(
                "Two-step login (multi-factor) is on for this MG account. Turn it off in the MG iSMART app's " +
                    "security settings, then try again. ($detail)",
            )
        }
        return MgLoginRejected("MG India login rejected: $detail")
    }

    // ---------------------------------------------------------------- frame contents

    private fun Map<String, Any?>.long(key: String): Long? = this[key] as Long?
    private fun Map<String, Any?>.bool(key: String): Boolean? = this[key] as Boolean?

    private fun Long?.inRange(min: Long, max: Long): Long? = this?.takeIf { it in min..max }
    private fun Long?.tenths(): Double? = this?.let { it / 10.0 }
    private fun tyre(raw: Long?): Double? =
        raw.inRange(1, 255)?.let { (it * TYRE_PSI_PER_UNIT * 10).roundToLong() / 10.0 }

    @Suppress("UNCHECKED_CAST")
    internal fun parseGps(raw: Map<String, Any?>?): GpsPosition? {
        raw ?: return null
        val wayPoint = raw["wayPoint"] as Map<String, Any?>? ?: emptyMap()
        val position = wayPoint["position"] as Map<String, Any?>? ?: emptyMap()
        val lat = position.long("latitude").inRange(-90_000_000, 90_000_000)?.let { it / 1e6 }
        val lon = position.long("longitude").inRange(-180_000_000, 180_000_000)?.let { it / 1e6 }
        val fix = raw["gpsStatus"] in listOf("fix2D", "fix3D")
        return GpsPosition(
            latitude = lat,
            longitude = lon,
            speedKmh = wayPoint.long("speed").inRange(0, 4500).tenths(),
            headingDeg = wayPoint.long("heading").inRange(0, 359)?.toInt(),
            hasFix = fix && lat != null && lon != null,
        )
    }

    @Suppress("UNCHECKED_CAST")
    internal fun parseStatus(raw: Map<String, Any?>): CarStatus {
        val b = raw["basicVehicleStatus"] as Map<String, Any?>? ?: raw
        val locked = b.bool("lockStatus")
        val doors = listOf("driverDoor", "passengerDoor", "rearLeftDoor", "rearRightDoor", "bootStatus", "bonnetStatus")
            .map { b.bool(it) }
        var driverWindow = b.bool("driverWindow")
        val otherWindows = listOf("passengerWindow", "rearLeftWindow", "rearRightWindow").map { b.bool(it) }
        // MG India sometimes reports a stale driver-window-open bit on a fully closed, locked car.
        if (driverWindow == true && locked == true && (doors + otherWindows).none { it == true }) driverWindow = false
        val climate = b.long("remoteClimateStatus")
        return CarStatus(
            statusTime = raw.long("statusTime"),
            locked = locked,
            driverDoorOpen = doors[0],
            passengerDoorOpen = doors[1],
            rearLeftDoorOpen = doors[2],
            rearRightDoorOpen = doors[3],
            bootOpen = doors[4],
            bonnetOpen = doors[5],
            driverWindowOpen = driverWindow,
            passengerWindowOpen = otherWindows[0],
            rearLeftWindowOpen = otherWindows[1],
            rearRightWindowOpen = otherWindows[2],
            sunroofOpen = b.bool("sunroofStatus"),
            climateRunning = climate?.let { it == 2L || it == 3L },
            interiorTemperature = b.long("interiorTemperature").inRange(-60, 90)?.toInt(),
            exteriorTemperature = b.long("exteriorTemperature").inRange(-60, 90)?.toInt(),
            fuelLevel = b.long("fuelLevelPrc").inRange(0, 100)?.toInt(),
            rangeKm = b.long("fuelRange").tenths(),
            odometerKm = b.long("mileage").tenths(),
            auxBatteryVoltage = b.long("batteryVoltage").tenths(),
            tyreFrontLeftPsi = tyre(b.long("frontLeftTyrePressure")),
            tyreFrontRightPsi = tyre(b.long("frontRrightTyrePressure") ?: b.long("frontRightTyrePressure")),
            tyreRearLeftPsi = tyre(b.long("rearLeftTyrePressure")),
            tyreRearRightPsi = tyre(b.long("rearRightTyrePressure")),
            handbrake = b.bool("handBrake"),
            gps = parseGps(raw["gpsPosition"] as Map<String, Any?>?),
            sideLightsOn = b.bool("sideLightStatus"),
            dippedBeamOn = b.bool("dippedBeamStatus"),
            mainBeamOn = b.bool("mainBeamStatus"),
            alarmStatus = b.long("vehicleAlarmStatus")?.toInt(),
            engineStatus = b.long("engineStatus")?.toInt(),
            powerMode = b.long("powerMode")?.toInt(),
            lastKeySeen = b.long("lastKeySeen")?.toInt(),
            journeyId = b.long("currentJourneyID")?.takeIf { it > 0 },
            journeyKm = b.long("currentJourneyDistance")?.let { it * 0.1 },
            seatLevelDriver = b.long("frontLeftSeatHeatLevel")?.toInt(),
            seatLevelPassenger = b.long("frontRightSeatHeatLevel")?.toInt(),
        )
    }

    /** Current is sent in 0.05 A steps about a 1000 A zero point. */
    private fun amps(raw: Long): Double = 1000.0 - raw * 0.05

    @Suppress("UNCHECKED_CAST")
    fun decodeChargeApp(app: ByteArray?): ChargeStatus? {
        if (app == null || app.size != CHARGE_APP_LEN) return null
        return try {
            val frame = Uper.decode(Schemas.chargingResp, app)
            val cs = frame["vehicleChargingStatus"] as Map<String, Any?>
            val soc = cs.long("powerLevelPrc")
            val timeLevel = cs.long("chargingTimeLevelPrc")
            ChargeStatus(
                isCharging = cs.bool("chargingState")!!,
                isPluggedIn = cs.bool("chargingGunState")!!,
                soc = soc?.takeIf { it in 0..1000 }?.let { it * 0.1 },
                rangeKm = cs.long("fuelRange")!! * 0.1,
                chargingVoltage = cs.long("chargingVoltage")!! * 0.25,
                chargingCurrent = amps(cs.long("chargingCurrent")!!),
                batteryEnergyKwh = cs.long("realtimePower")!! * 0.1,
                chargeTimeElapsedS = cs.long("chargingDuration"),
                startTime = cs.long("startTime")?.takeIf { it != 0L },
                chargeTimeRemainingMin = timeLevel?.takeIf { it != 0xFFFFL }?.toInt(),
                chargingPileId = (cs["chargingPileID"] as String?)?.takeIf { it.isNotEmpty() },
                chargingPileSupplier = (cs["chargingPileSupplier"] as String?)?.takeIf { it.isNotEmpty() },
                odometerKm = cs.long("mileage")!! * 0.1,
                distanceSinceLastChargeKm = cs.long("mileageSinceLastCharge")?.let { it * 0.1 },
                powerUsageSinceLastChargeKwh = cs.long("powerUsageSinceLastCharge")?.let { it * 0.1 },
                statusTime = frame.long("statusTime")!!,
            )
        } catch (e: Exception) {
            null
        }
    }

    /** Test hook: the raw app payload of a v2.1 frame. */
    internal fun appPayload(raw: String): ByteArray? = decodeV21(raw).second

    // ---------------------------------------------------------------- fixed-offset bit helpers

    internal fun setMsbBits(buf: ByteArray, offset: Int, count: Int, value: Long) {
        for (i in 0 until count) {
            val absolute = offset + i
            val mask = 1 shl (7 - absolute % 8)
            val bit = (value shr (count - 1 - i)) and 1L
            val current = buf[absolute / 8].toInt()
            buf[absolute / 8] = (if (bit == 1L) current or mask else current and mask.inv()).toByte()
        }
    }

    private fun setFixed7bit(buf: ByteArray, offset: Int, value: String) {
        value.forEachIndexed { i, c -> setMsbBits(buf, offset + i * 7, 7, c.code.toLong()) }
    }

    private fun readFixed7bit(buf: ByteArray, offset: Int, count: Int): String {
        val reader = BitReader(buf, offset)
        return buildString { repeat(count) { append(reader.read(7).toInt().toChar()) } }
    }
}
