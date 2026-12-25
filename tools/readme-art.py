#!/usr/bin/env python3
# /// script
# requires-python = ">=3.10"
# dependencies = ["uharfbuzz==0.57.0"]
# ///
"""Builds the README images in assets/readme/light/ and assets/readme/dark/.

GitHub shows README SVGs as images, and an SVG image cannot load a font. So the script shapes
each text with HarfBuzz and writes it as outlines of the Allo font of the app (ROND 50, as in
KitTheme). Colors come from the light and dark schemes in VelinBrand.kt.
Icons are the Material Symbols vector drawables of the app, or Material Symbols Rounded
(filled, 24 px) from google/material-design-icons in SYMBOLS.

Run it from the repository root after a change to the texts, colors, or font:

    uv run tools/readme-art.py

A text that does not fit its box stops the script. Shorten the text or change the layout.
"""
import re
from pathlib import Path
from urllib.request import urlopen

import uharfbuzz as hb

FONT = "https://raw.githubusercontent.com/kacigaya/kit/v0.1.0/theme/src/main/res/font/allo_variable.ttf"
DRAWABLES = [Path("core/designsystem/src/main/res/drawable"), Path("app/src/main/res/drawable")]
OUT = Path("assets/readme")

THEMES = {
    "light": {
        "banner": "#2E4578",
        "primary": "#465D91", "on_primary": "#FFFFFF",
        "primary_container": "#D9E2FF", "on_primary_container": "#2E4578",
        "secondary_container": "#DCE2F9", "on_secondary_container": "#404659",
        "surface_container_low": "#F4F3FA",
        "on_surface": "#1A1B20", "on_surface_variant": "#44464F", "outline_variant": "#C5C6D0",
    },
    "dark": {
        "banner": "#2E4578",
        "primary": "#AFC6FF", "on_primary": "#142F60",
        "primary_container": "#2E4578", "on_primary_container": "#D9E2FF",
        "secondary_container": "#404659", "on_secondary_container": "#DCE2F9",
        "surface_container_low": "#1A1B20",
        "on_surface": "#E2E2E9", "on_surface_variant": "#C5C6D0", "outline_variant": "#44464F",
    },
}

