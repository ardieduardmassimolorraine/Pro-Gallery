# mide cuántos cuadros se congela la app en cada acción, con miles de archivos
import subprocess, time, re, os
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
    for t, d, x, y in nodes():
        if t in labels or d in labels: return x, y
adb("root"); time.sleep(4); adb("wait-for-device")
adb("install", "-r", os.environ.get("APK", "app/build/outputs/apk/release/app-release.apk"))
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
    sh("logcat -c"); action(); time.sleep(wait)
    s = [int(x) for x in re.findall(r"Skipped (\d+) frames", sh("logcat -d -s Choreographer:I"))]
    log.append(f"{name}: peor congelamiento {max(s, default=0)} cuadros, total {sum(s)}")
    shot(f"perf_{len(log):02d}"); save()
def tap(p):
    if p is None:
        log.append("no se encontró el botón"); shot("sin_boton"); save()
        return lambda: None
    return lambda: sh(f"input tap {p[0]} {p[1]}")
measure("abrir app", lambda: sh(f"am start -n {PKG}/.MainActivity"), 20)
# la guía de la primera vez
p = find("Skip", "Saltar")
if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(8)
def volver_al_inicio():
    for _ in range(3):
        if find("Buscar", "Search"): return
        sh("input keyevent 4"); time.sleep(3)
        if PKG not in sh("dumpsys window | grep mCurrentFocus"): sh(f"am start -n {PKG}/.MainActivity"); time.sleep(5)
for round_ in (1, 2):
    p = find("Buscar", "Search"); measure(f"abrir buscador ({round_})", tap(p), 15)
    measure(f"escribir en el buscador ({round_})", lambda: [sh("input tap 540 200"), time.sleep(2), sh("input text camera")], 10)
    volver_al_inicio()
p = find("Álbumes", "Albums"); measure("ir a álbumes", tap(p))
measure("deslizar álbumes", lambda: [sh("input swipe 540 1700 540 500 200") for _ in range(4)], 4)
p = find("Galería", "Gallery", "Photos"); measure("volver a galería", tap(p))
measure("deslizar galería", lambda: [sh("input swipe 540 1700 540 400 150") for _ in range(8)], 4)
p = find("Ajustes", "Settings"); measure("abrir ajustes", tap(p))
save()
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
