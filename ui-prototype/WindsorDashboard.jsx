import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowUpFromLine, BatteryCharging, CarFront, Check, ChevronRight, CircleUser, Clock, DoorOpen, Fan,
  Gauge, Lightbulb, LoaderCircle, Lock, LockOpen, MapPin, Navigation, Plug, PlugZap, RefreshCw,
  ShieldCheck, SlidersHorizontal, Snowflake, Thermometer, TriangleAlert, Wifi, WifiOff, X, Zap,
} from "lucide-react";

/* =============================================================================================
 * Windsor EV companion dashboard (prototype)
 *
 * Everything the UI needs from the car comes through `carApi` below. Today it returns mock data
 * after a fake network delay; swap each function body for a call to your iSMART backend and the
 * screen keeps working. Numbers in BASE_STATUS are the real first reading from this car
 * (4 Nov 2026): 90%, 383 km, 19,161 km, tyres 35.8/35.4/36.6/35.4 psi, 12V 12.7 V.
 * ============================================================================================= */

const PACK_USABLE_KWH = 51.8; // measured: 46.6 kWh in the pack at 90%

const BASE_STATUS = {
  soc: 90,
  rangeKm: 383,
  odometerKm: 19161.4,
  locked: true,
  climateOn: false,
  climateTargetC: 22,
  cabinTempC: 29,
  outsideTempC: 33,
  auxVoltage: 12.7,
  tyres: { fl: 35.8, fr: 35.4, rl: 36.6, rr: 35.4 },
  open: [], // e.g. ["Driver door", "Boot"]
  charging: { pluggedIn: false, active: false, powerKw: 0, type: null, minutesToFull: null, addedKwh: 0 },
  location: { lat: 10.04312, lon: 76.34911, label: "Last parked spot" },
  updatedAt: Date.now(),
};

/** Mock scenarios so every state of the UI can be seen without the car. */
const SCENARIOS = {
  parked: { label: "Parked", patch: {} },
  acCharging: {
    label: "AC charging",
    patch: { soc: 64, rangeKm: 272, charging: { pluggedIn: true, active: true, powerKw: 7.4, type: "AC", minutesToFull: 214, addedKwh: 9.6 } },
  },
  dcFast: {
    label: "DC fast",
    patch: { soc: 41, rangeKm: 174, charging: { pluggedIn: true, active: true, powerKw: 48.2, type: "DC", minutesToFull: 38, addedKwh: 12.1 } },
  },
  pluggedFull: {
    label: "Plugged, full",
    patch: { soc: 100, rangeKm: 425, charging: { pluggedIn: true, active: false, powerKw: 0, type: "AC", minutesToFull: null, addedKwh: 31.4 } },
  },
  doorOpen: { label: "Door open", patch: { locked: false, open: ["Driver door", "Boot"] } },
  lowTyre: { label: "Low tyre", patch: { tyres: { fl: 35.8, fr: 35.4, rl: 27.2, rr: 35.4 }, auxVoltage: 11.6 } },
  lowBattery: { label: "Low battery", patch: { soc: 14, rangeKm: 58 } },
};

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

/* ---------------------------------------------------------------------------------------------
 * API stub. Each function mirrors one call the Android app makes through MgClient.
 * Replace the bodies with fetch() calls to your backend; keep the return shapes.
 * ------------------------------------------------------------------------------------------- */
function createCarApi(getMock, setMock, { failNext }) {
  const maybeFail = () => {
    if (failNext.current) {
      failNext.current = false;
      throw new Error("The car did not answer in time. It may be asleep or out of network.");
    }
  };
  return {
    /** GET /status?includeCharge=true → status object shaped like BASE_STATUS */
    async fetchStatus() {
      await sleep(1400);
      maybeFail();
      return { ...getMock(), updatedAt: Date.now() };
    },
    /** POST /commands/lock  { lock: boolean }  (needs the 4-digit PIN server-side) */
    async setLock(lock) {
      await sleep(1800);
      maybeFail();
      setMock((s) => ({ ...s, locked: lock }));
    },
    /** POST /commands/climate  { on: boolean, targetC: number } */
    async setClimate(on, targetC) {
      await sleep(2000);
      maybeFail();
      setMock((s) => ({ ...s, climateOn: on, climateTargetC: targetC }));
    },
    /** POST /commands/tailgate */
    async openTailgate() {
      await sleep(1800);
      maybeFail();
      setMock((s) => ({ ...s, open: Array.from(new Set([...s.open, "Boot"])) }));
    },
    /** POST /commands/find  (flash lights + horn) */
    async findCar() {
      await sleep(1500);
      maybeFail();
    },
  };
}

/* ------------------------------------------------------------------------------- helpers */

