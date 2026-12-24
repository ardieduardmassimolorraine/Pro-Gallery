# miles de fotos pequeñas repartidas en carpetas y meses, como en un teléfono con años de uso
import os, shutil, subprocess, time, random
os.makedirs("bulk/seed", exist_ok=True)
for i in range(6):
    subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-f", "lavfi", "-i", "testsrc2=size=480x640", "-vf", f"hue=h={i*60}", "-frames:v", "1", f"bulk/seed/{i}.jpg"], check=True)
random.seed(7)
dirs = ["Camera", "WhatsApp Images", "Screenshots", "Trips", "Family", "Work", "Downloads", "Memes"]
now = time.time()
for n in range(5000):
    d = "bulk/out/" + dirs[n % len(dirs)]
    os.makedirs(d, exist_ok=True)
    p = f"{d}/IMG_{n:05d}.jpg"
    shutil.copy(f"bulk/seed/{n % 6}.jpg", p)
    t = now - random.random() * 900 * 86400
    os.utime(p, (t, t))
