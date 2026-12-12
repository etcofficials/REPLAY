# ETC Labs tool for REPLAY (formerly ETC Music), a fork of Mochy Music by realidkroo, GPL-3.0.
#
# Draws the REPLAY mark everywhere the app shows its logo, from one definition: a play triangle drawn as a
# ribbon, its lower edge lit violet, between two short audio waves (after ETC Labs' REPLAY icon reference).
# Vector drawables keep Mochy's file names and coordinate boxes, so every caller, the launch animation
# (ui/launch/LaunchIntro.kt draws the same shapes and moves the waves) and the icon picker keep working.
# PNGs (old launchers, TV banner, store and Discord pictures) are rendered from the same shapes.
#
# Usage: python -I tools/etc-rebrand/make_icons.py

import math
import pathlib

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parents[2]
RES = ROOT / "app/src/main/res"

BACKGROUND = "#0E0B14"   # near black with a violet cast, ic_launcher_background
LIGHT = "#EEE8F7"        # the ribbon
VIOLET = "#A07BFF"       # its lit edge and the waves
RIM = "#17131F"          # a dark rim under the strokes, so the mark still reads on the white and cream icon backgrounds
DARK = "#212121"         # the outline icon on pale backgrounds
WHITE = "#FFFFFF"

# ---- the mark, in the splash drawable's 235x235 units (the space Mochy's mark used), centred on 118,118 ----
A, B, C = (96, 78), (96, 158), (156, 118)   # top-left, bottom-left, right point of the triangle
RIBBON = 14                                  # its stroke
WAVE = 3.6                                   # the waves' stroke


def fmt(v):
    return f"{v:.1f}".rstrip("0").rstrip(".")


def poly(points):
    return "M" + " L".join(f"{fmt(x)} {fmt(y)}" for x, y in points)


LIGHT_EDGES = poly([B, A, C])     # left side and top: the light part of the ribbon
LIT_EDGE = poly([C, B])           # the lower edge, lit violet
TRIANGLE = poly([B, A, C]) + "Z"  # the whole ribbon, for single colour versions


def wave_points(x_outer, x_inner, cycles, amp, phase=0.0, steps=48):
    """a short burst that's tallest near the triangle and fades out at the far end (LaunchIntro.kt has the same formula)"""
    out = []
    for i in range(steps + 1):
        s = i / steps                     # 0 at the far end, 1 next to the triangle
        x = x_outer + (x_inner - x_outer) * s
        envelope = math.sin(math.pi * s) * (0.35 + 0.65 * s)
        out.append((x, 118 - amp * envelope * math.sin(2 * math.pi * cycles * s + phase)))
    return out


LEFT_WAVE = wave_points(44, 84, 2.5, 15)
RIGHT_WAVE = wave_points(194, 168, 1.6, 11)
WAVES = poly(LEFT_WAVE) + " " + poly(RIGHT_WAVE)

HEADER = "<!-- REPLAY mark, drawn by tools/etc-rebrand/make_icons.py (ETC Labs); REPLAY is built on Mochy Music by realidkroo -->"


def stroke(d, color, width):
    return (f'        <path\n            android:pathData="{d}"\n            android:fillColor="#00000000"\n'
            f'            android:strokeColor="{color}"\n            android:strokeWidth="{fmt(width)}"\n'
            f'            android:strokeLineCap="round"\n            android:strokeLineJoin="round" />\n')


def fill(d, color):
    return f'        <path\n            android:pathData="{d}"\n            android:fillColor="{color}" />\n'


def vector(width_dp, height_dp, vw, vh, body, group_attrs=""):
    return (f'<?xml version="1.0" encoding="utf-8"?>\n{HEADER}\n'
            f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    android:width="{width_dp}dp"\n    android:height="{height_dp}dp"\n'
            f'    android:viewportWidth="{vw}"\n    android:viewportHeight="{vh}">\n'
            f'    <group{group_attrs}>\n{body}    </group>\n</vector>\n')


def translate(x, y):
    return f'\n        android:translateX="{x}"\n        android:translateY="{y}"'


def full_colour(rim):
    under = (stroke(TRIANGLE, RIM, RIBBON + 7) + stroke(WAVES, RIM, WAVE + 5)) if rim else ""
    return under + stroke(WAVES, VIOLET, WAVE) + stroke(LIGHT_EDGES, LIGHT, RIBBON) + stroke(LIT_EDGE, VIOLET, RIBBON)


def single(color, width=RIBBON, waves=True):
    return (stroke(WAVES, color, WAVE) if waves else "") + stroke(TRIANGLE, color, width)