const fmtKm = (v) => `${Math.round(v).toLocaleString("en-IN")} km`;
const fmtDuration = (m) => (m >= 60 ? `${Math.floor(m / 60)} h ${m % 60} min` : `${m} min`);
const ago = (t, now) => {
  const s = Math.max(0, Math.round((now - t) / 1000));
  if (s < 45) return "just now";
  const m = Math.round(s / 60);
  return m < 60 ? `${m} min ago` : `${Math.floor(m / 60)} h ago`;
};
const TYRE_LOW = 30;
const TYRE_HIGH = 42;

function socTone(soc, charging) {
  if (charging) return { from: "#06B6D4", to: "#10B981", text: "text-emerald-400" };
  if (soc < 20) return { from: "#F43F5E", to: "#FB923C", text: "text-rose-400" };
  if (soc < 40) return { from: "#F59E0B", to: "#FACC15", text: "text-amber-400" };
  return { from: "#06B6D4", to: "#10B981", text: "text-cyan-300" };
}

/* ------------------------------------------------------------------------------- pieces */

function Card({ className = "", children }) {
  return (
    <section
      className={`rounded-3xl border border-white/[0.07] bg-gradient-to-b from-white/[0.05] to-white/[0.02] p-5 shadow-[0_1px_0_0_rgba(255,255,255,0.04)_inset,0_20px_40px_-24px_rgba(0,0,0,0.8)] backdrop-blur-xl ${className}`}
    >
      {children}
    </section>
  );
}

function SectionTitle({ icon: Icon, children, right }) {
  return (
    <div className="mb-4 flex items-center justify-between">
      <h2 className="flex items-center gap-2 text-[13px] font-semibold uppercase tracking-[0.14em] text-slate-400">
        {Icon && <Icon className="h-4 w-4 text-slate-500" aria-hidden="true" />}
        {children}
      </h2>
      {right}
    </div>
  );
}

function SocRing({ soc, charging, size = 232 }) {
  const stroke = 16;
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  const arc = 0.78; // ring opens at the bottom like a gauge
  const tone = socTone(soc, charging);
  const filled = c * arc * Math.min(1, Math.max(0, soc / 100));
  const id = "socGradient";
  return (
    <div className="relative" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-[230deg]" aria-hidden="true">
        <defs>
          <linearGradient id={id} x1="0" y1="0" x2="1" y2="1">
            <stop offset="0%" stopColor={tone.from} />
            <stop offset="100%" stopColor={tone.to} />
          </linearGradient>
        </defs>
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="rgba(148,163,184,0.12)" strokeWidth={stroke}
          strokeDasharray={`${c * arc} ${c}`} strokeLinecap="round" />
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke={`url(#${id})`} strokeWidth={stroke}
          strokeDasharray={`${filled} ${c}`} strokeLinecap="round"
          className="transition-[stroke-dasharray] duration-700 ease-out" />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center">
        {charging && <Zap className="mb-1 h-5 w-5 animate-pulse text-emerald-400" aria-hidden="true" />}
        <div className="font-display text-6xl font-semibold tabular-nums tracking-tight text-white">
          {Math.round(soc)}<span className="text-3xl text-slate-400">%</span>
        </div>
        <div className="mt-1 text-sm text-slate-400">State of charge</div>
      </div>
    </div>
  );
}

function StatusChip({ tone = "slate", icon: Icon, children }) {
  const tones = {
    slate: "border-white/10 bg-white/[0.04] text-slate-300",
    cyan: "border-cyan-400/25 bg-cyan-400/10 text-cyan-300",
    green: "border-emerald-400/25 bg-emerald-400/10 text-emerald-300",
    amber: "border-amber-400/25 bg-amber-400/10 text-amber-300",
    rose: "border-rose-400/25 bg-rose-400/10 text-rose-300",
  };
  return (
    <span className={`inline-flex items-center gap-1.5 rounded-full border px-3 py-1 text-xs font-medium ${tones[tone]}`}>
      {Icon && <Icon className="h-3.5 w-3.5" aria-hidden="true" />}
      {children}
    </span>
  );
}

function ConnectionPill({ state }) {
  const map = {
    connected: { label: "Connected", dot: "bg-emerald-400", ring: "bg-emerald-400", text: "text-emerald-300", Icon: Wifi },
    syncing: { label: "Syncing", dot: "bg-cyan-400", ring: "bg-cyan-400", text: "text-cyan-300", Icon: RefreshCw },
    offline: { label: "Car offline", dot: "bg-rose-400", ring: "bg-rose-400", text: "text-rose-300", Icon: WifiOff },
  }[state];
  return (
    <span className={`inline-flex items-center gap-2 rounded-full border border-white/10 bg-white/[0.04] px-3 py-1.5 text-xs font-medium ${map.text}`}>
      <span className="relative flex h-2 w-2">
        {state !== "offline" && <span className={`absolute inline-flex h-full w-full animate-ping rounded-full opacity-60 ${map.ring}`} />}
        <span className={`relative inline-flex h-2 w-2 rounded-full ${map.dot}`} />
      </span>
      {map.label}
    </span>
  );
}