TAGLINE = "A native Android mail client for Tuta. End-to-end encrypted."
HEADINGS = {
    "features": "Features", "install": "Install",
    "build": "Build from source", "privacy": "Privacy", "faq": "FAQ", "credits": "Credits",
}
BUTTONS = {"download": ("Download APK", True), "website": ("Website", False), "roadmap": ("Roadmap", False)}
BADGES = {
    "analytics": ("No analytics", "visibility_off"),
    "e2ee": ("End-to-end encryption", "lock"),
    "m3e": ("Material 3 Expressive", "palette"),
    "gpl": ("GPL-3.0-or-later", "license"),
}
SYMBOLS = {
    "shield": "M480-84q-7 0-13-1t-12-3q-135-45-215-166.5T160-516v-189q0-25 14.5-45t37.5-29l240-90q14-5 28-5t28 5l240 90q23 9 37.5 29t14.5 45v189q0 140-80 261.5T505-88q-6 2-12 3t-13 1Zm0-80q104-33 172-132t68-220v-189l-240-90-240 90v189q0 121 68 220t172 132Zm0-316Z",
    "devices": "M140-160q-25 0-42.5-17.5T80-220q0-25 17.5-42.5T140-280h20v-440q0-33 23.5-56.5T240-800h560q17 0 28.5 11.5T840-760q0 17-11.5 28.5T800-720H240v440h180q25 0 42.5 17.5T480-220q0 25-17.5 42.5T420-160H140Zm460 0q-17 0-28.5-11.5T560-200v-400q0-17 11.5-28.5T600-640h240q17 0 28.5 11.5T880-600v400q0 17-11.5 28.5T840-160H600Zm40-120h160v-280H640v280Zm0 0h160-160Z",
    "visibility_off": "M607-627q29 29 42.5 66t9.5 76q0 15-11 25.5T622-449q-15 0-25.5-10.5T586-485q5-26-3-50t-25-41q-17-17-41-26t-51-4q-15 0-25.5-11T430-643q0-15 10.5-25.5T466-679q38-4 75 9.5t66 42.5Zm-127-93q-19 0-37 1.5t-36 5.5q-17 3-30.5-5T358-742q-5-16 3.5-31t24.5-18q23-5 46.5-7t47.5-2q137 0 250.5 72T904-534q4 8 6 16.5t2 17.5q0 9-1.5 17.5T905-466q-18 40-44.5 75T802-327q-12 11-28 9t-26-16q-10-14-8.5-30.5T753-392q24-23 44-50t35-58q-50-101-144.5-160.5T480-720Zm0 520q-134 0-245-72.5T60-463q-5-8-7.5-17.5T50-500q0-10 2-19t7-18q20-40 46.5-76.5T166-680l-83-84q-11-12-10.5-28.5T84-820q11-11 28-11t28 11l680 680q11 11 11.5 27.5T820-84q-11 11-28 11t-28-11L624-222q-35 11-71 16.5t-73 5.5ZM222-624q-29 26-53 57t-41 67q50 101 144.5 160.5T480-280q20 0 39-2.5t39-5.5l-36-38q-11 3-21 4.5t-21 1.5q-75 0-127.5-52.5T300-500q0-11 1.5-21t4.5-21l-84-82Zm319 93Zm-151 75Z",
    "palette": "M480-80q-82 0-155-31.5t-127.5-86Q143-252 111.5-325T80-480q0-83 32.5-156t88-127Q256-817 330-848.5T488-880q80 0 151 27.5t124.5 76q53.5 48.5 85 115T880-518q0 115-70 176.5T640-280h-74q-9 0-12.5 5t-3.5 11q0 12 15 34.5t15 51.5q0 50-27.5 74T480-80Zm0-400Zm-220 40q26 0 43-17t17-43q0-26-17-43t-43-17q-26 0-43 17t-17 43q0 26 17 43t43 17Zm120-160q26 0 43-17t17-43q0-26-17-43t-43-17q-26 0-43 17t-17 43q0 26 17 43t43 17Zm200 0q26 0 43-17t17-43q0-26-17-43t-43-17q-26 0-43 17t-17 43q0 26 17 43t43 17Zm120 160q26 0 43-17t17-43q0-26-17-43t-43-17q-26 0-43 17t-17 43q0 26 17 43t43 17ZM480-160q9 0 14.5-5t5.5-13q0-14-15-33t-15-57q0-42 29-67t71-25h70q66 0 113-38.5T800-518q0-121-92.5-201.5T488-800q-136 0-232 93t-96 227q0 133 93.5 226.5T480-160Z",
    "license": "M480-440q-50 0-85-35t-35-85q0-50 35-85t85-35q50 0 85 35t35 85q0 50-35 85t-85 35Zm0 320L293-58q-20 7-36.5-5T240-95v-254q-38-42-59-96t-21-115q0-134 93-227t227-93q134 0 227 93t93 227q0 61-21 115t-59 96v254q0 20-16.5 32T667-58l-187-62Zm0-200q100 0 170-70t70-170q0-100-70-170t-170-70q-100 0-170 70t-70 170q0 100 70 170t170 70ZM320-159l160-41 160 41v-124q-35 20-75.5 31.5T480-240q-44 0-84.5-11.5T320-283v124Zm160-62Z",
}

FEATURES = [
    ("lock", "Tuta encryption", "The Tuta Rust SDK does the cryptography, compiled to native code."),
    ("shield", "Safe HTML mail", "Scripts, unsafe tags, and remote images stay out until you allow them."),
    ("archive", "Sort your mail", "Archive, move, delete, and label. Unread mail stands out."),
    ("edit", "Write and reply", "Drafts, replies, forwards, and confidential mail to other Tuta users."),
    ("cloud_off", "Offline mail", "Saved mail stays on the device, encrypted with an Android Keystore key."),
    ("devices", "Any screen", "Phones, tablets, and foldables, with Material You colors from Android 12."),
]