def write_vectors():
    d = RES / "drawable"
    files = {
        # launcher foreground over the icon's background colour (with a rim for the pale backgrounds), and the
        # same art a little bigger for widgets
        "ic_launcher_mark": vector(108, 108, 292, 292, full_colour(rim=True), translate(28.5, 28.5)),
        "ic_launcher_foreground": vector(108, 108, 229, 229, full_colour(rim=True), translate(-3, -3)),
        # the outline icons, and android 13's themed icon
        "ic_launcher_monochrome": vector(108, 108, 292, 292, single(WHITE, 11), translate(28.5, 28.5)),
        "ic_launcher_outline_dark": vector(108, 108, 292, 292, single(DARK, 11), translate(28.5, 28.5)),
        # the in-app logo and the notification icon: the triangle alone, its box is too narrow for the waves
        "ic_mochy_mark": vector(24, 24, 128, 139, single(WHITE, 15, waves=False), translate(-58, -48)),
        "mochy_notification": vector(24, 24, 128, 139, fill(TRIANGLE, WHITE) + single(WHITE, 15, waves=False), translate(-58, -48)),
        # the system splash, as drawn before LaunchIntro takes over
        "ic_splash_mark": vector(235, 235, 235, 235, full_colour(rim=False)),
        # the Home tab
        "nav_mochy_outline": vector(24, 24, 135.16, 135.16, single(WHITE, 13, waves=False), translate(-55.67, -50.42)),
        "nav_mochy_filled": vector(24, 24, 135.16, 135.16, fill(TRIANGLE, WHITE) + single(WHITE, 13, waves=False), translate(-55.67, -50.42)),
        # the logo stamped on share pictures, scaled into a 24x24 box
        "mochy_icon": vector(24, 24, 24.0, 24.0, single(WHITE, 13),
                             f'\n        android:scaleX="{22 / 160:.5f}"\n        android:scaleY="{22 / 160:.5f}"'
                             f'\n        android:translateX="{12 - 119 * 22 / 160:.4f}"\n        android:translateY="{12 - 118 * 22 / 160:.4f}"'),
    }
    for name, xml in files.items():
        (d / f"{name}.xml").write_text(xml, encoding="utf-8", newline="\n")
        print(f"drawable/{name}.xml")
    (RES / "values/ic_launcher_background.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
        f'    <color name="ic_launcher_background">{BACKGROUND}</color>\n</resources>\n', encoding="utf-8", newline="\n")


# ---- rasterising the same shapes -------------------------------------------------------------------

def draw_line(draw, points, color, width):
    draw.line(points, fill=color, width=max(1, round(width)), joint="curve")
    r = width / 2
    for x, y in (points[0], points[-1]):
        draw.ellipse([x - r, y - r, x + r, y + r], fill=color)


def draw_mark(img, cx, cy, size, waves=True):
    """the mark centred on cx,cy, `size` pixels across its 160-unit width (waves included)"""
    s = size / 160.0
    draw = ImageDraw.Draw(img)

    def p(points):
        return [(cx + (x - 119) * s, cy + (y - 118) * s) for x, y in points]

    if waves:
        draw_line(draw, p(LEFT_WAVE), VIOLET, WAVE * s)
        draw_line(draw, p(RIGHT_WAVE), VIOLET, WAVE * s)
    draw_line(draw, p([B, A, C]), LIGHT, RIBBON * s)
    draw_line(draw, p([C, B]), VIOLET, RIBBON * s)


def render(size, shape, mark_ratio, supersample=4):
    big = size * supersample
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    if shape == "square":
        draw.rectangle([0, 0, big, big], fill=BACKGROUND)
    elif shape == "rounded":
        draw.rounded_rectangle([0, 0, big - 1, big - 1], radius=int(big * 0.22), fill=BACKGROUND)
    elif shape == "circle":
        draw.ellipse([0, 0, big - 1, big - 1], fill=BACKGROUND)
    draw_mark(img, big / 2, big / 2, big * mark_ratio)
    return img.resize((size, size), Image.LANCZOS)


def spaced(draw, x, y, text, font, tracking, fill_color, anchor_middle=False):
    """text with wide letter spacing, the REPLAY wordmark's look"""
    widths = [draw.textlength(ch, font=font) for ch in text]
    total = sum(widths) + tracking * (len(text) - 1)
    pos = x - total / 2 if anchor_middle else x
    for ch, w in zip(text, widths):
        draw.text((pos, y), ch, font=font, fill=fill_color, anchor="lm")
        pos += w + tracking
    return total


def banner(width, height, supersample=4):
    w, h = width * supersample, height * supersample
    img = Image.new("RGB", (w, h), BACKGROUND)
    draw_mark(img, w * 0.2, h / 2, h * 0.62)
    draw = ImageDraw.Draw(img)
    word = ImageFont.truetype(str(RES / "font/inter_medium.ttf"), int(h * 0.16))
    small = ImageFont.truetype(str(RES / "font/inter_medium.ttf"), int(h * 0.055))
    spaced(draw, w * 0.4, h * 0.46, "REPLAY", word, h * 0.045, LIGHT)
    spaced(draw, w * 0.405, h * 0.62, "BY ETC LABS", small, h * 0.02, "#A9A1B8")
    return img.resize((width, height), Image.LANCZOS)


def write_rasters():
    for folder, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
        render(px, "rounded", 0.66).save(RES / f"mipmap-{folder}/ic_launcher.png")
        render(px, "circle", 0.62).save(RES / f"mipmap-{folder}/ic_launcher_round.png")
        print(f"mipmap-{folder}/ic_launcher(.png, _round.png)")
    banner(320, 180).save(RES / "mipmap-xhdpi/tv_banner.png")
    banner(640, 360).save(RES / "mipmap-xxxhdpi/tv_banner.png")
    store = render(512, "square", 0.6)
    store.save(ROOT / "app/src/main/ic_launcher-playstore.png")
    store.save(ROOT / "fastlane/metadata/android/en-US/images/icon.png")
    render(111, "rounded", 0.66).save(ROOT / "assets/icon.png")
    old = ROOT / "assets/discord/v1/etc-music.png"
    if old.exists():
        old.unlink()
    render(288, "square", 0.66).save(ROOT / "assets/discord/v1/replay.png")
    print("tv_banner, playstore, fastlane icon, assets/icon.png, assets/discord/v1/replay.png")


if __name__ == "__main__":
    write_vectors()
    write_rasters()
