#!/bin/sh
# Wraps WindsorDashboard.jsx into a self-contained preview page (React, Tailwind and Lucide from CDNs).
# The .jsx stays the source of truth; rerun this after editing it.
cd "$(dirname "$0")"
ICONS=$(sed -n '/^import {/,/} from "lucide-react";/p' WindsorDashboard.jsx | sed '1d;$d' | tr -d '\n')
{
cat <<'HEAD'
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Windsor EV Dashboard</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link href="https://fonts.googleapis.com/css2?family=Sora:wght@500;600;700&family=Manrope:wght@400;500;600;700&display=swap" rel="stylesheet">
<style>
  /* One visual world: a midnight EV cockpit, cyan for live state, green for charge. Single dark theme by design. */
  :root {
    --bg: #0B0F19;
    --surface: #111827;
    --text: #F1F5F9;
    --muted: #94A3B8;
    --cyan: #06B6D4;
    --green: #10B981;
    --font-display: "Sora", "Segoe UI", system-ui, sans-serif;
    --font-body: "Manrope", "Segoe UI", system-ui, sans-serif;
    color-scheme: dark;
  }
  html, body { height: 100%; margin: 0; background: var(--bg); color: var(--text); }
  #root { min-height: 100%; }
  @keyframes charge { 0% { transform: translateX(-100%); } 100% { transform: translateX(300%); } }
  @media (prefers-reduced-motion: reduce) {
    *, *::before, *::after { animation-duration: 0.001ms !important; animation-iteration-count: 1 !important; transition-duration: 0.001ms !important; }
  }
</style>
<script src="https://cdn.tailwindcss.com/3.4.17"></script>
<script>
  tailwind.config = { theme: { extend: { fontFamily: { display: ["Sora", "Segoe UI", "system-ui", "sans-serif"], body: ["Manrope", "Segoe UI", "system-ui", "sans-serif"] } } } };
</script>
<script src="https://unpkg.com/react@18.3.1/umd/react.production.min.js"></script>
<script src="https://unpkg.com/react-dom@18.3.1/umd/react-dom.production.min.js"></script>
<script>window.react = window.React; /* lucide-react UMD looks for a lowercase global */</script>
<script src="https://unpkg.com/lucide-react@0.400.0/dist/umd/lucide-react.min.js"></script>
<script src="https://unpkg.com/@babel/standalone@7.26.4/babel.min.js"></script>
</head>
<body>
<div id="root"></div>
<script type="text/babel" data-presets="react">
const { useCallback, useEffect, useMemo, useRef, useState } = React;
HEAD
echo "const {$ICONS } = LucideReact;"
sed -e '/^import /,/;$/d' -e 's/^export default function/function/' WindsorDashboard.jsx
cat <<'TAIL'
ReactDOM.createRoot(document.getElementById("root")).render(<WindsorDashboard />);
</script>
</body>
</html>
TAIL
} > index.html