_blob = hb.Blob(urlopen(FONT, timeout=60).read())
_face = hb.Face(_blob)
_fonts: dict[tuple[int, int], hb.Font] = {}
_glyphs: dict[tuple[int, float, int], str] = {}
UPEM = _face.upem


def num(v: float) -> str:
    s = f"{v:.1f}".rstrip("0").rstrip(".")
    return "0" if s == "-0" else s


def font(wght: int, size: float) -> hb.Font:
    key = (wght, min(144, max(6, round(size))))
    if key not in _fonts:
        f = hb.Font(_face)
        f.set_variations({"wght": wght, "ROND": 50, "opsz": key[1]})
        _fonts[key] = f
    return _fonts[key]


def shape(text: str, size: float, wght: int):
    f = font(wght, size)
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    hb.shape(f, buf, {"kern": True, "liga": True})
    return f, buf.glyph_infos, buf.glyph_positions


def width(text: str, size: float, wght: int) -> float:
    _, _, pos = shape(text, size, wght)
    return sum(p.x_advance for p in pos) * size / UPEM


class PathPen:
    def __init__(self, ox: float, oy: float, s: float):
        self.ox, self.oy, self.s, self.d = ox, oy, s, []

    def _p(self, pt) -> str:
        return f"{num(self.ox + pt[0] * self.s)} {num(self.oy - pt[1] * self.s)}"

    def moveTo(self, p):
        self.d.append("M" + self._p(p))

    def lineTo(self, p):
        self.d.append("L" + self._p(p))

    def qCurveTo(self, *pts):
        self.d.append("Q" + " ".join(self._p(p) for p in pts))

    def curveTo(self, *pts):
        self.d.append("C" + " ".join(self._p(p) for p in pts))

    def closePath(self):
        self.d.append("Z")

    endPath = closePath


def text(s: str, x: float, baseline: float, size: float, wght: int, fill: str, anchor: str = "start") -> str:
    f, infos, pos = shape(s, size, wght)
    scale = size / UPEM
    if anchor == "middle":
        x -= sum(p.x_advance for p in pos) * scale / 2
    pen_x, uses = x, []
    for info, p in zip(infos, pos):
        key = (wght, size, info.codepoint)
        if key not in _glyphs:
            pen = PathPen(0, 0, scale)
            f.draw_glyph_with_pen(info.codepoint, pen)
            _glyphs[key] = "".join(pen.d)
        if _glyphs[key]:
            gid = f"g{list(_glyphs).index(key)}"
            uses.append(f'<use href="#{gid}" x="{num(pen_x + p.x_offset * scale)}" y="{num(baseline - p.y_offset * scale)}"/>')
        pen_x += p.x_advance * scale
    return f'<g fill="{fill}">{"".join(uses)}</g>'


def wrap(s: str, size: float, wght: int, max_w: float) -> list[str]:
    lines = greedy(s, size, wght, max_w)
    for ln in lines:
        if width(ln, size, wght) > max_w:
            raise SystemExit(f"Text does not fit in {max_w}px: {ln!r}")
    count = len(lines)
    lo, hi = 0.0, max_w
    while hi - lo > 1:
        mid = (lo + hi) / 2
        lo, hi = (lo, mid) if len(greedy(s, size, wght, mid)) <= count else (mid, hi)
    return greedy(s, size, wght, hi)


def greedy(s: str, size: float, wght: int, max_w: float) -> list[str]:
    lines, line = [], ""
    for word in s.split():
        trial = f"{line} {word}".strip()
        if line and width(trial, size, wght) > max_w:
            lines.append(line)
            line = word
        else:
            line = trial
    lines.append(line)
    return lines


