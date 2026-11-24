package com.anandu.windsor.ui

import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.BatterySaver
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CurrencyRupee
import androidx.compose.material.icons.outlined.EvStation
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Pin
import androidx.compose.material.icons.outlined.Power
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Widgets
import android.app.TimePickerDialog
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anandu.windsor.store.Prefs

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val prefs by vm.prefs.collectAsState()
    val account by vm.account.collectAsState()
    var pin by remember { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }
    fun save(p: Prefs) = vm.savePrefs(p)
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(uri)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TopBar("Settings", "Set it up once, then forget it", onBack = onBack)

        SectionHeader("Alerts", "What the app tells you about")

        SectionCard("Notifications", icon = Icons.Outlined.NotificationsActive) {
            ToggleRow("Charging", "Charging stopped, target reached, battery low", prefs.alertCharging) { save(prefs.copy(alertCharging = it)) }
            ToggleRow("Security", "Left unlocked, door or window open, lights on, alarm", prefs.alertSecurity) { save(prefs.copy(alertSecurity = it)) }
            ToggleRow("Health", "Low tyre pressure, slow puncture, weak 12V battery", prefs.alertHealth) { save(prefs.copy(alertHealth = it)) }
            Gap(6.dp)
            NumberField("Charge limit (%)", prefs.targetSocPct.toDouble()) { save(prefs.copy(targetSocPct = it.toInt().coerceIn(50, 100))) }
            NumberField("Low battery alert (%)", prefs.lowSocPct.toDouble()) { save(prefs.copy(lowSocPct = it.toInt().coerceIn(5, 50))) }
            NumberField("Low tyre alert (psi)", prefs.tyreLowPsi) { save(prefs.copy(tyreLowPsi = it)) }
            NumberField("Slow-puncture gap (psi)", prefs.tyreGapPsi) { save(prefs.copy(tyreGapPsi = it.coerceIn(1.0, 10.0))) }
        }

        val guardActivity = LocalContext.current as androidx.fragment.app.FragmentActivity
        SectionCard("Guard mode", icon = Icons.Outlined.Shield) {
            ToggleRow(
                "Alert me if the car moves",
                if (prefs.guardOn) "On. Watching for driving, switching on, or moving 300 m from where you set it."
                else "Turn on when you park and won't be using the car (also on the Controls tab).",
                prefs.guardOn,
            ) { on -> com.anandu.windsor.security.Biometric.authenticate(guardActivity, "Confirm it's you", if (on) "Turn Guard on" else "Turn Guard off", onFail = { if (it != "Cancelled") vm.say(it) }) { vm.setGuard(on) } }
            Muted("It notices at the next check, so up to ${prefs.pollMinutes} minutes late.")
        }

        SectionCard("Charge reminder", icon = Icons.Outlined.Power) {
            ToggleRow("Remind me to plug in", "Checks the car at the time below and notifies you if it's low and not plugged in", prefs.reminderOn) {
                save(prefs.copy(reminderOn = it))
            }
            TimeRow("Check at", prefs.reminderMinuteOfDay) { save(prefs.copy(reminderMinuteOfDay = it)) }
            NumberField("Remind when below (%)", prefs.reminderBelowPct.toDouble()) { save(prefs.copy(reminderBelowPct = it.toInt().coerceIn(10, 95))) }
        }

        SectionHeader("Comfort", "Cool the car before you get in")

        SectionCard("Pre-cool suggestions", icon = Icons.Outlined.AcUnit) {
            val readings by vm.readings.collectAsState()
            val habits = remember(readings) {
                com.anandu.windsor.domain.Departures.habits(com.anandu.windsor.domain.History.trips(readings), java.time.ZonedDateTime.now())
            }
            ToggleRow(
                "Suggest cooling before I leave",
                "15 minutes before you usually drive off, if the car is hot, you get a notification with a Start AC button. It never starts the AC by itself.",
                prefs.precoolSuggest,
            ) { save(prefs.copy(precoolSuggest = it)) }
            Gap(4.dp)
            Muted(
                when {
                    account?.pinHash == null -> "Needs your MG PIN (below) to send the AC command."
                    habits.isEmpty() -> "Still learning: it needs the car to leave at about the same time on ${com.anandu.windsor.domain.Departures.MIN_DAYS} days in the last four weeks."
                    else -> "You usually leave on " + habits.groupBy { it.weekend }.entries.sortedBy { it.key }.joinToString("; ") { (wk, hs) ->
                        (if (wk) "weekends at " else "weekdays at ") + hs.map { h ->
                            java.time.LocalTime.of(h.minuteOfDay / 60, h.minuteOfDay % 60).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))
                        }.let { t -> if (t.size <= 3) t.joinToString(", ") else t.take(3).joinToString(", ") + " and ${t.size - 3} more times" }
                    } + "."
                },
            )
        }

        SectionCard("Scheduled pre-cool", icon = Icons.Outlined.Schedule) {
            ToggleRow("Start the AC automatically", "Turns the AC on at the time below on the days you pick", prefs.precoolOn) {
                save(prefs.copy(precoolOn = it))
            }
            TimeRow("AC on at", prefs.precoolMinuteOfDay) { save(prefs.copy(precoolMinuteOfDay = it)) }
            Gap(4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, d ->
                    val on = prefs.precoolDays and (1 shl i) != 0
                    WChip(
                        selected = on, modifier = Modifier.weight(1f),
                        onClick = { save(prefs.copy(precoolDays = prefs.precoolDays xor (1 shl i))) },
                        label = { Text(d, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    )
                }
            }
            Gap(4.dp)
            Muted(
                if (account?.pinHash == null) "Needs your MG PIN (below) to send the AC command."
                else "Android can run it a few minutes late. You get a notification when it starts or fails.",
            )
        }

        SectionHeader("Charging and costs", "The prices behind every cost in the app")

        SectionCard("Money", icon = Icons.Outlined.CurrencyRupee) {
            ToggleRow(
                "Slab tariff at home",
                if (prefs.slabOn) "Home charging is priced slab by slab, on top of the rest of your house's units"
                else "Turn on if your bill charges more per unit as you use more (like KSEB)",
                prefs.slabOn,
            ) { on ->
                val slabs = prefs.slabs.ifBlank {
                    // A starting shape to edit; the user types the rates from their own bill.
                    com.anandu.windsor.domain.Tariff.format(
                        listOf(com.anandu.windsor.domain.Slab(100.0, prefs.homeTariff), com.anandu.windsor.domain.Slab(200.0, prefs.homeTariff), com.anandu.windsor.domain.Slab(null, prefs.homeTariff)),
                    )
                }
                save(prefs.copy(slabOn = on, slabs = slabs))
            }
            if (prefs.slabOn) {
                SlabEditor(prefs.slabs) { save(prefs.copy(slabs = it)) }
                NumberField("Rest of the house (units per month)", prefs.householdUnits, allowZero = true) { save(prefs.copy(householdUnits = it)) }
                Muted(
                    "Use the rates from your electricity bill. The house's own units fill the cheap slabs first, so the car pays the slabs above. " +
                        "If you're billed every two months, enter monthly numbers (half of each). Typical home charging now works out to ₹%.2f/unit."
                        .format(com.anandu.windsor.domain.Tariff.homeRate(prefs)),
                )
                Gap(6.dp)
            } else {
                NumberField("Home electricity (₹ per unit)", prefs.homeTariff) { save(prefs.copy(homeTariff = it)) }
            }
            NumberField("Public charger, default (₹ per unit)", prefs.publicTariff) { save(prefs.copy(publicTariff = it)) }
            NumberField("Charging loss (%)", prefs.chargingLossPct) { save(prefs.copy(chargingLossPct = it.coerceIn(0.0, 40.0))) }
            NumberField("Petrol price (₹ per litre)", prefs.petrolPrice) { save(prefs.copy(petrolPrice = it)) }
            NumberField("A petrol car's mileage (km per litre)", prefs.petrolKmpl) { save(prefs.copy(petrolKmpl = it)) }
            NumberField("Free public charging before this app (kWh)", prefs.freeKwhBeforeApp, allowZero = true) { save(prefs.copy(freeKwhBeforeApp = it.coerceAtLeast(0.0))) }
        }

        LiveChargingCard()

        SectionHeader("Trip planning", "Where routes and chargers come from")

        ChargerListCard()

        MapsKeyCard()

        SectionHeader("Keeping data fresh", "How often the app checks the car")

        SectionCard("Check the car every", icon = Icons.Outlined.Sync) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m ->
                    WChip(selected = prefs.pollMinutes == m, onClick = { save(prefs.copy(pollMinutes = m)) }, label = { Text("$m min") })
                }
            }
            Gap(6.dp)
            Muted(
                "More often gives fresher data and more accurate daily km, but each check wakes the car's modem, " +
                    "which uses a little of the 12V battery. While charging, the app also checks every 10 minutes. " +
                    "Android may delay checks when the phone is idle or in battery saver.",
            )
        }

        BackgroundChecksCard(prefs.pollMinutes)

        SectionHeader("This app", null)

        SectionCard("Home-screen widget", icon = Icons.Outlined.Widgets) {
            val context = LocalContext.current
            val manager = android.appwidget.AppWidgetManager.getInstance(context)
            val canPin = manager.isRequestPinAppWidgetSupported
            Muted(
                if (canPin) "Shows battery, range and lock state, with Lock and Refresh buttons. Tap below and your phone asks where to put it."
                else "Long-press your home screen, tap Widgets, and drag Windsor EV onto it.",
            )
            if (canPin) {
                Gap(8.dp)
                Button(shape = ButtonShape, 
                    onClick = {
                        manager.requestPinAppWidget(
                            android.content.ComponentName(context, com.anandu.windsor.widget.CarWidgetReceiver::class.java), null, null,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Add widget to home screen") }
            }
        }

        SectionCard("Your data", icon = Icons.Outlined.FileDownload) {
            Muted("Saves every reading and charging session as a CSV file you can open in Excel or Google Sheets.")
            Gap(8.dp)
            OutlinedButton(shape = ButtonShape, 
                onClick = { exportLauncher.launch("windsor-${java.time.LocalDate.now()}.csv") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Export to CSV") }
        }

        SectionHeader("Account", null)

        SectionCard("Remote control PIN", icon = Icons.Outlined.Pin) {
            Muted(if (account?.pinHash != null) "A PIN is saved." else "No PIN saved, so remote buttons are off.")
            Gap(6.dp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(4) },
                    label = { Text("4-digit MG app PIN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.weight(1f),
                )
                HGap(8.dp)
                Button(shape = ButtonShape, onClick = { vm.setPin(pin); pin = "" }, enabled = pin.length == 4 || pin.isEmpty()) {
                    Text(if (pin.isEmpty() && account?.pinHash != null) "Remove" else "Save")
                }
            }
        }

        SectionCard("MG sign-in", icon = Icons.Outlined.Person) {
            Muted("Signed in as ${account?.phone ?: "—"}\nCar VIN ${account?.vin ?: "—"}")
            Gap(8.dp)
            OutlinedButton(shape = ButtonShape, onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) { Text("Sign out", color = Palette.red) }
        }

        Muted(
            "Unofficial app, not made or supported by MG Motor. It talks to MG's servers the same way the iSMART app does, " +
                "based on the open-source mg-ismart-india-client project. MG can change their servers at any time and break it.",
        )
    }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Your MG login is removed from this phone and background checks stop. Your history stays.") },
            confirmButton = { TextButton(onClick = { vm.signOut(); confirmSignOut = false }) { Text("Sign out") } },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }
}

/** A number box that saves when the value parses; it keeps the user's half-typed text while they edit. */
@Composable
private fun NumberField(label: String, value: Double, allowZero: Boolean = false, onChange: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            text = t.filter { it.isDigit() || it == '.' }
            text.toDoubleOrNull()?.takeIf { it > 0 || (allowZero && it == 0.0) }?.let(onChange)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )
}

/**
 * Rows of "up to N units at ₹R", ending with "above that at ₹R". Saves whenever every row parses;
 * the rows keep the user's half-typed text in between.
 */
@Composable
private fun SlabEditor(saved: String, onChange: (String) -> Unit) {
    val initial = remember { com.anandu.windsor.domain.Tariff.parse(saved) }
    val rows = remember {
        androidx.compose.runtime.mutableStateListOf<Pair<String, String>>().apply {
            initial.forEach { s -> add((s.upTo?.let { fmt(it) } ?: "") to fmt(s.rate)) }
            if (initial.none { it.upTo == null }) add("" to (initial.lastOrNull()?.rate?.let { fmt(it) } ?: ""))
        }
    }
    fun commit() {
        val slabs = rows.mapIndexed { i, (upTo, rate) ->
            val r = rate.toDoubleOrNull() ?: return
            val limit = if (i == rows.lastIndex) null else (upTo.toDoubleOrNull()?.takeIf { it > 0 } ?: return)
            com.anandu.windsor.domain.Slab(limit, r)
        }
        // Limits must rise, or the slabs don't describe a bill.
        val limits = slabs.mapNotNull { it.upTo }
        if (limits.zipWithNext().any { (a, b) -> b <= a }) return
        onChange(com.anandu.windsor.domain.Tariff.format(slabs))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        rows.forEachIndexed { i, (upTo, rate) ->
            val last = i == rows.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (last) {
                    Text(if (rows.size == 1) "Every unit" else "Above that", color = Palette.muted, modifier = Modifier.weight(1f))
                } else {
                    OutlinedTextField(
                        value = upTo, onValueChange = { t -> rows[i] = t.filter(Char::isDigit) to rate; commit() },
                        label = { Text("Up to (units)") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }
                HGap(8.dp)
                OutlinedTextField(
                    value = rate, onValueChange = { t -> rows[i] = upTo to t.filter { it.isDigit() || it == '.' }; commit() },
                    label = { Text("₹ per unit") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                if (!last) {
                    TextButton(onClick = { rows.removeAt(i); commit() }, modifier = Modifier.width(56.dp)) { Text("✕", color = Palette.muted) }
                } else {
                    HGap(56.dp)
                }
            }
        }
        TextButton(onClick = {
            val prevTop = rows.dropLast(1).lastOrNull()?.first?.toDoubleOrNull() ?: 0.0
            rows.add(rows.lastIndex, fmt(prevTop + 100) to rows.last().second)
            commit()
        }) { Text("+ Add a slab") }
    }
}

private fun fmt(v: Double) = if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

/**
 * Daily km, trips and alerts depend on checks every [pollMinutes]. Battery optimisation lets the
 * phone hold them back for hours overnight, so this asks for the app to be left unrestricted.
 */
@Composable
private fun BackgroundChecksCard(pollMinutes: Int) {
    val context = LocalContext.current
    val power = context.getSystemService(android.os.PowerManager::class.java)
    var unrestricted by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        unrestricted = power.isIgnoringBatteryOptimizations(context.packageName)
        onPauseOrDispose { }
    }
    SectionCard("Background checks", icon = Icons.Outlined.BatterySaver) {
        if (unrestricted) {
            WarningRow("Unrestricted: the car is checked every $pollMinutes min, day and night.", androidx.compose.material.icons.Icons.Outlined.VerifiedUser, Tone.GREEN)
        } else {
            WarningRow("Battery optimisation is on, so the phone can delay checks for hours.", androidx.compose.material.icons.Icons.Outlined.Warning, Tone.AMBER)
            Gap(8.dp)
            Muted("When checks are missed, a drive between two far-apart readings can't be pinned to the right day, and alerts arrive late.")
            Gap(10.dp)
            Button(shape = ButtonShape, 
                onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${context.packageName}")),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Allow background checks") }
        }
        Gap(6.dp)
        OutlinedButton(shape = ButtonShape, 
            onClick = {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Open app battery settings") }
        Gap(4.dp)
        Muted("On OnePlus/Oppo phones also check: App info → Battery → Allow background activity.")
    }
}

/** The charging Live Update only shows in Live Alerts / the status-bar chip once the user allows it per app. */
@Composable
private fun LiveChargingCard() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(com.anandu.windsor.work.LiveCharge.canPromote(context)) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        allowed = com.anandu.windsor.work.LiveCharge.canPromote(context)
        onPauseOrDispose { }
    }
    SectionCard("Live charging", icon = Icons.Outlined.Bolt) {
        Muted("While the car charges, a live notification shows battery %, power and time to full, checked every 2 minutes.")
        Gap(10.dp)
        when (allowed) {
            true -> WarningRow("Live Alerts allowed: it appears at the top of your screen while charging.", Icons.Outlined.VerifiedUser, Tone.GREEN)
            false -> WarningRow("Live Alerts are off for Windsor, so it only shows in the notification shade.", Icons.Outlined.Warning, Tone.AMBER)
            null -> Muted("This Android version shows it as a normal ongoing notification.")
        }
        if (allowed == false) {
            Gap(10.dp)
            Button(shape = ButtonShape, 
                onClick = {
                    val pkg = context.packageName
                    val promo = android.content.Intent("android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS")
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
                    val plain = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, pkg)
                    runCatching { context.startActivity(promo) }.onFailure { runCatching { context.startActivity(plain) } }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Allow Live Alerts") }
            Gap(4.dp)
            Muted("Turn on \"Live notifications\" (or \"Live alerts\") for Windsor, then come back.")
        }
    }
}

/** A row showing a time of day; tapping it opens the system time picker. */
@Composable
private fun TimeRow(label: String, minuteOfDay: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    val time = java.time.LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
    Row(
        Modifier.fillMaxWidth().clickable {
            TimePickerDialog(context, { _, h, m -> onChange(h * 60 + m) }, time.hour, time.minute, false).show()
        }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Text(time.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")), color = Palette.cyan, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Muted(sub)
        }
        HGap(16.dp)
        WToggle(checked, onChange, label = title)
    }
}

/**
 * The user's own Google Maps key for trip planning: step-by-step instructions, this app's package
 * and certificate for the key restriction, and a check that calls each API once before saving.
 */
@Composable
private fun MapsKeyCard(pvm: com.anandu.windsor.plan.PlanViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val context = LocalContext.current
    val saved by pvm.mapsKey.collectAsState()
    val result by pvm.keyCheck.collectAsState()
    val checking by pvm.checking.collectAsState()
    var key by remember { mutableStateOf("") }
    var showGuide by remember { mutableStateOf(false) }
    val sha1 = remember { com.anandu.windsor.plan.GoogleMaps.pretty(com.anandu.windsor.plan.GoogleMaps.certSha1(context)) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    SectionCard("Google Maps key (optional)", icon = Icons.Outlined.Key) {
        if (saved != null) {
            WarningRow("Key saved: …${saved!!.takeLast(4)}. The Plan tab is ready.", Icons.Outlined.VerifiedUser, Tone.GREEN)
            Gap(8.dp)
            OutlinedButton(shape = ButtonShape, onClick = { pvm.removeKey() }, modifier = Modifier.fillMaxWidth()) { Text("Remove key") }
        } else {
            Muted("Optional. Trip planning works without it on free OpenStreetMap data; a Google key adds live traffic and Google's charger list. Google may ask for a prepayment to turn billing on.")
            Gap(8.dp)
            OutlinedTextField(
                value = key, onValueChange = { key = it.trim() },
                label = { Text("Paste your key (starts with AIza)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Gap(8.dp)
            Button(shape = ButtonShape, onClick = { pvm.checkAndSaveKey(key) }, enabled = key.length > 20 && !checking, modifier = Modifier.fillMaxWidth()) {
                Text(if (checking) "Checking with Google…" else "Check key")
            }
        }
        result?.takeIf { saved == null }?.let { Gap(8.dp); WarningRow(it, Icons.Outlined.Warning, Tone.AMBER) }
        Gap(8.dp)
        TextButton(onClick = { showGuide = !showGuide }) { Text(if (showGuide) "Hide the steps" else "How do I make a key?") }
        if (showGuide) {
            val steps = listOf(
                "On a computer, open console.cloud.google.com and sign in with your Google account.",
                "Top bar → project picker → New project → name it windsor → Create. Make sure it's selected.",
                "Menu (☰) → Billing → link a billing account (Google asks for a card even though normal use stays inside the free amount).",
                "Menu → APIs & Services → Library. Search for each of these and press Enable: Routes API, Places API (New), Elevation API.",
                "APIs & Services → Credentials → Create credentials → API key. Copy the key.",
                "Click the key to edit it. API restrictions → Restrict key → tick only Routes API, Places API (New) and Elevation API.",
                "Application restrictions → Android apps → Add. Package name: com.anandu.windsor. SHA-1: the one below (tap to copy). Save.",
                "Recommended: for each of the three APIs → Quotas → lower \"requests per day\" to about 300. That caps the cost if the key ever leaks.",
                "Send the key to this phone (e.g. email it to yourself), paste it above and tap Check key.",
            )
            steps.forEachIndexed { i, s -> Text("${i + 1}. $s", color = Palette.text, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp)) }
            Gap(6.dp)
            Row(
                Modifier.fillMaxWidth().clickable { clipboard.setText(androidx.compose.ui.text.AnnotatedString(sha1)) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("This app's SHA-1", color = Palette.muted, fontSize = 12.sp)
                    Text(sha1, color = Palette.cyan, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Text("Copy", color = Palette.cyan, fontWeight = FontWeight.SemiBold)
            }
            Muted("Package: com.anandu.windsor")
        }
    }
}

/** Free Open Charge Map key: the trip planner's best source of chargers when not using Google. */
@Composable
private fun ChargerListCard(pvm: com.anandu.windsor.plan.PlanViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val saved by pvm.ocmKey.collectAsState()
    val result by pvm.ocmCheck.collectAsState()
    var key by remember { mutableStateOf("") }
    var showGuide by remember { mutableStateOf(false) }
    SectionCard("Charger list for trips (free)", icon = Icons.Outlined.EvStation) {
        if (saved != null) {
            WarningRow("Open Charge Map key saved. Trip plans use its chargers as well as OpenStreetMap's.", Icons.Outlined.VerifiedUser, Tone.GREEN)
            Gap(8.dp)
            OutlinedButton(shape = ButtonShape, onClick = { pvm.removeOcmKey() }, modifier = Modifier.fillMaxWidth()) { Text("Remove key") }
        } else {
            Muted("OpenStreetMap lists only a few fast chargers in India. A free Open Charge Map key (email sign-up, no card) adds many more.")
            Gap(8.dp)
            OutlinedTextField(
                value = key, onValueChange = { key = it.trim() },
                label = { Text("Paste your Open Charge Map key") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Gap(8.dp)
            Button(shape = ButtonShape, onClick = { pvm.checkAndSaveOcmKey(key) }, enabled = key.length >= 20 && result != "Checking…", modifier = Modifier.fillMaxWidth()) {
                Text(if (result == "Checking…") "Checking…" else "Save key")
            }
            result?.takeIf { it != "Checking…" }?.let { Gap(8.dp); WarningRow(it, Icons.Outlined.Warning, Tone.AMBER) }
            Gap(4.dp)
            TextButton(onClick = { showGuide = !showGuide }) { Text(if (showGuide) "Hide the steps" else "How do I get one?") }
            if (showGuide) {
                listOf(
                    "Open openchargemap.org in your browser and tap Sign In (top right) → Register.",
                    "Sign up with your email (or Google). No card is needed.",
                    "Once signed in, open My Profile → My Apps / API Keys → Register an application. Any name, e.g. Windsor.",
                    "Copy the API key it shows, paste it above and tap Save key.",
                ).forEachIndexed { i, s -> Text("${i + 1}. $s", color = Palette.text, fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp)) }
            }
        }
    }
}
