package com.anandu.windsor.mg

/**
 * MG India TAP schemas, transcribed field for field (same order, same bounds) from
 * the ASN.1 in mg-ismart-india-client's tap.py. Order matters: UPER has no tags.
 */
object Schemas {
    private fun f(name: String, type: AsnType) = AsnField(name, type)
    private fun o(name: String, type: AsnType) = AsnField(name, type, optional = true)
    private fun int(lb: Long, ub: Long) = AsnInt(lb, ub)

    private val dataEncoding = AsnEnum(listOf("perUnaligned", "der", "ber"))

    val dispatcherV21 = AsnSeq(
        o("uid", AsnIa5(50, 50)),
        o("token", AsnIa5(40, 40)),
        f("applicationID", AsnIa5(3, 3)),
        o("vin", AsnIa5(17, 17)),
        f("messageID", int(0, 255)),
        f("eventCreationTime", int(0, 2147483647)),
        o("eventID", int(0, 2147483647)),
        o("ulMessageCounter", int(0, 65535)),
        o("dlMessageCounter", int(0, 65535)),
        o("ackMessageCounter", int(0, 65535)),
        o("ackRequired", AsnBool),
        o("applicationDataLength", int(0, 65535)),
        o("applicationDataEncoding", dataEncoding),
        o("applicationDataProtocolVersion", int(0, 65535)),
        o("testFlag", int(1, 3)),
        o("result", int(0, 65535)),
        o("errorMessage", AsnOctets(1, 1024)),
    )

    val statusReq = AsnSeq(f("vehStatusReqType", int(0, 255)))

    val rvcReq = AsnSeq(
        f("rvcReqType", AsnOctets(1, 1)),
        o(
            "rvcParams",
            AsnSeqOf(
                1, 10,
                AsnSeq(f("paramId", int(0, 65535)), f("paramValue", AsnOctets(1, 255))),
            ),
        ),
    )

    private val position = AsnSeq(
        f(
            "wayPoint",
            AsnSeq(
                f(
                    "position",
                    AsnSeq(
                        f("latitude", int(-90000000, 90000000)),
                        f("longitude", int(-180000000, 180000000)),
                        f("altitude", int(-100, 8900)),
                    ),
                ),
                f("heading", int(0, 359)),
                f("speed", int(-1000, 4500)),
                f("hdop", int(0, 1000)),
                f("satellites", int(0, 16)),
            ),
        ),
        f("timestamp4Short", AsnSeq(f("seconds", int(0, 2147483647)))),
        f("gpsStatus", AsnEnum(listOf("noGpsSignal", "timeFix", "fix2D", "fix3D"))),
    )

    private val basicStatus = AsnSeq(
        f("driverDoor", AsnBool),
        f("passengerDoor", AsnBool),
        f("rearLeftDoor", AsnBool),
        f("rearRightDoor", AsnBool),
        f("bootStatus", AsnBool),
        f("bonnetStatus", AsnBool),
        f("lockStatus", AsnBool),
        o("driverWindow", AsnBool),
        o("passengerWindow", AsnBool),
        o("rearLeftWindow", AsnBool),
        o("rearRightWindow", AsnBool),
        o("sunroofStatus", AsnBool),
        // Misspelt in MG's own schema; kept as-is.
        o("frontRrightTyrePressure", int(0, 255)),
        o("frontLeftTyrePressure", int(0, 255)),
        o("rearRightTyrePressure", int(0, 255)),
        o("rearLeftTyrePressure", int(0, 255)),
        o("wheelTyreMonitorStatus", int(0, 255)),
        f("sideLightStatus", AsnBool),
        f("dippedBeamStatus", AsnBool),
        f("mainBeamStatus", AsnBool),
        o("vehicleAlarmStatus", int(0, 255)),
        f("engineStatus", int(0, 255)),
        f("powerMode", int(0, 255)),
        f("lastKeySeen", int(0, 65535)),
        f("currentJourneyDistance", int(0, 65535)),
        f("currentJourneyID", int(0, 2147483647)),
        f("interiorTemperature", int(-128, 127)),
        f("exteriorTemperature", int(-128, 127)),
        f("fuelLevelPrc", int(0, 255)),
        f("fuelRange", int(0, 65535)),
        f("remoteClimateStatus", int(0, 255)),
        o("frontLeftSeatHeatLevel", int(0, 255)),
        o("frontRightSeatHeatLevel", int(0, 255)),
        f("canBusActive", AsnBool),
        f("timeOfLastCANBUSActivity", int(0, 2147483647)),
        f("clstrDspdFuelLvlSgmt", int(0, 255)),
        f("mileage", int(0, 2147483647)),
        f("batteryVoltage", int(0, 65535)),
        o("extendedData1", int(0, 2147483647)),
        o("extendedData2", int(0, 2147483647)),
        f("handBrake", AsnBool),
    )

