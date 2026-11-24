package com.anandu.windsor.mg

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Session(val uid: String, val token: String)

/**
 * Talks to MG India's servers the way the iSMART app does (ported from
 * mg-ismart-india-client 0.3.0). Not thread-safe: callers serialise every call.
 *
 * [onSession] is told whenever a fresh login happens, so the token can be saved and
 * reused. Every login counts against MG's small daily quota, so we log in only
 * when the server says the saved session has expired.
 */
class MgClient(
    phone: String,
    private val password: String,
    var vin: String?,
    private val pinHash: String?,
    session: Session?,
    private val onSession: (Session) -> Unit = {},
) {
    private val phone = MgCrypto.normalizePhone(phone)
    private val deviceId = MgCrypto.deviceId(this.phone)
    var session: Session? = session
        private set

    val hasPin: Boolean get() = !pinHash.isNullOrEmpty()

    companion object {
        private const val TAP_LOGIN_URL = "https://iov-tap.mgindia.co.in/TAP.Web/ota.mp"
        private const val TAP_STATUS_URL = "https://iov-tap.mgindia.co.in/TAP.Web/ota.mpv21"
        private const val GATEWAY_BASE = "https://iov-gateway.mgindia.co.in/api.app/v1"
        private const val USER_AGENT = "CER_IKE_01/2.3.0 (iPad; iOS 26.3; Scale/2.00)"
        private const val CONTROL_ATTEMPTS = 15
        private const val CONTROL_DELAY_MS = 2000L
        private const val LOGIN_ATTEMPTS = 3
        private const val LOGIN_DELAY_MS = 1500L
        private const val STATUS_ATTEMPTS = 10
        private const val STATUS_DELAY_MS = 1500L
        private val RESULT_PENDING = listOf(0L, 4L, 6L)
        private const val RESULT_SESSION_INVALID = 2L
        /** The server refuses the charging frame to shared (non-owner) accounts. */
        private const val CHARGE_RESULT_UNAVAILABLE = 5L
    }

    // ---------------------------------------------------------------- http

    private class HttpResult(val code: Int, val body: String, val headers: Map<String, String>)

    private suspend fun http(
        method: String, url: String, body: String?, headers: Map<String, String>,
    ): HttpResult = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 30_000
            conn.readTimeout = 30_000
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = conn.responseCode
            val stream = if (code >= 400) conn.errorStream else conn.inputStream
            val text = stream?.bufferedReader()?.use { it.readText() } ?: ""
            val out = conn.headerFields.filterKeys { it != null }
                .mapKeys { it.key.lowercase() }
                .mapValues { it.value.firstOrNull() ?: "" }
            HttpResult(code, text, out)
        } finally {
            conn.disconnect()
        }
    }

    private fun tapHeaders(body: String) = mapOf(
        "User-Agent" to USER_AGENT,
        "Content-Type" to "text/plain",
        "Accept" to "*/*",
        "Accept-Language" to "en-US;q=1",
        "APP-SIGNATURE" to MgCrypto.tapSignature(body),
        "SIGNATURE" to "1",
    )

    // ---------------------------------------------------------------- login & gateway

    suspend fun login() {
        var lastError: Exception? = null
        repeat(LOGIN_ATTEMPTS) { attempt ->
            val body = Tap.buildLoginBody(phone, password, deviceId)
            try {
                val response = http("POST", TAP_LOGIN_URL, body, tapHeaders(body))
                if (response.code >= 400) {
                    lastError = MgException("Login failed: HTTP ${response.code}")
                } else {
                    val (uid, token) = Tap.decodeLoginResponse(response.body)
                    val fresh = Session(uid, token)
                    session = fresh
                    onSession(fresh)
                    return
                }
            } catch (e: MgLoginRejected) {
                // A definite verdict; every retry costs one of the day's login attempts.
                throw e
            } catch (e: MgException) {
                lastError = e
            } catch (e: IOException) {
                lastError = e
            }
            if (attempt < LOGIN_ATTEMPTS - 1) delay(LOGIN_DELAY_MS)
        }
        throw MgException("Could not log in to MG: ${lastError?.message}", lastError)
    }

    private suspend fun requireSession(): Session = session ?: run { login(); session!! }

    suspend fun gatewayGet(path: String, params: Map<String, String> = emptyMap(), retry: Boolean = true): JSONObject {
        val s = requireSession()
        val cleanPath = "/" + path.trimStart('/')
        val query = params.entries.joinToString("&") {
            URLEncoder.encode(it.key, "UTF-8") + "=" + URLEncoder.encode(it.value, "UTF-8")
        }
        val signingPath = cleanPath + if (query.isNotEmpty()) "?$query" else ""
        val timestamp = System.currentTimeMillis().toString()
        val contentType = "application/json"
        val headers = mapOf(
            "User-Agent" to USER_AGENT,
            "Content-Type" to contentType,
            "APP-CONTENT-ENCRYPTED" to "1",
            "APP-LANGUAGE-TYPE" to "en-us",
            "APP-LOGIN-TOKEN" to s.token,
            "APP-USER-ID" to s.uid,
            "APP-SEND-DATE" to timestamp,
            "APP-VERIFICATION-STRING" to MgCrypto.gatewaySignature(signingPath, timestamp, contentType),
            "ORIGINAL-CONTENT-TYPE" to contentType,
        )
        val response = http("GET", GATEWAY_BASE + signingPath, null, headers)
        if (response.code >= 400) throw MgException("Gateway $cleanPath failed: HTTP ${response.code}")
        val plain = MgCrypto.decryptGatewayBody(
            response.body,
            response.headers["app-send-date"] ?: "",
            response.headers["original-content-type"] ?: "application/json",
        )
        val parsed = JSONObject(plain)
        val code = if (parsed.has("code") && !parsed.isNull("code")) parsed.optInt("code") else null
        if (code == 7) {
            if (!retry) throw MgException("Gateway session remains invalid after login")
            login()
            return gatewayGet(path, params, retry = false)
        }
        if (code != null && code != 0) {
            throw MgException(parsed.optString("message").ifEmpty { "Gateway error code $code" })
        }
        return parsed
    }

    suspend fun vehicles(): List<Vehicle> {
        val data = gatewayGet("/vehicle/userVinList")
        val list = asList(data).filterIsInstance<JSONObject>().map { VehicleParsing.parse(it) }
        if (vin == null) vin = list.firstOrNull()?.vin
        return list
    }

    suspend fun capabilities(): Capabilities {
        val v = vin ?: vehicles().let { vin } ?: throw MgException("No vehicle on this account")
        val payloads = mutableListOf<JSONObject>()
        // The vehicle record carries the model configuration (BOOT, WINDOW, S61, T11...) as itemCode/itemValue pairs.
        runCatching {
            asList(gatewayGet("/vehicle/userVinList")).filterIsInstance<JSONObject>().firstOrNull { it.str("vin") == v }?.let { payloads += it }
        }
        for (path in listOf(
            "/vehicle/feature/list",
            "/vehicle/service/subscription",
            "/navi/vehicle/co2info",
            "/navi/vehicle/co2info/supplementInfo",
        )) {
            try {
                payloads += gatewayGet(path, mapOf("vin" to v))
            } catch (e: MgLoginRejected) {
                throw e
            } catch (e: Exception) {
                // Some endpoints are missing for some models; the rest still tell us enough.
            }
        }
        return discoverCapabilities(payloads)
    }

    private fun discoverCapabilities(payloads: List<JSONObject>): Capabilities {
        val cfg = mutableMapOf<String, String>()
        val featureIds = mutableSetOf<Int>()
        for (payload in payloads) {
            for (block in listOf("configuration", "config", "modelConfig")) {
                val obj = payload.optJSONObject(block) ?: continue
                obj.keys().forEach { k -> cfg[k] = obj.opt(k)?.toString() ?: "" }
            }
            payload.optJSONArray("vehicleModelConfiguration")?.let { items ->
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val code = item.str("itemCode") ?: continue
                    cfg[code] = item.opt("itemValue")?.toString() ?: ""
                }
            }
            for (item in asList(payload).filterIsInstance<JSONObject>()) {
                (item.str("featureId") ?: item.str("id"))?.toIntOrNull()?.let { featureIds += it }
            }
        }
        fun enabled(key: String) = cfg[key]?.uppercase() in setOf("1", "Y", "YES", "TRUE", "ON", "SUPPORTED")
        val remote = enabled("S61") || featureIds.isNotEmpty()
        val mask = cfg["WINDOW"] ?: ""
        val windows = mask.toList().zip(listOf(9, 10, 11, 12))
            .filter { (flag, _) -> flag.uppercaseChar() in "1YT" }
            .map { (_, id) -> id }
        return Capabilities(
            climate = enabled("T11") || 2 in featureIds,
            doorLock = remote,
            findMyCar = remote,
            tailgate = remote && enabled("BOOT"),
            sunroof = remote && enabled("S35"),
            heatedSeats = remote && enabled("HeatedSeat"),
            windowParamIds = if (remote) windows else emptyList(),
        )
    }

    // ---------------------------------------------------------------- status polling

    private suspend fun postTap(body: String, label: String): String {
        val response = http("POST", TAP_STATUS_URL, body, tapHeaders(body))
        if (response.code >= 400) throw MgException("$label failed: HTTP ${response.code}")
        return response.body
    }

    /**
     * Poll one request type until the wanted frame arrives. The car serves one outstanding
     * request per session, so status and charge are never interleaved.
     */
    private suspend fun <T> poll(
        build: (Session, String, Long) -> String,
        want: (Tap.StatusAnswer) -> T?,
        label: String,
        unavailableResult: Long? = null,
        tolerateFraming: Boolean = false,
    ): T? {
        val operationVin = vin ?: throw MgException("No vehicle selected")
        for (loginAttempt in 0 until 2) {
            var eventId = 0L
            var relogged = false
            for (attempt in 0 until STATUS_ATTEMPTS) {
                val s = requireSession()
                val text = postTap(build(s, operationVin, eventId), label)
                val answer = try {
                    Tap.decodeStatusAndCharge(text)
                } catch (e: MgException) {
                    if (!tolerateFraming) throw e
                    if (attempt < STATUS_ATTEMPTS - 1) delay(STATUS_DELAY_MS)
                    continue
                }
                val respVin = answer.dispatcher.vin
                if (respVin != null && respVin != operationVin) throw MgException("Response was for a different vehicle")
                val result = answer.dispatcher.result
                if (result == RESULT_SESSION_INVALID) {
                    if (loginAttempt == 0) {
                        login()
                        relogged = true
                        break
                    }
                    throw MgException("$label: MG session is invalid")
                }
                if (unavailableResult != null && result == unavailableResult) return null
                if (result !in RESULT_PENDING) throw MgException("$label failed: result $result")
                want(answer)?.let { return it }
                eventId = answer.dispatcher.eventId ?: eventId
                if (attempt < STATUS_ATTEMPTS - 1) delay(STATUS_DELAY_MS)
            }
            if (!relogged) return null
        }
        return null
    }

    /** Full status, with the EV charging frame attached when [includeCharge] and the car sends one. */
    suspend fun status(includeCharge: Boolean = true): CarStatus {
        requireSession()
        if (vin == null) vehicles()
        val status = poll(
            build = { s, v, e -> Tap.encodeStatusRequest(s.uid, s.token, v, e) },
            want = { it.status },
            label = "Status",
        ) ?: throw MgException("The car did not answer in time. It may be asleep or out of network; try again.")
        if (!includeCharge) return status
        val charge = poll(
            build = { s, v, e -> Tap.encodeChargeRequest(s.uid, s.token, v, e) },
            want = { it.charge },
            label = "Charge status",
            unavailableResult = CHARGE_RESULT_UNAVAILABLE,
            tolerateFraming = true,
        )
        return status.copy(charge = charge)
    }

    // ---------------------------------------------------------------- remote control

    private suspend fun verifyPin() {
        val hash = pinHash ?: throw MgException("Add your 4-digit MG app PIN in Settings to use remote controls")
        val operationVin = vin ?: vehicles().let { vin } ?: throw MgException("No vehicle selected")
        for (loginAttempt in 0 until 2) {
            val s = requireSession()
            val body = Tap.encodePinRequest(s.uid, s.token, operationVin, hash)
            val response = http("POST", TAP_LOGIN_URL, body, tapHeaders(body))
            if (response.code >= 400) throw MgException("PIN check failed: HTTP ${response.code}")
            val disp = Tap.decodePinResponse(response.body)
            if (disp.vin != null && disp.vin != operationVin) throw MgException("PIN response was for a different vehicle")
            when (disp.result) {
                0L -> return
                2L -> if (loginAttempt == 0) login() else break
                else -> throw MgException("MG rejected the PIN (result ${disp.result}). Check the PIN in Settings.")
            }
        }
        throw MgException("PIN check failed after logging in again")
    }

    private suspend fun control(name: String, type: Int, params: List<Pair<Int, ByteArray>>) {
        verifyPin()
        val operationVin = vin!!
        val s = session!!
        var eventId = 0L
        for (attempt in 0 until CONTROL_ATTEMPTS) {
            val body = Tap.encodeControlRequest(s.uid, s.token, operationVin, eventId, type, params)
            val text = try {
                postTap(body, name)
            } catch (e: Exception) {
                throw MgCommandIndeterminate("$name: no reply from MG, so it is unknown whether the car did it", e)
            }
            val answer = try {
                Tap.decodeControlResponse(text)
            } catch (e: MgException) {
                throw MgCommandIndeterminate("$name: MG's reply could not be read", e)
            }
            val result = answer.dispatcher.result
            if (result !in RESULT_PENDING) throw MgCommandIndeterminate("$name: outcome unknown (result $result)")
            val respVin = answer.dispatcher.vin
            if (respVin != null && respVin != operationVin) throw MgCommandIndeterminate("$name: reply was for another car")
            if (answer.reqType != null && answer.reqType != type) throw MgCommandIndeterminate("$name: reply was for another command")
            when (answer.reqStatus) {
                2 -> return
                null, 1 -> Unit
                else -> throw MgException("$name failed (status ${answer.reqStatus})")
            }
            eventId = answer.dispatcher.eventId ?: eventId
            if (eventId == 0L) throw MgCommandIndeterminate("$name: outcome unknown (no polling cursor)")
            if (attempt < CONTROL_ATTEMPTS - 1) delay(CONTROL_DELAY_MS)
        }
        throw MgCommandIndeterminate("$name did not complete")
    }

    private fun b(v: Int) = byteArrayOf(v.toByte())

    /**
     * AC on or off. Param 19 is the fan level, param 20 the target temperature as an index:
     * °C − 14 on SAIC cars (17 °C = 3, 28 °C = 14), the same mapping the SAIC iSMART gateway uses.
     */
    suspend fun climate(on: Boolean, tempC: Int = 17) {
        require(tempC in 17..28) { "Temperature must be 17 to 28 °C" }
        control(
            "Climate", 6,
            if (on) listOf(19 to b(3), 20 to b(tempC - 14), 255 to b(0)) else listOf(19 to b(0), 20 to b(0), 255 to b(0)),
        )
    }

    suspend fun doorLock(lock: Boolean) {
        val params = if (lock) emptyList() else listOf(4 to b(0), 5 to b(0), 6 to b(0), 7 to b(3), 255 to b(0))
        try {
            control(if (lock) "Lock" else "Unlock", if (lock) 1 else 2, params)
        } catch (e: MgCommandIndeterminate) {
            // MG sometimes performs a lock/unlock but never confirms it. Count it as done
            // only if a status measured after we started shows the wanted state.
            if (e.message?.contains("did not complete") != true) throw e
            val startedAt = System.currentTimeMillis() / 1000
            val status = try {
                status(includeCharge = false)
            } catch (_: Exception) {
                throw e
            }
            val measuredAt = status.statusTime
            if (measuredAt != null && measuredAt > startedAt && status.locked == lock) return
            throw e
        }
    }

    suspend fun findMyCar() = control("Find my car", 0, listOf(1 to b(1), 2 to b(1), 3 to b(1), 255 to b(0)))

    suspend fun releaseTailgate() =
        control("Tailgate", 2, listOf(4 to b(0), 5 to b(0), 6 to b(0), 7 to b(2), 255 to b(0)))

    /**
     * MG's heated-seat command (levels 0..3 for driver and passenger). The Windsor has ventilated,
     * not heated, seats; this is sent experimentally in case the car maps seat climate to it.
     */
    suspend fun heatedSeats(driver: Int, passenger: Int) {
        require(driver in 0..3 && passenger in 0..3) { "Seat levels must be 0 to 3" }
        control("Seats", 5, listOf(17 to b(driver), 18 to b(passenger), 255 to b(0)))
    }

    suspend fun windows(open: Boolean, ids: List<Int>) {
        val params = (8..12).map { it to b(if (it in ids) 1 else 0) } + (13 to b(if (open) 3 else 0))
        control("Windows", 3, params)
    }
}