/** One remote-control tile. `pending` shows a spinner; `active` lights it up. */
function ControlTile({ icon: Icon, label, sub, active, pending, disabled, onClick, children, accent = "cyan" }) {
  const glow = accent === "green" ? "from-emerald-400/20 border-emerald-400/30" : "from-cyan-400/20 border-cyan-400/30";
  return (
    <div
      className={`group relative flex flex-col rounded-2xl border p-4 transition-all duration-200 ${
        active ? `bg-gradient-to-br ${glow} to-transparent` : "border-white/[0.07] bg-white/[0.03] hover:border-white/15 hover:bg-white/[0.05]"
      }`}
    >
      <button
        type="button"
        onClick={onClick}
        disabled={disabled || pending}
        className="flex flex-1 flex-col items-start gap-3 rounded-xl text-left outline-none focus-visible:ring-2 focus-visible:ring-cyan-400/70 disabled:cursor-not-allowed disabled:opacity-50"
      >
        <span
          className={`grid h-11 w-11 place-items-center rounded-xl transition-colors ${
            active ? (accent === "green" ? "bg-emerald-400 text-slate-950" : "bg-cyan-400 text-slate-950") : "bg-white/[0.06] text-slate-200 group-hover:bg-white/10"
          }`}
        >
          {pending ? <LoaderCircle className="h-5 w-5 animate-spin" aria-hidden="true" /> : <Icon className="h-5 w-5" aria-hidden="true" />}
        </span>
        <span>
          <span className="block text-[15px] font-semibold text-white">{label}</span>
          <span className="block text-xs text-slate-400">{pending ? "Sending to car…" : sub}</span>
        </span>
      </button>
      {children}
    </div>
  );
}

function ConfirmBar({ text, confirmLabel, onConfirm, onCancel }) {
  return (
    <div className="mt-3 flex items-center gap-2 rounded-xl border border-amber-400/25 bg-amber-400/10 p-2 text-xs text-amber-200">
      <span className="flex-1 pl-1">{text}</span>
      <button type="button" onClick={onCancel} className="rounded-lg px-2 py-1 text-slate-300 hover:bg-white/10">Cancel</button>
      <button type="button" onClick={onConfirm} className="rounded-lg bg-amber-400 px-2.5 py-1 font-semibold text-slate-950 hover:bg-amber-300">
        {confirmLabel}
      </button>
    </div>
  );
}

function Tyre({ label, psi, position }) {
  const low = psi < TYRE_LOW;
  const high = psi > TYRE_HIGH;
  const tone = low ? "border-rose-400/40 bg-rose-500/10 text-rose-300" : high ? "border-amber-400/40 bg-amber-400/10 text-amber-300" : "border-white/10 bg-white/[0.04] text-white";
  return (
    <div className={`flex flex-col ${position === "left" ? "items-end text-right" : "items-start text-left"}`}>
      <div className={`rounded-2xl border px-3 py-2 ${tone}`}>
        <div className="font-display text-2xl font-semibold tabular-nums leading-none">{psi.toFixed(1)}</div>
        <div className="mt-1 text-[11px] uppercase tracking-wider text-slate-400">psi</div>
      </div>
      <div className={`mt-1.5 text-xs ${low ? "text-rose-300" : "text-slate-400"}`}>{low ? `${label} · low` : label}</div>
    </div>
  );
}

