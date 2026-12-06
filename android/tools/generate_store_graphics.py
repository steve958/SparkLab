"""Play Store graphics from the web logo: 512 px icon and 1024x500 feature graphic.

Writes android/store/graphics/{icon-512.png, feature-graphic.png}.
Re-run after the logo changes:  python android/tools/generate_store_graphics.py
Needs Pillow. Uses the system's DejaVu/Segoe/Arial bold font if present.
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ANDROID = Path(__file__).resolve().parent.parent
ICONS = ANDROID.parent / "public" / "icons"
OUT = ANDROID / "store" / "graphics"

FONTS = [
    "C:/Windows/Fonts/segoeuib.ttf", "C:/Windows/Fonts/arialbd.ttf",
    "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", "/Library/Fonts/Arial Bold.ttf",
]


def font(size):
    for f in FONTS:
        if Path(f).exists():
            return ImageFont.truetype(f, size)
    return ImageFont.load_default()


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    # Play icon: 512x512, 32-bit PNG, full square (Play applies the mask).
    Image.open(ICONS / "icon-512.png").convert("RGBA").resize((512, 512), Image.LANCZOS).save(OUT / "icon-512.png")

    W, H = 1024, 500
    g = Image.new("RGB", (W, H))
    top, bottom = (240, 253, 244), (220, 252, 231)  # brand-green tints, like the web's lab background
    d = ImageDraw.Draw(g)
    for y in range(H):
        t = y / (H - 1)
        d.line([(0, y), (W, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)))
    # Soft atom dots in the background (element colours from the web palette).
    for x, y, r, c in [(90, 80, 26, (59, 130, 246)), (930, 420, 34, (239, 68, 68)), (840, 70, 18, (139, 92, 246)),
                       (160, 430, 20, (245, 158, 11)), (980, 210, 14, (6, 182, 212))]:
        layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(layer).ellipse([x - r, y - r, x + r, y + r], fill=c + (70,))
        g.paste(layer, (0, 0), layer)

    logo = Image.open(ICONS / "sparklab-logo.png").convert("RGBA")
    logo = logo.resize((380, 380), Image.LANCZOS)
    # The logo sits on white: blend it in with a rounded white card.
    card = Image.new("RGBA", (400, 400), (0, 0, 0, 0))
    ImageDraw.Draw(card).rounded_rectangle([0, 0, 399, 399], radius=60, fill=(255, 255, 255, 255))
    card.paste(logo, (10, 10))
    mask = Image.new("L", (400, 400), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, 399, 399], radius=60, fill=255)
    g.paste(card, (60, 50), mask)

    d = ImageDraw.Draw(g)
    d.text((510, 150), "SparkLab", font=font(96), fill=(21, 128, 61))
    d.text((514, 272), "Build atoms and molecules", font=font(38), fill=(30, 41, 59))
    d.text((514, 322), "A chemistry lab for kids 8–14", font=font(34), fill=(71, 85, 105))
    g.save(OUT / "feature-graphic.png")
    print("wrote", sorted(p.name for p in OUT.iterdir()))


if __name__ == "__main__":
    main()
