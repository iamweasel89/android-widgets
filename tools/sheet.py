"""One sheet of all the faces of the widget, over a dark wallpaper and a light one. python tools/sheet.py folder-with-faces out.png"""
import sys
from pathlib import Path

from PIL import Image

folder, out = Path(sys.argv[1]), sys.argv[2]
faces = [Image.open(path).convert("RGBA") for path in sorted(folder.glob("*.png"))]
GAP, COLUMNS = 40, 3
wide = max(face.width for face in faces)
rows = [faces[i:i + COLUMNS] for i in range(0, len(faces), COLUMNS)]
size = (COLUMNS * (wide + GAP) + GAP, sum(max(f.height for f in row) + GAP for row in rows) + GAP)
sheet = Image.new("RGB", (size[0], size[1] * 2))
for half, wallpaper in enumerate(["#20262c", "#dfe5ea"]):
    page = Image.new("RGBA", size, wallpaper)
    y = GAP
    for row in rows:
        for i, face in enumerate(row):
            page.alpha_composite(face, (GAP + i * (wide + GAP), y))
        y += max(f.height for f in row) + GAP
    sheet.paste(page.convert("RGB"), (0, size[1] * half))
sheet.save(out)