/** Top-down Windsor outline for the TPMS layout. Tyres light up red when low. */
function CarTopView({ tyres, open }) {
  const tyreFill = (p) => (p < TYRE_LOW ? "#F43F5E" : "#334155");
  const isOpen = (name) => open.includes(name);
  return (
    <svg viewBox="0 0 120 220" className="h-56 w-28" role="img" aria-label="Car seen from above">
      <defs>
        <linearGradient id="body" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="#1E293B" />
          <stop offset="100%" stopColor="#0F172A" />
        </linearGradient>
      </defs>
      {/* tyres */}
      <rect x="6" y="38" width="14" height="34" rx="5" fill={tyreFill(tyres.fl)} />
      <rect x="100" y="38" width="14" height="34" rx="5" fill={tyreFill(tyres.fr)} />
      <rect x="6" y="150" width="14" height="34" rx="5" fill={tyreFill(tyres.rl)} />
      <rect x="100" y="150" width="14" height="34" rx="5" fill={tyreFill(tyres.rr)} />
      {/* body: the Windsor's short bonnet and tall cabin */}
      <rect x="16" y="10" width="88" height="200" rx="30" fill="url(#body)" stroke="rgba(148,163,184,0.35)" strokeWidth="1.5" />
      <path d="M28 48 Q60 36 92 48 L88 78 Q60 72 32 78 Z" fill="rgba(6,182,212,0.18)" stroke="rgba(6,182,212,0.45)" strokeWidth="1" />
      <rect x="30" y="84" width="60" height="78" rx="12" fill="rgba(148,163,184,0.08)" stroke="rgba(148,163,184,0.18)" />
      <path d="M32 168 Q60 174 88 168 L90 190 Q60 198 30 190 Z" fill="rgba(6,182,212,0.12)" stroke="rgba(6,182,212,0.35)" strokeWidth="1" />
      {/* open doors / boot glow amber */}
      {isOpen("Driver door") && <rect x="14" y="86" width="4" height="34" rx="2" fill="#F59E0B" />}
      {isOpen("Passenger door") && <rect x="102" y="86" width="4" height="34" rx="2" fill="#F59E0B" />}
      {isOpen("Boot") && <rect x="36" y="206" width="48" height="4" rx="2" fill="#F59E0B" />}
      {isOpen("Bonnet") && <rect x="36" y="10" width="48" height="4" rx="2" fill="#F59E0B" />}
      {/* headlight strip */}
      <rect x="30" y="16" width="60" height="3" rx="1.5" fill="rgba(6,182,212,0.7)" />
    </svg>
  );
}

function AuxBattery({ volts }) {
  // 11.5–13.0 V mapped onto the bar; 12.2–12.8 V is healthy at rest.
  const pct = Math.min(100, Math.max(0, ((volts - 11.5) / 1.5) * 100));
  const state = volts < 11.8 ? { t: "Weak", c: "bg-rose-400", txt: "text-rose-300" }
    : volts < 12.2 ? { t: "Low", c: "bg-amber-400", txt: "text-amber-300" }
    : { t: "Healthy", c: "bg-emerald-400", txt: "text-emerald-300" };
  return (
    <div>
      <div className="flex items-baseline justify-between">
        <span className="font-display text-2xl font-semibold tabular-nums text-white">{volts.toFixed(1)} V</span>
        <span className={`text-xs font-medium ${state.txt}`}>{state.t}</span>
      </div>
      <div className="mt-3 h-2 overflow-hidden rounded-full bg-white/[0.06]">
        <div className={`h-full rounded-full ${state.c} transition-all duration-500`} style={{ width: `${pct}%` }} />
      </div>
      <div className="mt-1.5 flex justify-between text-[11px] text-slate-500 tabular-nums">
        <span>11.5</span><span>12.2</span><span>13.0</span>
      </div>
    </div>
  );
}

function Toast({ toast, onClose }) {
  if (!toast) return null;
  const err = toast.kind === "error";
  return (
    <div role="status" className="fixed inset-x-0 bottom-5 z-50 flex justify-center px-4">
      <div className={`flex max-w-md items-start gap-3 rounded-2xl border px-4 py-3 text-sm shadow-2xl backdrop-blur-xl ${
        err ? "border-rose-400/30 bg-rose-950/80 text-rose-100" : "border-emerald-400/25 bg-slate-900/90 text-slate-100"}`}>
        {err ? <TriangleAlert className="mt-0.5 h-4 w-4 shrink-0 text-rose-300" aria-hidden="true" /> : <Check className="mt-0.5 h-4 w-4 shrink-0 text-emerald-400" aria-hidden="true" />}
        <span className="flex-1">{toast.text}</span>
        <button type="button" onClick={onClose} aria-label="Dismiss" className="text-slate-400 hover:text-white"><X className="h-4 w-4" /></button>
      </div>
    </div>
  );
}

/* ------------------------------------------------------------------------------- main */

