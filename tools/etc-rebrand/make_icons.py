# ETC Labs tool for ETC Music (a fork of Mochy Music by realidkroo, GPL-3.0).
#
# Draws the ETC Music mark everywhere the app shows its logo, from one definition:
# an "E" made of a spine and three bars (an ETC initial that also reads as a level meter) with a dot
# beside the middle bar. Vector drawables keep Mochy's file names and coordinate boxes, so every
# caller, the launch animation (ui/launch/LaunchIntro.kt) and the icon picker keep working unchanged.
# PNGs (old launchers, TV banner, store and Discord pictures) are rendered from the same shapes.
#
# Usage: python -I tools/etc-rebrand/make_icons.py

import math
import pathlib
import re

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"

VIOLET = "#5B34F2"
WHITE = "#FFFFFF"
DARK = "#212121"

# the mark in the splash drawable's 235x235 units (the space Mochy's mark used), centred on 118,118
BODY = ("M80 60H152A12 12 0 0 1 152 84H100A8 8 0 0 0 92 92V98A8 8 0 0 0 100 106H128A12 12 0 0 1 128 130"
        "H100A8 8 0 0 0 92 138V144A8 8 0 0 0 100 152H152A12 12 0 0 1 152 176H80A12 12 0 0 1 68 164V72"
        "A12 12 0 0 1 80 60Z")
DOT = "M148 118A10 10 0 1 0 168 118A10 10 0 1 0 148 118Z"

HEADER = "<!-- ETC Music mark, drawn by tools/etc-rebrand/make_icons.py (ETC Labs); ETC Music is built on Mochy Music by realidkroo -->"


def vector(width_dp, height_dp, vw, vh, body, group_attrs=""):
    return (f'<?xml version="1.0" encoding="utf-8"?>\n{HEADER}\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{width_dp}dp"\n    android:height="{height_dp}dp"\n'
            f'    android:viewportWidth="{vw}"\n    android:viewportHeight="{vh}">\n'
            f'    <group{group_attrs}>\n{body}    </group>\n</vector>\n')


def filled(color):
    return "".join(f'        <path\n            android:pathData="{d}"\n            android:fillColor="{color}" />\n' for d in (BODY, DOT))


def outlined(color, width):
    return "".join(
        f'        <path\n            android:pathData="{d}"\n            android:fillColor="#00000000"\n'
        f'            android:strokeColor="{color}"\n            android:strokeWidth="{width}"\n'
        f'            android:strokeLineJoin="round" />\n' for d in (BODY, DOT))


def translate(x, y):
    return f'\n        android:translateX="{x}"\n        android:translateY="{y}"'


def write_vectors():
    d = RES / "drawable"
    files = {
        # launcher foreground on the coloured background, and the same art a little bigger for widgets
        "ic_launcher_mark": vector(108, 108, 292, 292, filled(WHITE), translate(28.5, 28.5)),
        "ic_launcher_foreground": vector(108, 108, 229, 229, filled(WHITE), translate(-3, -3)),
        # the outline icons, and android 13's themed icon
        "ic_launcher_monochrome": vector(108, 108, 292, 292, outlined(WHITE, 9), translate(28.5, 28.5)),
        "ic_launcher_outline_dark": vector(108, 108, 292, 292, outlined(DARK, 9), translate(28.5, 28.5)),
        # the in-app logo and notification icon, 58,48 in from the splash one like Mochy's
        "ic_mochy_mark": vector(24, 24, 128, 139, filled(WHITE), translate(-58, -48)),
        "mochy_notification": vector(24, 24, 128, 139, filled(WHITE), translate(-58, -48)),
        # the system splash, as drawn before LaunchIntro takes over
        "ic_splash_mark": vector(235, 235, 235, 235, filled(WHITE)),
        # the Home tab
        "nav_mochy_outline": vector(24, 24, 135.16, 135.16, outlined(WHITE, 12), translate(-55.67, -50.42)),
        "nav_mochy_filled": vector(24, 24, 135.16, 135.16, filled(WHITE), translate(-55.67, -50.42)),
        # the logo stamped on share pictures, the mark scaled into a 24x24 box
        "mochy_icon": vector(24, 24, 24.0, 24.0, filled(WHITE),
                             f'\n        android:scaleX="{20 / 116:.5f}"\n        android:scaleY="{20 / 116:.5f}"'
                             f'\n        android:translateX="{12 - 118 * 20 / 116:.4f}"\n        android:translateY="{12 - 118 * 20 / 116:.4f}"'),
    }
    for name, xml in files.items():
        (d / f"{name}.xml").write_text(xml, encoding="utf-8", newline="\n")
        print(f"drawable/{name}.xml")


