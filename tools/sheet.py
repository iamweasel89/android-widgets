"""One sheet of all the faces of the widget, to be looked at together. python tools/sheet.py folder-with-faces out.png"""
import sys
from pathlib import Path

from PIL import Image

folder, out = Path(sys.argv[1]), sys.argv[2]
names = ["usual", "stopped", "no-shizuku", "closed", "nothing-yet", "small", "tall"]
faces = [Image.open(folder / f"{name}.png").convert("RGBA") for name in names]
GAP, COLUMNS = 40, 2
wide = max(face.width for face in faces)
rows = [faces[i:i + COLUMNS] for i in range(0, len(faces), COLUMNS)]
page = Image.new("RGBA", (COLUMNS * (wide + GAP) + GAP, sum(max(f.height for f in row) + GAP for row in rows) + GAP), "#4a5560")
y = GAP
for row in rows:
    for i, face in enumerate(row):
        page.alpha_composite(face, (GAP + i * (wide + GAP), y))
    y += max(f.height for f in row) + GAP
page.convert("RGB").save(out)
