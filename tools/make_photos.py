# cambia las imágenes de prueba por fotos de ejemplo (si están las librerías), repartidas en varios días,
# para que las capturas se vean como la galería de una persona
import os, sys, glob, time
try:
    import skimage, sklearn
    from PIL import Image, ImageEnhance, ImageOps
except ImportError:
    sys.exit(0)
s = os.path.join(os.path.dirname(skimage.__file__), "data")
k = os.path.join(os.path.dirname(sklearn.__file__), "datasets", "images")
src = [p for p in [s + "/coffee.png", s + "/chelsea.png", s + "/rocket.jpg", s + "/motorcycle_left.png",
                   s + "/hubble_deep_field.jpg", k + "/china.jpg", k + "/flower.jpg"] if os.path.exists(p)]
files = sorted(glob.glob("media/*/foto_*.jpg"), key=lambda p: int(p.split("_")[-1].split(".")[0]))
now = time.time()
for i, f in enumerate(files):
    im = Image.open(src[i % len(src)]).convert("RGB") if src else Image.open(f)
    if src:
        W, H = im.size
        z = 1 + (i // len(src)) * 0.22
        w, h = W / z, H / z
        cx, cy = 0.5 + ((i % 3) - 1) * 0.12, 0.5
        x, y = min(max(cx * W - w / 2, 0), W - w), min(max(cy * H - h / 2, 0), H - h)
        out = im.crop((int(x), int(y), int(x + w), int(y + h))).resize((1600, 1200) if i % 3 == 0 else (1200, 1600))
        if i % 4 == 1: out = ImageOps.mirror(out)
        out = ImageEnhance.Color(out).enhance(1.2)
        out.save(f, quality=88)
    # 12 de hoy, 8 de ayer, el resto de la semana pasada
    age = i * 40 if i < 12 else 86400 + i * 40 if i < 20 else 6 * 86400 + i * 40
    os.utime(f, (now - age, now - age))
for i, f in enumerate(sorted(glob.glob("media/Videos/*.mp4"))):
    os.utime(f, (now - 2 * 86400 - i * 60,) * 2)
