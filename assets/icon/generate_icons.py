"""Regenerate DRScan's PNG, ICO, and Android launcher assets from the icon geometry."""

from __future__ import annotations

import math
from pathlib import Path

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[2]
ICON_DIR = ROOT / "assets" / "icon"
GREEN_START = (4, 120, 87)  # #047857
GREEN_END = (5, 150, 105)  # #059669
WHITE = (255, 255, 255)
MINT = (209, 250, 229)  # #D1FAE5
SUPERSAMPLE = 3


def bezier(p0, p1, p2, p3, steps: int = 100):
    points = []
    for i in range(steps + 1):
        t = i / steps
        u = 1 - t
        points.append(
            (
                (u**3) * p0[0] + 3 * u**2 * t * p1[0] + 3 * u * t**2 * p2[0] + t**3 * p3[0],
                (u**3) * p0[1] + 3 * u**2 * t * p1[1] + 3 * u * t**2 * p2[1] + t**3 * p3[1],
            )
        )
    return points


def eye_outline():
    top = bezier((245, 512), (385, 300), (639, 300), (779, 512))
    bottom = bezier((779, 512), (639, 724), (385, 724), (245, 512))
    return top + bottom[1:]


def draw_symbol(image: Image.Image, *, white: tuple[int, int, int], mint=None, transparent=False):
    scale = image.width / 1024
    draw = ImageDraw.Draw(image)

    def xy(value):
        return round(value * scale)

    line = max(1, xy(26))
    draw.line([(xy(x), xy(y)) for x, y in eye_outline()], fill=white, width=line, joint="curve")
    # Four separated scan arcs around the iris. Rounded ends keep the mark crisp at small sizes.
    ring_radius = 124
    ring_box = [xy(512 - ring_radius), xy(512 - ring_radius), xy(512 + ring_radius), xy(512 + ring_radius)]
    ring_width = max(1, xy(12))
    for start, end in ((14, 76), (104, 166), (194, 256), (284, 346)):
        draw.arc(ring_box, start=start, end=end, fill=white, width=ring_width)
        for angle in (start, end):
            radians = math.radians(angle)
            cx = 512 + ring_radius * math.cos(radians)
            cy = 512 + ring_radius * math.sin(radians)
            radius = ring_width / 2
            draw.ellipse(
                [xy(cx - radius / scale), xy(cy - radius / scale), xy(cx + radius / scale), xy(cy + radius / scale)],
                fill=white,
            )

    iris_width = max(1, xy(20))
    draw.ellipse([xy(421), xy(421), xy(603), xy(603)], outline=white, width=iris_width)
    draw.ellipse([xy(479), xy(479), xy(545), xy(545)], fill=white)
    if mint is not None:
        draw.ellipse([xy(484), xy(482), xy(501), xy(499)], fill=mint)


def make_gradient_icon(size: int, *, round_icon: bool = False) -> Image.Image:
    factor = SUPERSAMPLE
    large = size * factor
    gradient = Image.new("RGBA", (large, large), (0, 0, 0, 0))
    pixels = gradient.load()
    for y in range(large):
        for x in range(large):
            t = (x + y) / max(1, 2 * (large - 1))
            color = tuple(round(a * (1 - t) + b * t) for a, b in zip(GREEN_START, GREEN_END))
            pixels[x, y] = (*color, 255)

    mask = Image.new("L", (large, large), 0)
    md = ImageDraw.Draw(mask)
    if round_icon:
        md.ellipse((0, 0, large - 1, large - 1), fill=255)
    else:
        md.rounded_rectangle((0, 0, large - 1, large - 1), radius=225 * factor, fill=255)
    gradient.putalpha(mask)
    draw_symbol(gradient, white=WHITE, mint=MINT)
    return gradient.resize((size, size), Image.Resampling.LANCZOS)


def make_foreground(size: int, *, color=WHITE, highlight=MINT) -> Image.Image:
    scale = SUPERSAMPLE
    image = Image.new("RGBA", (1024 * scale, 1024 * scale), (0, 0, 0, 0))
    draw_symbol(image, white=color, mint=highlight)
    return image.resize((size, size), Image.Resampling.LANCZOS)


def write_svg(path: Path, *, background: bool, monochrome: bool = False):
    bg = '''
  <defs>
    <linearGradient id="emerald" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0" stop-color="#047857"/>
      <stop offset="1" stop-color="#059669"/>
    </linearGradient>
  </defs>
  <rect width="1024" height="1024" rx="225" fill="url(#emerald)"/>
''' if background else ""
    mint = "#FFFFFF" if monochrome else "#D1FAE5"
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">
{bg}  <g fill="none" stroke="#FFFFFF" stroke-linecap="round" stroke-linejoin="round">
    <path stroke-width="26" d="M245 512 C385 300 639 300 779 512 C639 724 385 724 245 512 Z"/>
    <path stroke-width="12" d="M632.2 542.0 A124 124 0 0 1 542.0 632.2"/>
    <path stroke-width="12" d="M481.9 632.4 A124 124 0 0 1 391.6 542.0"/>
    <path stroke-width="12" d="M391.6 482.0 A124 124 0 0 1 481.9 391.6"/>
    <path stroke-width="12" d="M542.0 391.6 A124 124 0 0 1 632.2 482.0"/>
    <circle cx="512" cy="512" r="81" stroke-width="20"/>
  </g>
  <circle cx="512" cy="512" r="33" fill="#FFFFFF"/>
  <circle cx="492" cy="490" r="9" fill="{mint}"/>
</svg>
'''
    path.write_text(svg, encoding="utf-8")


def main():
    ICON_DIR.mkdir(parents=True, exist_ok=True)
    write_svg(ICON_DIR / "drscan_icon.svg", background=True)
    write_svg(ICON_DIR / "drscan_icon_foreground.svg", background=False)

    full = make_gradient_icon(1024)
    full.save(ICON_DIR / "drscan_icon.png", optimize=True)
    make_foreground(1024).save(ICON_DIR / "drscan_icon_foreground.png", optimize=True)
    make_gradient_icon(512).save(ICON_DIR / "playstore_icon.png", optimize=True)

    win_assets = ROOT / "windows-app" / "assets"
    win_assets.mkdir(parents=True, exist_ok=True)
    window_icon = make_gradient_icon(512)
    window_icon.save(win_assets / "icon.png", optimize=True)
    window_icon.save(win_assets / "icon.ico", format="ICO", sizes=[(n, n) for n in (16, 24, 32, 48, 64, 128, 256)])
    public_dir = ROOT / "windows-app" / "public"
    public_dir.mkdir(parents=True, exist_ok=True)
    window_icon.resize((64, 64), Image.Resampling.LANCZOS).save(public_dir / "favicon.png", optimize=True)

    android = ROOT / "android-app" / "app" / "src" / "main" / "res"
    foreground = make_foreground(432)
    foreground.save(android / "drawable-nodpi" / "ic_launcher_foreground.png", optimize=True)
    foreground.save(android / "drawable-nodpi" / "ic_launcher_monochrome.png", optimize=True)
    make_gradient_icon(512).save(android / "drawable-nodpi" / "drscan_icon.png", optimize=True)
    for density, size in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        folder = android / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        make_gradient_icon(size).save(folder / "ic_launcher.png", optimize=True)
        make_gradient_icon(size, round_icon=True).save(folder / "ic_launcher_round.png", optimize=True)
    print(f"Generated DRScan icon assets under {ICON_DIR}")


if __name__ == "__main__":
    main()
