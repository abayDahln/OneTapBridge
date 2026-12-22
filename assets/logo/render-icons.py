# Generates OneTap Bridge launcher icons (webp per density + round variants + 512 store icon).
# Matches the vector adaptive-icon design in res/drawable/ic_launcher_{background,foreground}.xml.
# Requires: Pillow (PIL).  Usage: python assets/logo/render-icons.py
import math
import os
from PIL import Image, ImageDraw

RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "src", "main", "res")
LOGO_DIR = os.path.dirname(os.path.abspath(__file__))

# Adaptive icon safe-zone: content occupies the inner ~66/108 of the canvas.
SAFE = 66.0 / 108.0


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def draw_icon(size, round_icon=False):
    """Render the OneTap Bridge icon at `size` px. Supersample x4 for smooth edges."""
    S = size * 4
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # Background: purple rounded square (or circle for round icons).
    bg = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bg)
    # vertical gradient purple
    for y in range(S):
        bd.line([(0, y), (S, y)], fill=lerp((0x6D, 0x3F, 0xE0), (0x45, 0x27, 0xA0), y / S))
    if round_icon:
        mask = Image.new("L", (S, S), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, S - 1, S - 1], fill=255)
    else:
        mask = Image.new("L", (S, S), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.1875), fill=255)
    img.paste(bg, (0, 0), mask)

    # Content is drawn into the inner safe zone.
    pad = (1.0 - SAFE) / 2.0 * S
    inner = S - 2 * pad

    def px(u):
        """Map 0..1 (safe-zone coords) to canvas pixels."""
        return pad + u * inner

    white = (255, 255, 255)

    # Bridge signal waves: 4 arcs (2 left, 2 right) around the button center.
    cx, cy = 0.5, 0.5
    stroke = int(inner * 0.048)
    for (radius, alpha, sign) in [(0.20, 230, -1), (0.30, 150, -1),
                                   (0.20, 230, 1), (0.30, 150, 1)]:
        r = radius * inner
        # vertical-ish arc on the left (sign<0) or right (sign>0)
        bbox = [px(cx) + sign * r - r + (0 if sign < 0 else 0), px(cy) - r, 0, 0]
        # Build bbox explicitly
        x0 = px(cx) - r if sign < 0 else px(cx)   # not used; use direct arc below
        # Draw arc using a transparent overlay then composite with alpha.
        overlay = Image.new("RGBA", (S, S), (0, 0, 0, 0))
        od = ImageDraw.Draw(overlay)
        p = px(cx) + sign * (r * 0.55)
        box = [p - r, px(cy) - r, p + r, px(cy) + r]
        if sign < 0:
            start, end = 140, 220   # left-facing arc
        else:
            start, end = -40, 40    # right-facing arc
        od.arc(box, start=start, end=end, fill=(255, 255, 255, alpha), width=stroke)
        img.alpha_composite(overlay)

    # Orange One-Tap button (tall, narrow vertical pill), centered.
    # Real button proportions: width:height ≈ 1:2.7 (narrow and tall).
    bw, bh = 0.20 * inner, 0.62 * inner
    bx0, by0 = px(cx) - bw / 2, px(cy) - bh / 2
    # gradient orange pill via mask
    pill = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pill)
    for y in range(int(by0), int(by0 + bh) + 1):
        t = (y - by0) / bh
        pd.line([(bx0, y), (bx0 + bw, y)], fill=lerp((0xFF, 0xB7, 0x4D), (0xF5, 0x7C, 0x00), t))
    pills = Image.new("L", (S, S), 0)
    radii = int(bw * 0.32)
    ImageDraw.Draw(pills).rounded_rectangle([bx0, by0, bx0 + bw, by0 + bh], radius=radii, fill=255)
    img.paste(pill, (0, 0), pills)

    # Highlight on the button.
    hx0 = bx0 + bw * 0.32
    hy0 = by0 + bh * 0.10
    hw, hh = bw * 0.16, bh * 0.22
    hl = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    ImageDraw.Draw(hl).rounded_rectangle([hx0, hy0, hx0 + hw, hy0 + hh],
                                         radius=int(hw / 2), fill=(255, 255, 255, 130))
    img.alpha_composite(hl)

    return img.resize((size, size), Image.LANCZOS)


DENSITIES = {
    "mipmap-mdpi": 48,
    "mipmap-hdpi": 72,
    "mipmap-xhdpi": 96,
    "mipmap-xxhdpi": 144,
    "mipmap-xxxhdpi": 192,
}

for folder, size in DENSITIES.items():
    out_dir = os.path.join(RES, folder)
    os.makedirs(out_dir, exist_ok=True)
    draw_icon(size, round_icon=False).save(os.path.join(out_dir, "ic_launcher.webp"), "WEBP", lossless=True)
    draw_icon(size, round_icon=True).save(os.path.join(out_dir, "ic_launcher_round.webp"), "WEBP", lossless=True)
    print("wrote", folder, size)

draw_icon(512, round_icon=False).save(os.path.join(LOGO_DIR, "play-store-icon-512.png"), "PNG")
print("wrote play-store-icon-512.png")
