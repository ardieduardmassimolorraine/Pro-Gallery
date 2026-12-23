import subprocess, time, os
def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True).stdout
def sh(c): return adb("shell", c).decode(errors="replace")
os.makedirs("shots", exist_ok=True)
def shot(n):
    open(f"shots/{n}.png", "wb").write(adb("exec-out", "screencap", "-p"))
def tap(x, y, w=2.5):
    sh(f"input tap {x} {y}"); time.sleep(w)
PKG = "com.progallery.app"
adb("install", "-r", "app/build/outputs/apk/release/app-release.apk")
adb("push", "media/.", "/sdcard/Pictures/")
for root, _, files in os.walk("media"):
    for f in files:
        p = "/sdcard/Pictures/" + os.path.relpath(os.path.join(root, f), "media")
        sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{p}")
for p in ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"]:
    sh(f"pm grant {PKG} android.permission.{p}")
time.sleep(5); adb("logcat", "-c")
def start():
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(8)
import re
def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml")
        x = sh("cat /sdcard/u.xml")
        if "<node" in x: break
        time.sleep(1.5)
    out = []
    for n in re.findall(r"<node [^>]*>", x):
        t = re.search(r' text="([^"]*)"', n).group(1); d = re.search(r'content-desc="([^"]*)"', n).group(1)
        a, b, c, e = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
        out.append((t, d, (a + c) // 2, (b + e) // 2))
    return out
log = []
def find(label, prefix=False):
    for t, d, x, y in nodes():
        if t == label or d == label or (prefix and (t.startswith(label) or d.startswith(label))):
            return x, y
    return None
def click(label, w=2.5, prefix=False):
    p = find(label, prefix)
    log.append(f"{label}: {p}")
    if p: tap(*p, w)
    return p
def back(w=2): sh("input keyevent 4"); time.sleep(w)
def alive(tag):
    ok = PKG in sh("dumpsys window | grep mCurrentFocus")
    log.append(f"[{tag}] en primer plano: {ok}")
    if not ok: start()

start(); shot("01_inicio")
for i in range(5): sh("input swipe 540 1700 540 500 180"); time.sleep(0.6)
for i in range(5): sh("input swipe 540 600 540 1800 180"); time.sleep(0.6)
time.sleep(2)
click("foto_", 4, True); shot("02_foto"); alive("abrir foto")
sh("input swipe 900 1100 150 1100 200"); time.sleep(2); click("Más"); shot("03_mas"); back(); back(); alive("tras mas")
click("Videos"); time.sleep(2); shot("04_videos")
click("video_", 5, True); alive("abrir video"); shot("05_video"); back()
log.append("un solo atras sale del video: " + str(find("Enviar") is None))
alive("volver"); click("Álbumes"); shot("06_albumes")
click("Buscar"); shot("07_buscar"); sh("input text vacaciones"); time.sleep(3); shot("08_resultados"); back(); back(); alive("tras buscar")
click("Galería", 2); click("Vista"); shot("09_vista"); click("Mosaico"); back(); shot("10_mosaico")
click("Organizar", 4); shot("11_organizar")
f = find("Nueva")
if f:
    before = find("Organizar")
    log.append("antes: " + str([t for t, d, x, y in nodes() if "por revisar" in t]))
    sh(f"input swipe 540 900 {f[0] + 230} {f[1] - 40} 1200"); time.sleep(3); shot("12_arrastrado")
    log.append("tras arrastrar: " + str([t for t, d, x, y in nodes() if "por revisar" in t]))
    tap(f[0] + 460, f[1], 3); shot("13_tocado")
back(); alive("tras organizar")
click("Ajustes"); shot("14_ajustes"); back()
click("Vista"); click("Lista"); back(); shot("15_lista")
click("foto_", 4, True); click("Editar", 4); alive("editor"); shot("16_editor"); back(); back(); alive("tras editor")
click("Vista"); click("Cuadrícula"); back()
p = find("foto_", True)
if p: sh(f"input swipe {p[0]} {p[1]} {p[0]} {p[1]} 900"); time.sleep(2); shot("17_seleccion")
sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{PKG}"); time.sleep(3); shot("18_icono")
start()
for _ in range(2): sh("input swipe 540 1600 540 700 200"); time.sleep(1)
shot("19_desplazado")
def ls(d): return sorted(x for x in sh(f"ls {d}").split() if x.endswith((".jpg", ".mp4")))
def total(): return len(sh("find /sdcard/Pictures -type f -name '*.jpg'").split())
def hold():
    p = find("foto_", True)
    log.append(f"mantener foto: {p}")
    if p: sh(f"input swipe {p[0]} {p[1]} {p[0]} {p[1]} 900"); time.sleep(2)
def fresh(): sh(f"am force-stop {PKG}"); start()
V, T = "/sdcard/.ProGalleryVault", "/sdcard/.ProGalleryTrash"
fresh(); n0 = total()
hold(); click("Ocultar", 4); log.append(f"ocultar: en boveda {len(ls(V))}, fotos {n0}->{total()}")
click("Bóveda", 4); shot("20_boveda"); hold(); click("Restaurar", 4); log.append(f"restaurar boveda: en boveda {len(ls(V))}, fotos {total()} de {n0}")
fresh(); hold(); click("Eliminar", 4); log.append(f"eliminar: en papelera {len(ls(T))}, fotos {total()} de {n0}")
click("Ajustes", 3); sh("input swipe 540 1800 540 500 300"); time.sleep(2); click("Papelera", 4); shot("21_papelera")
hold(); click("Restaurar", 4); log.append(f"restaurar papelera: en papelera {len(ls(T))}, fotos {total()} de {n0}")
open("shots/log.txt", "w").write("\n".join(map(str, log)) + "\n" + sh("find /sdcard/Pictures -type f | sort"))
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