    private val extStatus = AsnSeq(
        f("vehicleAlerts", AsnSeqOf(0, 64, AsnSeq(f("id", int(0, 255)), f("value", int(0, 255))))),
    )

    val statusResp = AsnSeq(
        f("statusTime", int(0, 2147483647)),
        f("gpsPosition", position),
        f("basicVehicleStatus", basicStatus),
        o("extendedVehicleStatus", extStatus),
    )

    val rvcStatus = AsnSeq(
        f("rvcReqType", AsnOctets(1, 1)),
        f("rvcReqSts", AsnOctets(1, 1)),
        o("failureType", int(0, 255)),
        f("gpsPosition", position),
        f("basicVehicleStatus", basicStatus),
    )

    private val chargingStatus = AsnSeq(
        f("realtimePower", int(0, 65535)),
        o("powerLevelPrc", int(0, 65535)),
        f("chargingState", AsnBool),
        f("chargingGunState", AsnBool),
        f("fuelRange", int(0, 65535)),
        f("chargingType", int(0, 255)),
        o("chargingTimeLevelPrc", int(0, 65535)),
        o("startTime", int(0, 2147483647)),
        o("endTime", int(0, 2147483647)),
        f("chargingCurrent", int(0, 65535)),
        f("chargingVoltage", int(0, 65535)),
        o("chargingPileID", AsnIa5(0, 64)),
        o("chargingPileSupplier", AsnIa5(0, 64)),
        o("workingCurrent", int(0, 65535)),
        o("workingVoltage", int(0, 65535)),
        o("mileageSinceLastCharge", int(0, 65535)),
        o("powerUsageSinceLastCharge", int(0, 65535)),
        o("mileageOfDay", int(0, 65535)),
        o("powerUsageOfDay", int(0, 65535)),
        o("staticEnergyConsumption", int(0, 65535)),
        o("chargingElectricityPhase", int(0, 255)),
        o("chargingDuration", int(0, 2147483647)),
        o("lastChargeEndingPower", int(0, 65535)),
        o("totalBatteryCapacity", int(0, 65535)),
        o("fotaLowestVoltage", int(0, 255)),
        f("mileage", int(0, 2147483647)),
        o("extendedData1", int(0, 2147483647)),
        o("extendedData2", int(0, 2147483647)),
        o("extendedData3", AsnIa5(0, 1024)),
        o("extendedData4", AsnIa5(0, 1024)),
    )

    val chargingResp = AsnSeq(
        f("statusTime", int(0, 2147483647)),
        f("gpsPosition", position),
        f("vehicleChargingStatus", chargingStatus),
    )

    // ---- the older V1.1 dispatcher, used by login errors and PIN verification ----

    val dispatcherV11 = AsnSeq(
        o("uid", AsnIa5(50, 50)),
        o("token", AsnIa5(40, 40)),
        f("applicationID", AsnIa5(3, 3)),
        o("vin", AsnIa5(17, 17)),
        f("eventCreationTime", int(0, 4294967295)),
        o("eventID", int(0, 281474976710655)),
        f("messageID", int(0, 255)),
        o("messageCounter", AsnSeq(f("uplinkCounter", int(0, 255)), f("downlinkCounter", int(0, 255)))),
        o("ackRequired", AsnBool),
        o("statelessDispatcherMessage", AsnBool),
        o("crqmRequest", AsnBool),
        o("basicPosition", AsnSeq(f("latitude", int(-90000000, 90000000)), f("longitude", int(-180000000, 180000000)))),
        o(
            "networkInfo",
            AsnSeq(
                f("mccNetwork", AsnNumeric(3, 3)),
                f("mncNetwork", AsnNumeric(3, 3)),
                f("mccSim", AsnNumeric(3, 3)),
                f("mncSim", AsnNumeric(3, 3)),
                f("signalStrength", int(0, 99)),
            ),
        ),
        o("simInfo", AsnNumeric(19, 19)),
        o("hmiLanguage", AsnEnum(listOf("simplifiedChinese", "english", "spanish", "arabic", "hindi"))),
        f("iccID", AsnNumeric(20, 20)),
        f("applicationDataLength", int(0, 4294967295)),
        o("applicationDataEncoding", dataEncoding),
        f("applicationDataProtocolVersion", int(0, 65535)),
        o("testFlag", int(1, 3)),
        o("result", int(0, 65535)),
        o("errorMessage", AsnOctets(1, 1024)),
    )

    val pinReq = AsnSeq(f("pin", AsnIa5(32, 32)))
}