def icon(name: str, x: float, y: float, size: float, fill: str) -> str:
    if name in SYMBOLS:
        vw, paths = 960, f'<path transform="translate(0 960)" d="{SYMBOLS[name]}"/>'
    else:
        xml = next((d / f"ic_{name}.xml").read_text() for d in DRAWABLES if (d / f"ic_{name}.xml").exists())
        vw = float(re.search(r'viewportWidth="([\d.]+)"', xml).group(1))
        paths = "".join(f'<path d="{d}"/>' for d in re.findall(r'pathData="([^"]+)"', xml))
    return f'<g fill="{fill}" transform="translate({num(x)} {num(y)}) scale({size / vw:.5f})">{paths}</g>'


def logo(x: float, y: float, size: float) -> str:
    body = ("M29,31 L79,31 A8,8 0 0 1 87,39 L87,69 A8,8 0 0 1 79,77 L29,77 "
            "A8,8 0 0 1 21,69 L21,39 A8,8 0 0 1 29,31 Z")
    s = size / 108
    return (f'<g transform="translate({num(x)} {num(y)}) scale({s:.5f})">'
            f'<defs><clipPath id="velin-envelope"><path d="{body}"/></clipPath></defs>'
            f'<path d="{body}" fill="#D9E2FF"/>'
            '<g clip-path="url(#velin-envelope)">'
            '<path d="M21,77 L54,51 M87,77 L54,51" stroke="#AFC6FF" stroke-width="2.5" stroke-linecap="round"/>'
            '<path d="M20,31 L54,31 L54,62.5 C52.2,62.5 50.8,61.8 49.6,60.6 L20,31 Z" fill="#5A72A8"/>'
            '<path d="M88,31 L53.7,31 L53.7,62.5 C55.6,62.5 57.1,61.8 58.4,60.6 L88,31 Z" fill="#465D91"/>'
            '</g></g>')


def svg(w: float, h: float, label: str, body: str) -> str:
    w, h = round(w), round(h)
    defs = "".join(f'<path id="g{i}" d="{d}"/>' for i, d in enumerate(_glyphs.values()) if d)
    _glyphs.clear()
    body = f"<defs>{defs}</defs>{body}" if defs else body
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" '
            f'role="img" aria-label="{label}">{body}</svg>\n')


def banner(c: dict, mobile: bool) -> str:
    if mobile:
        w, logo_size, word, tag, pad = 640, 128, 76, 30, 48
        lines = wrap(TAGLINE, tag, 400, w - 2 * pad)
        y = pad
        parts = [logo((w - logo_size) / 2, y, logo_size)]
        y += logo_size + 24 + word * 0.74
        parts.append(text("Velin", w / 2, y, word, 800, "#FFFFFF", "middle"))
        for i, ln in enumerate(lines):
            parts.append(text(ln, w / 2, y + 52 + i * 42, tag, 400, "#FFFFFF", "middle"))
        h = y + 52 + (len(lines) - 1) * 42 + pad
    else:
        w, h, logo_size, word, tag, pad = 1200, 256, 144, 84, 28, 56
        tx = pad + logo_size + 36
        if tx + width(TAGLINE, tag, 400) > w - pad:
            raise SystemExit("The tagline does not fit in the banner")
        parts = [logo(pad, (h - logo_size) / 2, logo_size),
                 text("Velin", tx, 134, word, 800, "#FFFFFF"),
                 text(TAGLINE, tx + 2, 184, tag, 400, "#FFFFFF")]
    return svg(w, h, "Velin", f'<rect width="{w}" height="{round(h)}" rx="32" fill="{c["banner"]}"/>' + "".join(parts))


def heading(c: dict, label: str) -> str:
    size = 32
    w = width(label, size, 700)
    return svg(w + 2, size * 1.3, label, text(label, 0, size, size, 700, c["on_surface"]))


