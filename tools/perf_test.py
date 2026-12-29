# mide cuántos cuadros se congela la app en cada acción, con miles de archivos
import subprocess, time, re, os, shutil
def adb(*a): return subprocess.run(["adb", *a], capture_output=True).stdout
def sh(c): return adb("shell", c).decode(errors="replace")
PKG = "com.progallery.app"
os.makedirs("shots", exist_ok=True)
log = []
def nodes():
    for _ in range(5):
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
        x = sh("cat /sdcard/u.xml")
        if "<node" in x: break
        time.sleep(2)
    out = []
    for n in re.findall(r"<node [^>]*>", x):
        t = re.search(r' text="([^"]*)"', n).group(1); d = re.search(r'content-desc="([^"]*)"', n).group(1)
        a, b, c, e = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        out.append((t, d, (a + c) // 2, (b + e) // 2))
    return out
def find(*labels):
    ns = nodes()
    # primero los botones (content-desc): el título "Search" del buscador no es un botón
    for t, d, x, y in reversed(ns):
        if d in labels: return x, y
    for t, d, x, y in ns:
        if t in labels: return x, y
def button(*labels):
    for t, d, x, y in reversed(nodes()):
        if d in labels: return x, y
def field():
    for t, d, x, y in nodes():
        if t.startswith(("Name", "Nombre", "Search by", "Buscar por")): return x, y
adb("root"); time.sleep(4); adb("wait-for-device")
adb("install", "-r", os.environ.get("APK", "app/build/outputs/apk/release/app-release.apk"))
# videos de sobra para medir también esa sección
os.makedirs("bulk/out/Clips", exist_ok=True)
for n in range(48):
    shutil.copy(f"media/Videos/video_{n % 3 + 1}.mp4", f"bulk/out/Clips/clip_{n:02d}.mp4")
adb("push", "bulk/out/.", "/sdcard/Pictures/")
# al reiniciar, Android escanea todo el almacenamiento (así quedan indexados los miles de archivos)
adb("reboot"); time.sleep(20); adb("wait-for-device")
while sh("getprop sys.boot_completed").strip() != "1": time.sleep(5)
time.sleep(20); adb("root"); time.sleep(4); adb("wait-for-device")
sh("input keyevent 224; wm dismiss-keyguard; input keyevent 82; svc power stayon true")
sh("settings put secure immersive_mode_confirmations confirmed")
for i in range(120):
    n = sh("content query --uri content://media/external/images/media --projection _id | wc -l").strip()
    if n.isdigit() and int(n) >= 5000: break
    time.sleep(5)
log.append(f"archivos indexados: {n}")
log.append(sh("content query --uri content://media/external/images/media --projection _id | head -2").strip())
log.append(sh("ls -R /sdcard/Pictures | wc -l").strip() + " nombres en Pictures")
for p in ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"]: sh(f"pm grant {PKG} android.permission.{p}")
time.sleep(20)
def shot(n): open(f"shots/{n}.png", "wb").write(adb("exec-out", "screencap", "-p"))
def save(): open("shots/perf.txt", "w").write("\n".join(log) + "\n")
def measure(name, action, wait=10):
    sh("logcat -c"); sh(f"dumpsys gfxinfo {PKG} reset")
    action(); time.sleep(wait)
    skipped = [int(x) for x in re.findall(r"Skipped (\d+) frames", sh("logcat -d -s Choreographer:I"))]
    g = sh(f"dumpsys gfxinfo {PKG}")
    def stat(rx):
        m = re.search(rx, g)
        return m.group(1) if m else "?"
    log.append(f"{name}: peor congelamiento {max(skipped, default=0)} cuadros, total {sum(skipped)}; "
               f"cuadros {stat(r'Total frames rendered: (\d+)')}, lentos {stat(r'Janky frames: (.*)')}, "
               f"p50 {stat(r'50th percentile: (\S+)')}, p90 {stat(r'90th percentile: (\S+)')}, p99 {stat(r'99th percentile: (\S+)')}")
    shot(f"perf_{len(log):02d}"); save()
def tap(p, name):
    if p is None:
        log.append(f"no se encontró: {name}"); shot("sin_boton"); save()
        return lambda: None
    return lambda: sh(f"input tap {p[0]} {p[1]}")
def open_app(): sh(f"am start -n {PKG}/.MainActivity")
# primera vez: pasar la guía y dejar que termine de leer las fotos; después se mide una apertura normal
open_app(); time.sleep(20)
p = find("Skip", "Saltar")
if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(10)
sh(f"am force-stop {PKG}"); time.sleep(3)
measure("abrir app", open_app, 20)
def back_home():
    for _ in range(3):
        if button("Buscar", "Search"): return
        sh("input keyevent 4"); time.sleep(3)
        if PKG not in sh("dumpsys window | grep mCurrentFocus"): open_app(); time.sleep(5)
def type_query():
    p = field()
    if p is None: log.append("no se encontró: campo de búsqueda"); return
    sh(f"input tap {p[0]} {p[1]}"); time.sleep(2); sh("input text camera")
def swipes(n, up=True, ms=200):
    a, b = (1700, 500) if up else (600, 1700)
    for _ in range(n): sh(f"input swipe 540 {a} 540 {b} {ms}")
for round_ in (1, 2):
    p = button("Buscar", "Search"); measure(f"abrir buscador ({round_})", tap(p, "buscar"), 15)
    measure(f"escribir en el buscador ({round_})", type_query, 10)
    back_home()
p = button("Videos"); measure("ir a videos", tap(p, "videos"), 12)
measure("deslizar videos", lambda: [swipes(5), swipes(5, False)], 5)
p = button("Álbumes", "Albums"); measure("ir a álbumes", tap(p, "álbumes"))
measure("deslizar álbumes", lambda: swipes(4), 4)
p = button("Galería", "Gallery"); measure("volver a galería", tap(p, "galería"))
measure("deslizar galería", lambda: swipes(8, ms=150), 4)
# saltar entre secciones una y otra vez, como al usarla de verdad
puntos = [button("Videos"), button("Álbumes", "Albums"), button("Favoritos", "Favorites"), button("Galería", "Gallery")]
def ronda():
    for _ in range(3):
        for p in puntos:
            if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(0.7)
measure("12 cambios de sección seguidos", ronda, 3)
log.append("memoria: " + " ".join(re.findall(r"TOTAL(?: PSS)?:?\s+(\d+)", sh(f"dumpsys meminfo {PKG}"))[:1]) + " KB")
# recién abierta: la primera entrada a cada sección
sh(f"am force-stop {PKG}"); time.sleep(3); open_app(); time.sleep(12)
for nombre, p in zip(("videos", "álbumes", "favoritos"), puntos):
    measure(f"primera entrada a {nombre}", tap(p, nombre), 5)
p = button("Ajustes", "Settings"); measure("abrir ajustes", tap(p, "ajustes"))
save()
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
