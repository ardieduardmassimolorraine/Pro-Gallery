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

# videos de ejemplo con las mismas fotos (acercándose despacio), para que la sección de videos se vea real
import subprocess, shutil
if src:
    os.makedirs("media/Videos", exist_ok=True)
    plan = [("Videos/video_1.mp4", 0, 150, 8), ("Videos/video_2.mp4", 2, 9, 24), ("Videos/video_3.mp4", 5, 12, 24),
            ("Camera/video_4.mp4", 6, 7, 24), ("Camera/video_5.mp4", 4, 10, 24)]
    for i, (name, pic, secs, fps) in enumerate(plan):
        f = "media/" + name
        zoom = f"scale=1440:2560:force_original_aspect_ratio=increase,crop=1440:2560,zoompan=z='1+0.25*on/{secs*fps}':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=1:s=720x1280:fps={fps}"
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-loop", "1", "-framerate", str(fps), "-i", src[pic % len(src)],
                        "-f", "lavfi", "-i", "sine=frequency=300", "-t", str(secs), "-vf", zoom, "-c:v", "libx264", "-preset", "veryfast",
                        "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", f], check=True)
        os.utime(f, (now - 2 * 86400 - i * 60,) * 2)