def pill(label: str, height: float, size: float, wght: int, pad: float, fill: str, ink: str,
         stroke: str | None = None, glyph: str | None = None) -> str:
    ico = round(size * 1.2)
    lead = pad - 2 + ico + 6 if glyph else pad
    w = round(lead + width(label, size, wght) + pad)
    baseline = height / 2 + size * 0.716 / 2
    edge = f' stroke="{stroke}" stroke-width="1.5"' if stroke else ""
    inset = 0.75 if stroke else 0
    shape_ = (f'<rect x="{inset}" y="{inset}" width="{num(w - 2 * inset)}" height="{num(height - 2 * inset)}" '
              f'rx="{num(height / 2 - inset)}" fill="{fill}"{edge}/>')
    mark = icon(glyph, pad - 2, (height - ico) / 2, ico, ink) if glyph else ""
    return svg(w, height, label, shape_ + mark + text(label, lead, baseline, size, wght, ink))


def features(c: dict, mobile: bool) -> str:
    if mobile:
        cols, w, gap, pad, chip, ico, ts, bs, lh = 1, 640, 20, 36, 64, 34, 36, 28, 40
    else:
        cols, w, gap, pad, chip, ico, ts, bs, lh = 2, 1200, 24, 32, 56, 30, 28, 22, 32
    cw = (w - gap * (cols - 1)) / cols
    cards = [(name, title, wrap(body, bs, 400, cw - 2 * pad)) for name, title, body in FEATURES]
    rows = [cards[i:i + cols] for i in range(0, len(cards), cols)]
    title_y = pad + chip + 20 + ts * 0.95
    body_y = title_y + lh * 0.45 + bs
    parts, y = [], 0.0
    for row in rows:
        ch = body_y + (max(len(b) for _, _, b in row) - 1) * lh + pad - bs * 0.1
        for i, (name, title, body) in enumerate(row):
            x = i * (cw + gap)
            parts.append(f'<rect x="{num(x)}" y="{num(y)}" width="{num(cw)}" height="{num(ch)}" rx="28" fill="{c["surface_container_low"]}"/>')
            parts.append(f'<circle cx="{num(x + pad + chip / 2)}" cy="{num(y + pad + chip / 2)}" r="{chip / 2}" fill="{c["primary_container"]}"/>')
            parts.append(icon(name, x + pad + (chip - ico) / 2, y + pad + (chip - ico) / 2, ico, c["on_primary_container"]))
            parts.append(text(title, x + pad, y + title_y, ts, 700, c["on_surface"]))
            for j, ln in enumerate(body):
                parts.append(text(ln, x + pad, y + body_y + j * lh, bs, 400, c["on_surface_variant"]))
        y += ch + gap
    label = "Features: " + ", ".join(t for _, t, _ in FEATURES)
    return svg(w, y - gap, label, "".join(parts))


def main():
    for theme, c in THEMES.items():
        out = OUT / theme
        out.mkdir(parents=True, exist_ok=True)
        for old in out.glob("*.svg"):
            old.unlink()
        files = {"banner.svg": banner(c, False), "banner-m.svg": banner(c, True),
                 "features.svg": features(c, False), "features-m.svg": features(c, True)}
        for key, label in HEADINGS.items():
            files[f"h-{key}.svg"] = heading(c, label)
        for key, (label, filled) in BUTTONS.items():
            fill, ink = (c["primary"], c["on_primary"]) if filled else (c["secondary_container"], c["on_secondary_container"])
            files[f"btn-{key}.svg"] = pill(label, 48, 17, 600, 24, fill, ink)
        for key, (label, glyph) in BADGES.items():
            files[f"badge-{key}.svg"] = pill(label, 28, 14, 500, 12, "none", c["on_surface_variant"], c["outline_variant"], glyph)
        for name, content in files.items():
            (out / name).write_text(content)
        print(f"{out}: {len(files)} files")


if __name__ == "__main__":
    main()
