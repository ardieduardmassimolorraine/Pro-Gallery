# Prueba el programa de revelado (el mismo del teléfono) en el navegador, con fotos de ejemplo:
#   python3 tools/looks/harness.py salida.png
import base64, io, json, os, sys
import numpy as np
from PIL import Image, ImageDraw
import skimage
from playwright.sync_api import sync_playwright
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from looks import LOOKS
SHADER = open(os.path.join(HERE, "../../app/src/main/assets/develop.glsl")).read()
JS = open(os.path.join(HERE, "harness.js")).read()

def photo(path, side=360):
    im = Image.open(path).convert("RGB")
    s = min(im.size)
    im = im.crop(((im.width - s) // 2, (im.height - s) // 2, (im.width + s) // 2, (im.height + s) // 2)).resize((side, side), Image.LANCZOS)
    b = io.BytesIO(); im.save(b, "PNG")
    return "data:image/png;base64," + base64.b64encode(b.getvalue()).decode()

def run(jobs, photos):
    with sync_playwright() as p:
        br = p.chromium.launch(args=["--use-gl=swiftshader", "--enable-unsafe-swiftshader", "--ignore-gpu-blocklist"])
        pg = br.new_page()
        pg.on("console", lambda m: print("js:", m.text))
        pg.set_content("<canvas id=c></canvas><script>" + JS + "</script>")
        out = pg.evaluate("([shader, photos, jobs]) => run(shader, photos, jobs)", [SHADER, photos, jobs])
        br.close()
    return [[Image.open(io.BytesIO(base64.b64decode(u.split(",")[1]))) for u in row] for row in out]

def sheet(rows, labels, cell, path, per_row=None):
    cells = [(img, lab) for lab, row in zip(labels, rows) for img in row]
    w = per_row or len(rows[0])
    h = (len(cells) + w - 1) // w
    out = Image.new("RGB", (w * cell, h * (cell + 16)), "white")
    d = ImageDraw.Draw(out)
    for i, (img, lab) in enumerate(cells):
        x, y = (i % w) * cell, (i // w) * (cell + 16)
        out.paste(img.resize((cell, cell)), (x, y + 16)); d.text((x + 3, y + 2), lab, fill="black")
    out.save(path)

data = os.path.join(os.path.dirname(skimage.__file__), "data")
PHOTOS = [data + "/astronaut.png", data + "/coffee.png", data + "/rocket.jpg"]

if __name__ == "__main__":
    what = sys.argv[2] if len(sys.argv) > 2 else "looks"
    pics = [photo(p) for p in PHOTOS]
    if what == "looks":
        jobs = [dict(look=l, amt=1.0) for l in LOOKS]
        rows = run(jobs, pics)
        sheet(rows, [l["es"] for l in LOOKS], 200, sys.argv[1], per_row=9)
    else:
        names = ["brightness", "exposure", "contrast", "highlights", "shadows", "whites", "blacks", "warmth", "tint", "saturation", "clarity", "structure", "fade"]
        jobs, labels = [], []
        for n in names:
            for v in (-100, -60, 0, 60, 100):
                jobs.append(dict(adj={n: v})); labels.append(f"{n} {v}")
        rows = run(jobs, pics[:1])
        sheet(rows, labels, 180, sys.argv[1], per_row=10)