export default function WindsorDashboard() {
  // `mock` is what the fake car holds; `status` is what the app last fetched from it.
  const [mock, setMock] = useState(BASE_STATUS);
  const mockRef = useRef(mock);
  mockRef.current = mock;
  const failNext = useRef(false);
  const api = useMemo(() => createCarApi(() => mockRef.current, setMock, { failNext }), []);

  const [status, setStatus] = useState(BASE_STATUS);
  const [connection, setConnection] = useState("connected"); // connected | syncing | offline
  const [pending, setPending] = useState({}); // { lock: true, climate: true, ... }
  const [confirm, setConfirm] = useState(null); // "unlock" | "tailgate"
  const [climateOpen, setClimateOpen] = useState(false);
  const [targetC, setTargetC] = useState(BASE_STATUS.climateTargetC);
  const [flash, setFlash] = useState(false);
  const [toast, setToast] = useState(null);
  const [scenario, setScenario] = useState("parked");
  const [carOffline, setCarOffline] = useState(false);
  const [demoOpen, setDemoOpen] = useState(true);
  const [now, setNow] = useState(Date.now());

  useEffect(() => {
    const t = setInterval(() => setNow(Date.now()), 20_000);
    return () => clearInterval(t);
  }, []);
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), 4200);
    return () => clearTimeout(t);
  }, [toast]);

  const refresh = useCallback(async () => {
    setConnection("syncing");
    try {
      if (carOffline) failNext.current = true;
      const s = await api.fetchStatus();
      setStatus(s);
      setConnection("connected");
    } catch (e) {
      setConnection("offline");
      setToast({ kind: "error", text: e.message });
    }
  }, [api, carOffline]);

  /** Wraps every command: spinner on its tile, toast on the outcome, fresh status afterwards. */
  const run = useCallback(async (key, doneText, fn) => {
    setPending((p) => ({ ...p, [key]: true }));
    try {
      if (carOffline) failNext.current = true;
      await fn();
      setToast({ kind: "ok", text: doneText });
      const s = await api.fetchStatus();
      setStatus(s);
      setConnection("connected");
    } catch (e) {
      setToast({ kind: "error", text: e.message });
      setConnection("offline");
    } finally {
      setPending((p) => ({ ...p, [key]: false }));
    }
  }, [api, carOffline]);

  const applyScenario = (key) => {
    setScenario(key);
    const next = { ...BASE_STATUS, ...SCENARIOS[key].patch, updatedAt: Date.now() };
    setMock(next);
    setStatus(next);
  };

  const s = status;
  const ch = s.charging;
  const energyKwh = (s.soc / 100) * PACK_USABLE_KWH;
  const lowTyres = Object.entries(s.tyres).filter(([, p]) => p < TYRE_LOW);
  const warnings = [
    ...s.open.map((o) => ({ tone: "amber", icon: DoorOpen, text: `${o} open` })),
    ...(!s.locked && s.open.length === 0 ? [{ tone: "amber", icon: LockOpen, text: "Car is unlocked" }] : []),
    ...lowTyres.map(([k, p]) => ({ tone: "rose", icon: Gauge, text: `${{ fl: "Front left", fr: "Front right", rl: "Rear left", rr: "Rear right" }[k]} tyre at ${p.toFixed(1)} psi` })),
    ...(s.auxVoltage < 11.8 ? [{ tone: "rose", icon: BatteryCharging, text: `12V battery weak (${s.auxVoltage.toFixed(1)} V)` }] : []),
    ...(s.soc < 20 && !ch.active ? [{ tone: "rose", icon: TriangleAlert, text: `Battery low: ${fmtKm(s.rangeKm)} left` }] : []),
  ];

  let stateLine;
  if (ch.active) {
    stateLine = (
      <>
        <StatusChip tone="green" icon={PlugZap}>Charging</StatusChip>
        <StatusChip tone="cyan" icon={Zap}>{ch.powerKw.toFixed(1)} kW {ch.type}</StatusChip>
        {ch.minutesToFull != null && <StatusChip icon={Clock}>Full in {fmtDuration(ch.minutesToFull)}</StatusChip>}
      </>
    );
  } else if (ch.pluggedIn) {
    stateLine = (
      <>
        <StatusChip icon={CarFront}>Parked</StatusChip>
        <StatusChip tone="cyan" icon={Plug}>Plugged in</StatusChip>
        <StatusChip tone="green" icon={Check}>{s.soc >= 100 ? "Charge complete" : "Not charging"}</StatusChip>
      </>
    );
  } else {
    stateLine = (
      <>
        <StatusChip icon={CarFront}>Parked</StatusChip>
        <StatusChip tone={s.soc < 20 ? "rose" : "green"} icon={s.soc < 20 ? TriangleAlert : ShieldCheck}>
          {s.soc < 20 ? "Charge soon" : "Ready to drive"}
        </StatusChip>
      </>
    );
  }

  return (
    <div className="min-h-full bg-[#0B0F19] font-body text-slate-100 antialiased">
      {/* soft cyan glow behind the hero */}
      <div aria-hidden="true" className="pointer-events-none fixed inset-x-0 top-0 h-[520px] bg-[radial-gradient(60%_60%_at_50%_0%,rgba(6,182,212,0.16),transparent_70%)]" />

      <div className="relative mx-auto flex max-w-6xl flex-col gap-5 px-4 pb-28 pt-5 sm:px-6 lg:pt-8">
        {/* ---------------------------------------------------------------- header */}
        <header className="flex items-center gap-3">
          <div className="grid h-11 w-11 place-items-center rounded-2xl border border-cyan-400/25 bg-cyan-400/10">
            <CarFront className="h-5 w-5 text-cyan-300" aria-hidden="true" />
          </div>
          <div className="min-w-0 flex-1">
            <h1 className="font-display text-xl font-semibold tracking-tight text-white sm:text-2xl">Windsor EV</h1>
            <p className="truncate text-xs text-slate-400">Caledon Blue · Updated {ago(s.updatedAt, now)}</p>
          </div>
          <div className="hidden sm:block"><ConnectionPill state={connection} /></div>
          <button
            type="button" onClick={refresh} disabled={connection === "syncing"} aria-label="Refresh from car"
            className="grid h-11 w-11 place-items-center rounded-2xl border border-white/10 bg-white/[0.04] text-slate-200 outline-none transition hover:bg-white/10 focus-visible:ring-2 focus-visible:ring-cyan-400/70 disabled:opacity-60"
          >
            <RefreshCw className={`h-5 w-5 ${connection === "syncing" ? "animate-spin" : ""}`} />
          </button>
          <button type="button" aria-label="Profile and settings"
            className="grid h-11 w-11 place-items-center rounded-2xl border border-white/10 bg-white/[0.04] text-slate-200 outline-none transition hover:bg-white/10 focus-visible:ring-2 focus-visible:ring-cyan-400/70">
            <CircleUser className="h-5 w-5" />
          </button>
        </header>
        <div className="sm:hidden"><ConnectionPill state={connection} /></div>

        <div className="grid gap-5 lg:grid-cols-[1.15fr_1fr]">
          {/* ---------------------------------------------------------------- hero */}
          <Card className="relative overflow-hidden">
            <div className="flex flex-col items-center gap-6 sm:flex-row sm:items-center sm:gap-8">
              <SocRing soc={s.soc} charging={ch.active} />
              <div className="flex w-full flex-1 flex-col gap-5">
                <div>
                  <div className="text-sm text-slate-400">Estimated range</div>
                  <div className="font-display text-5xl font-semibold tabular-nums tracking-tight text-white">
                    {Math.round(s.rangeKm)}<span className="ml-1.5 text-2xl font-medium text-slate-400">km</span>
                  </div>
                </div>
                <div className="flex flex-wrap gap-2">{stateLine}</div>
                <dl className="grid grid-cols-3 gap-3 border-t border-white/[0.07] pt-4 text-sm">
                  <div>
                    <dt className="text-xs text-slate-500">In battery</dt>
                    <dd className="font-semibold tabular-nums text-white">{energyKwh.toFixed(1)} kWh</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-slate-500">{ch.pluggedIn ? "Added" : "Cabin"}</dt>
                    <dd className="font-semibold tabular-nums text-white">{ch.pluggedIn ? `${ch.addedKwh.toFixed(1)} kWh` : `${s.cabinTempC}°C`}</dd>
                  </div>
                  <div>
                    <dt className="text-xs text-slate-500">Outside</dt>
                    <dd className="font-semibold tabular-nums text-white">{s.outsideTempC}°C</dd>
                  </div>
                </dl>
              </div>
            </div>
            {ch.active && (
              <div className="mt-5 h-1 overflow-hidden rounded-full bg-white/[0.06]" aria-hidden="true">
                <div className="h-full w-1/3 animate-[charge_1.8s_ease-in-out_infinite] rounded-full bg-gradient-to-r from-cyan-400 to-emerald-400" />
              </div>
            )}
          </Card>

          {/* ---------------------------------------------------------------- remote */}
          <Card>
            <SectionTitle icon={Navigation} right={<span className="text-xs text-slate-500">10–30 s via MG</span>}>Remote</SectionTitle>
            <div className="grid grid-cols-2 gap-3">
              <ControlTile
                icon={s.locked ? Lock : LockOpen}
                label={s.locked ? "Locked" : "Unlocked"}
                sub={s.locked ? "Tap to unlock" : "Tap to lock"}
                active={s.locked}
                accent="green"
                pending={pending.lock}
                onClick={() => (s.locked ? setConfirm("unlock") : run("lock", "Doors locked", () => api.setLock(true)))}
              >
                {confirm === "unlock" && (
                  <ConfirmBar text="Unlock remotely?" confirmLabel="Unlock" onCancel={() => setConfirm(null)}
                    onConfirm={() => { setConfirm(null); run("lock", "Doors unlocked", () => api.setLock(false)); }} />
                )}
              </ControlTile>

              <ControlTile
                icon={s.climateOn ? Fan : Snowflake}
                label={s.climateOn ? "Cooling" : "Pre-cool"}
                sub={s.climateOn ? `Set to ${s.climateTargetC}°C · tap to stop` : `Cabin ${s.cabinTempC}°C`}
                active={s.climateOn}
                pending={pending.climate}
                onClick={() => (s.climateOn ? run("climate", "AC switched off", () => api.setClimate(false, targetC)) : setClimateOpen((o) => !o))}
              >
                {climateOpen && !s.climateOn && (
                  <div className="mt-3 rounded-xl border border-white/10 bg-black/20 p-3">
                    <label htmlFor="ac-temp" className="flex items-center justify-between text-xs text-slate-400">
                      <span className="flex items-center gap-1"><Thermometer className="h-3.5 w-3.5" /> Target</span>
                      <span className="font-display text-base font-semibold tabular-nums text-cyan-300">{targetC}°C</span>
                    </label>
                    <input id="ac-temp" type="range" min="16" max="30" step="1" value={targetC}
                      onChange={(e) => setTargetC(Number(e.target.value))}
                      className="mt-2 w-full accent-cyan-400" />
                    <button type="button"
                      onClick={() => { setClimateOpen(false); run("climate", `AC on, cooling to ${targetC}°C`, () => api.setClimate(true, targetC)); }}
                      className="mt-2 w-full rounded-lg bg-cyan-400 py-1.5 text-xs font-semibold text-slate-950 hover:bg-cyan-300">
                      Start pre-cooling
                    </button>
                  </div>
                )}
              </ControlTile>

              <ControlTile
                icon={ArrowUpFromLine}
                label="Tailgate"
                sub={s.open.includes("Boot") ? "Boot is open" : "Open the boot"}
                active={s.open.includes("Boot")}
                pending={pending.tailgate}
                onClick={() => setConfirm("tailgate")}
              >
                {confirm === "tailgate" && (
                  <ConfirmBar text="Open the boot?" confirmLabel="Open" onCancel={() => setConfirm(null)}
                    onConfirm={() => { setConfirm(null); run("tailgate", "Tailgate opened", () => api.openTailgate()); }} />
                )}
              </ControlTile>

              <ControlTile
                icon={Lightbulb}
                label="Find car"
                sub="Flash lights & horn"
                active={flash}
                pending={pending.find}
                onClick={() => run("find", "Lights flashing", async () => {
                  await api.findCar();
                  setFlash(true);
                  setTimeout(() => setFlash(false), 3000);
                })}
              />
            </div>
          </Card>
        </div>

        {/* -------------------------------------------------------------------- telemetry */}
        <div className="grid gap-5 lg:grid-cols-[1.15fr_1fr]">
          <Card>
            <SectionTitle icon={Gauge} right={lowTyres.length ? <StatusChip tone="rose" icon={TriangleAlert}>Check tyres</StatusChip> : <StatusChip tone="green" icon={Check}>All normal</StatusChip>}>
              Tyre pressure
            </SectionTitle>
            <div className="grid grid-cols-[1fr_auto_1fr] items-center gap-4">
              <div className="flex flex-col gap-16">
                <Tyre label="Front left" psi={s.tyres.fl} position="left" />
                <Tyre label="Rear left" psi={s.tyres.rl} position="left" />
              </div>
              <CarTopView tyres={s.tyres} open={s.open} />
              <div className="flex flex-col gap-16">
                <Tyre label="Front right" psi={s.tyres.fr} position="right" />
                <Tyre label="Rear right" psi={s.tyres.rr} position="right" />
              </div>
            </div>
            <p className="mt-4 text-center text-xs text-slate-500">Recommended 35–36 psi cold · alert below {TYRE_LOW} psi</p>
          </Card>

          <div className="flex flex-col gap-5">
            <Card>
              <SectionTitle icon={ShieldCheck}>Diagnostics</SectionTitle>
              {warnings.length === 0 ? (
                <div className="flex items-center gap-3 rounded-2xl border border-emerald-400/20 bg-emerald-400/[0.07] p-3 text-sm text-emerald-200">
                  <ShieldCheck className="h-5 w-5 text-emerald-400" aria-hidden="true" />
                  Locked, all doors, windows and boot closed
                </div>
              ) : (
                <ul className="flex flex-col gap-2">
                  {warnings.map((w, i) => (
                    <li key={i} className={`flex items-center gap-3 rounded-2xl border p-3 text-sm ${
                      w.tone === "rose" ? "border-rose-400/25 bg-rose-500/10 text-rose-200" : "border-amber-400/25 bg-amber-400/10 text-amber-200"}`}>
                      <w.icon className="h-5 w-5 shrink-0" aria-hidden="true" />
                      {w.text}
                    </li>
                  ))}
                </ul>
              )}
              <dl className="mt-4 grid grid-cols-2 gap-3">
                <div className="rounded-2xl border border-white/[0.07] bg-white/[0.03] p-3">
                  <dt className="text-xs text-slate-500">Odometer</dt>
                  <dd className="font-display text-xl font-semibold tabular-nums text-white">{fmtKm(s.odometerKm)}</dd>
                </div>
                <div className="rounded-2xl border border-white/[0.07] bg-white/[0.03] p-3">
                  <dt className="text-xs text-slate-500">Battery pack</dt>
                  <dd className="font-display text-xl font-semibold tabular-nums text-white">{PACK_USABLE_KWH} kWh</dd>
                </div>
              </dl>
            </Card>

            <Card>
              <SectionTitle icon={BatteryCharging}>12V battery</SectionTitle>
              <AuxBattery volts={s.auxVoltage} />
            </Card>

            <Card className="!p-4">
              <a href={`https://www.google.com/maps?q=${s.location.lat},${s.location.lon}`}
                className="flex items-center gap-3 rounded-2xl outline-none focus-visible:ring-2 focus-visible:ring-cyan-400/70">
                <span className="grid h-11 w-11 place-items-center rounded-xl bg-white/[0.06]"><MapPin className="h-5 w-5 text-cyan-300" aria-hidden="true" /></span>
                <span className="min-w-0 flex-1">
                  <span className="block text-sm font-semibold text-white">{s.location.label}</span>
                  <span className="block truncate text-xs tabular-nums text-slate-400">{s.location.lat.toFixed(5)}, {s.location.lon.toFixed(5)}</span>
                </span>
                <ChevronRight className="h-5 w-5 text-slate-500" aria-hidden="true" />
              </a>
            </Card>
          </div>
        </div>

        {/* -------------------------------------------------------------------- mock data panel */}
        <Card className="border-dashed !border-white/15 !bg-transparent">
          <button type="button" onClick={() => setDemoOpen((o) => !o)}
            className="flex w-full items-center justify-between rounded-xl text-left outline-none focus-visible:ring-2 focus-visible:ring-cyan-400/70">
            <span className="flex items-center gap-2 text-[13px] font-semibold uppercase tracking-[0.14em] text-slate-400">
              <SlidersHorizontal className="h-4 w-4" aria-hidden="true" /> Mock data
            </span>
            <span className="text-xs text-slate-500">{demoOpen ? "Hide" : "Show"}</span>
          </button>
          {demoOpen && (
            <div className="mt-4 flex flex-col gap-4">
              <div className="flex flex-wrap gap-2" role="radiogroup" aria-label="Scenario">
                {Object.entries(SCENARIOS).map(([key, sc]) => (
                  <button key={key} type="button" role="radio" aria-checked={scenario === key} onClick={() => applyScenario(key)}
                    className={`rounded-full border px-3.5 py-1.5 text-xs font-medium outline-none transition focus-visible:ring-2 focus-visible:ring-cyan-400/70 ${
                      scenario === key ? "border-cyan-400/50 bg-cyan-400/15 text-cyan-200" : "border-white/10 bg-white/[0.03] text-slate-300 hover:bg-white/[0.07]"}`}>
                    {sc.label}
                  </button>
                ))}
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <label htmlFor="mock-soc" className="text-xs text-slate-400">
                  <span className="flex justify-between"><span>Battery</span><span className="tabular-nums text-slate-200">{Math.round(s.soc)}%</span></span>
                  <input id="mock-soc" type="range" min="0" max="100" value={s.soc}
                    onChange={(e) => {
                      const soc = Number(e.target.value);
                      const patch = { soc, rangeKm: Math.round(soc * 4.25) };
                      setMock((m) => ({ ...m, ...patch }));
                      setStatus((st) => ({ ...st, ...patch }));
                    }}
                    className="mt-2 w-full accent-cyan-400" />
                </label>
                <label htmlFor="mock-offline" className="flex items-center justify-between gap-3 rounded-xl border border-white/10 bg-white/[0.03] px-3 py-2 text-xs text-slate-300">
                  <span>
                    <span className="block font-medium text-slate-200">Simulate car offline</span>
                    <span className="text-slate-500">Next refresh or command fails</span>
                  </span>
                  <input id="mock-offline" type="checkbox" checked={carOffline} onChange={(e) => setCarOffline(e.target.checked)} className="h-4 w-4 accent-cyan-400" />
                </label>
              </div>
              <p className="text-xs text-slate-500">
                Commands go through the <code className="rounded bg-white/[0.06] px-1 text-slate-300">carApi</code> stub with a fake delay. Replace its function bodies with your iSMART backend calls.
              </p>
            </div>
          )}
        </Card>
      </div>

      <Toast toast={toast} onClose={() => setToast(null)} />
    </div>
  );
}