# ---- rasterising the same paths -------------------------------------------------------------

TOKEN = re.compile(r"[MHVAZ]|-?\d+(?:\.\d+)?")


def arc_points(x1, y1, r, large, sweep, x2, y2, steps=24):
    # svg endpoint arc to centre form, circles only
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    d2 = dx * dx + dy * dy
    r = max(r, math.sqrt(d2))
    factor = math.sqrt(max(0.0, (r * r - d2) / d2)) if d2 else 0.0
    if large == sweep:
        factor = -factor
    cx = factor * dy + (x1 + x2) / 2
    cy = -factor * dx + (y1 + y2) / 2
    a1 = math.atan2(y1 - cy, x1 - cx)
    a2 = math.atan2(y2 - cy, x2 - cx)
    delta = a2 - a1
    if sweep and delta < 0:
        delta += 2 * math.pi
    if not sweep and delta > 0:
        delta -= 2 * math.pi
    return [(cx + r * math.cos(a1 + delta * i / steps), cy + r * math.sin(a1 + delta * i / steps)) for i in range(1, steps + 1)]


def polygon(path):
    tokens = TOKEN.findall(path)
    points, x, y, i, cmd = [], 0.0, 0.0, 0, None
    while i < len(tokens):
        if tokens[i].isalpha():
            cmd = tokens[i]
            i += 1
            if cmd == "Z":
                continue
        if cmd == "M":
            x, y = float(tokens[i]), float(tokens[i + 1]); i += 2; points.append((x, y))
        elif cmd == "H":
            x = float(tokens[i]); i += 1; points.append((x, y))
        elif cmd == "V":
            y = float(tokens[i]); i += 1; points.append((x, y))
        elif cmd == "A":
            r, _, _, large, sweep, nx, ny = map(float, tokens[i:i + 7]); i += 7
            points += arc_points(x, y, r, int(large), int(sweep), nx, ny)
            x, y = nx, ny
    return points


def draw_mark(img, cx, cy, size, color):
    """the mark centred on cx,cy, `size` pixels tall (the mark is 116 units tall)"""
    s = size / 116.0
    draw = ImageDraw.Draw(img)
    for path in (BODY, DOT):
        draw.polygon([(cx + (px - 118) * s, cy + (py - 118) * s) for px, py in polygon(path)], fill=color)


def render(size, shape, mark_ratio, supersample=4):
    big = size * supersample
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    if shape == "square":
        draw.rectangle([0, 0, big, big], fill=VIOLET)
    elif shape == "rounded":
        draw.rounded_rectangle([0, 0, big - 1, big - 1], radius=int(big * 0.22), fill=VIOLET)
    elif shape == "circle":
        draw.ellipse([0, 0, big - 1, big - 1], fill=VIOLET)
    draw_mark(img, big / 2, big / 2, big * mark_ratio, WHITE)
    return img.resize((size, size), Image.LANCZOS)


def banner(width, height, supersample=4):
    w, h = width * supersample, height * supersample
    img = Image.new("RGB", (w, h), VIOLET)
    draw_mark(img, w * 0.2, h / 2, h * 0.42, WHITE)
    font = ImageFont.truetype(str(RES / "font/inter_bold.ttf"), int(h * 0.17))
    draw = ImageDraw.Draw(img)
    draw.text((w * 0.33, h / 2), "ETC Music", font=font, fill=WHITE, anchor="lm")
    return img.resize((width, height), Image.LANCZOS)


def write_rasters():
    for folder, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        render(px, "rounded", 0.5).save(RES / f"mipmap-{folder}/ic_launcher.png")
        render(px, "circle", 0.5).save(RES / f"mipmap-{folder}/ic_launcher_round.png")
        print(f"mipmap-{folder}/ic_launcher(.png, _round.png)")
    banner(320, 180).save(RES / "mipmap-xhdpi/tv_banner.png")
    banner(640, 360).save(RES / "mipmap-xxxhdpi/tv_banner.png")
    store = render(512, "square", 0.42)
    store.save(ROOT / "app/src/main/ic_launcher-playstore.png")
    store.save(ROOT / "fastlane/metadata/android/en-US/images/icon.png")
    render(111, "rounded", 0.5).save(ROOT / "assets/icon.png")
    render(288, "square", 0.46).save(ROOT / "assets/discord/v1/etc-music.png")
    print("tv_banner, playstore, fastlane icon, assets/icon.png, assets/discord/v1/etc-music.png")


if __name__ == "__main__":
    write_vectors()
    write_rasters()
