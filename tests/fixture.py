"""Общий кадр из 12 примеров. Запуск из корня с Pillow."""
from PIL import Image, ImageOps
from functional import DEMO


def group():
    canvas = Image.new("RGB", (1600, 1200), "white")
    for i in range(12):
        with Image.open(DEMO / f"{i+1:02}.png") as source:
            tile = ImageOps.contain(source.convert("RGBA"), (360, 360))
            canvas.paste(tile, (400 * (i % 4) + 20, 400 * (i // 4) + 20), tile)
    return canvas


if __name__ == "__main__":
    group().save(".codex/tmp/group.png")
