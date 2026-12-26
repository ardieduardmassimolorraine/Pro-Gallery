# recorre la app en el emulador como lo haría una persona y guarda capturas y un registro
import subprocess, time, os, re
def adb(*a):
    return subprocess.run(["adb", *a], capture_output=True).stdout
def sh(c): return adb("shell", c).decode(errors="replace")
os.makedirs("shots", exist_ok=True)
log = []
def note(x): log.append(str(x)); open("shots/log.txt", "w").write("\n".join(log) + "\n")
def shot(n): open(f"shots/{n}.png", "wb").write(adb("exec-out", "screencap", "-p"))
def tap(x, y, w=2.5): sh(f"input tap {x} {y}"); time.sleep(w)
def swipe(x1, y1, x2, y2, ms=250, w=2): sh(f"input swipe {x1} {y1} {x2} {y2} {ms}"); time.sleep(w)
def during_swipe(name, x1, y1, x2, y2, ms=5000):
    """captura mientras el dedo sigue apoyado (para ver colores y barras)"""
    p = subprocess.Popen(["adb", "shell", f"input swipe {x1} {y1} {x2} {y2} {ms}"])
    time.sleep(ms / 1000 * 0.75); shot(name); p.wait(); time.sleep(2)
PKG = "com.progallery.app"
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
def find(label, prefix=False, has=False):
    for t, d, x, y in nodes():
        if t == label or d == label or (prefix and (t.startswith(label) or d.startswith(label))) or (has and (label in t or label in d)):
            return x, y
    return None
def texts(part): return [t or d for t, d, x, y in nodes() if part in t or part in d]
def click(label, w=2.5, prefix=False, has=False):
    p = find(label, prefix, has)
    note(f"toque {label}: {p}")
    if p: tap(*p, w)
    return p
def seccion(nombre, w=2.5):
    """toca la sección de la barra de abajo (no una carpeta que se llame igual)"""
    p = next(((x, y) for t, d, x, y in reversed(nodes()) if d == nombre), None)
    note(f"sección {nombre}: {p}")
    if p: tap(*p, w)
def back(w=2): sh("input keyevent 4"); time.sleep(w)
def start(): sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(8)
def fresh(): sh(f"am force-stop {PKG}"); start()
def alive(tag):
    ok = PKG in sh("dumpsys window | grep mCurrentFocus")
    note(f"[{tag}] en primer plano: {ok}")
    if not ok: start()

adb("install", "-r", "app/build/outputs/apk/release/app-release.apk")
adb("push", "media/.", "/sdcard/Pictures/")
for root, _, files in os.walk("media"):
    for f in files:
        p = "/sdcard/Pictures/" + os.path.relpath(os.path.join(root, f), "media")
        sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{p}")
for p in ["READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"]:
    sh(f"pm grant {PKG} android.permission.{p}")
# el aviso de Android "pantalla completa" tapa la app la primera vez
sh("settings put secure immersive_mode_confirmations confirmed")
time.sleep(5); adb("logcat", "-c")
V, T = "/sdcard/.ProGalleryVault", "/sdcard/.ProGalleryTrash"
def ls(d): return sorted(x for x in sh(f"ls {d}").split() if x.endswith((".jpg", ".mp4")))
def total(): return len(sh("find /sdcard/Pictures -type f -name '*.jpg'").split())
def hold(label="foto_"):
    p = find(label, True)
    note(f"mantener {label}: {p}")
    if p: swipe(p[0], p[1], p[0], p[1], 900)

def t_inicio():
    start(); shot("01_inicio")
    note(f"titulo: {texts('PRO GALLERY')} carpetas arriba: {texts('folder ')}")
    note(f"botones de la portada: {[find(b) is not None for b in ('Search', 'Organize', 'View', 'Settings')]}")
    for i in range(4): swipe(540, 1700, 540, 500, 180, 0.6)
    for i in range(5): swipe(540, 600, 540, 1800, 180, 0.6)
    time.sleep(2)

def t_foto():
    fresh(); click("foto_", 4, True); shot("02_foto"); alive("abrir foto")
    a = texts("/3"); swipe(900, 1100, 120, 1100, 200); b = texts("/3")
    note(f"deslizar en foto: {a} -> {b}")
    click("More"); shot("03_mas"); back(); back(); alive("tras mas")

def t_video():
    fresh(); seccion("Videos"); shot("04_videos")
    click("video_", 5, True); alive("abrir video"); shot("05_video_limpio")
    note(f"video sin barra al abrir: {find('Share') is None}")
    tap(540, 700, 1.2); shot("06_video_controles")
    note(f"controles al tocar: share={find('Share')} rotar={find('Rotate')}")
    fresh(); seccion("Videos"); click("video_", 4, True)
    a = None
    tap(540, 700, 1); a = texts("/"); back(); click("video_", 4, True)
    swipe(950, 700, 100, 700, 200, 3); tap(540, 700, 1); b = texts("/")
    note(f"deslizar en video: {a[:1]} -> {b[:1]}")
    during_swipe("07_brillo", 200, 1400, 200, 800)
    during_swipe("08_volumen", 880, 1400, 880, 900)
    tap(540, 500, 1)
    if find("Rotate") is None: tap(540, 500, 1)
    click("Rotate", 4); shot("09_horizontal"); tap(1100, 400, 1.2); shot("10_horizontal_controles")
    back(3); alive("volver de video")
    note(f"un atras sale del video: {find('Rotate') is None and find('Search') is not None}")

def t_albumes():
    fresh(); seccion("Albums"); shot("11_albumes")
    click("View"); shot("12_albumes_vista"); click("3"); back(); shot("13_albumes_3")
    p = find("album Vacaciones"); note(f"album: {p}")
    if p: swipe(p[0], p[1], p[0], p[1], 900)
    shot("14_album_menu")
    n0 = total()
    click("Hide folder in the vault"); click("Hide", 5)
    note(f"ocultar carpeta: en boveda {len(ls(V))}, fotos {n0}->{total()}")
    seccion("Vault", 3); shot("15_boveda")
    click("foto_", 1, True); back()
    hold(); click("Select all"); click("Restore", 6)
    note(f"restaurar carpeta: en boveda {len(ls(V))}, fotos {total()} de {n0}")

def t_boveda():
    fresh(); n0 = total()
    seccion("Vault"); shot("16_boveda_vacia")
    click("Add photos and videos"); shot("17_elegir")
    fotos = [(x, y) for t, d, x, y in nodes() if d.startswith("foto_")]
    for p in fotos[:2]: tap(*p, 1)
    shot("18_elegidas"); click("Hide 2", 5)
    note(f"agregar a boveda: en boveda {len(ls(V))}, fotos {n0}->{total()}")
    shot("19_boveda_llena"); hold(); click("Select all"); click("Restore", 6)
    note(f"restaurar: en boveda {len(ls(V))}, fotos {total()} de {n0}")

def t_buscar():
    fresh(); click("Search"); shot("20_buscar")
    tap(540, 200, 1.5); shot("20b_teclado"); sh("input text vacaciones"); time.sleep(3); shot("21_resultados")
    note(f"resultados: {texts('results')}")
    back(); back(); alive("tras buscar")
    if find("Search") is None: back()
    click("Search"); shot("21b_otra_vez"); note(f"buscador limpio al volver: {not texts('vacaciones')}"); back()

def t_organizar():
    fresh(); n0 = total()
    click("Organize", 5); shot("22_organizar")
    note(f"video reproduciendo en organizar: {find('Pause') is not None} {texts('left')}")
    during_swipe("23_rojo", 850, 800, 250, 800)
    during_swipe("24_verde", 250, 800, 850, 800)
    note(f"tras deslizar: {texts('left')}")
    p = find("Camera"); note(f"carpeta: {p}")
    if p: swipe(p[0], p[1] - 40, p[0], p[1] - 40, 900)
    shot("25_fijar"); click("Pin first"); shot("26_fijada")
    back(); click("Keep them", 3); alive("tras organizar")

def t_ajustes():
    fresh(); click("Settings"); shot("27_ajustes")
    click("Español", 3); shot("28_ajustes_es"); back(); shot("29_inicio_es")
    click("Ajustes"); click("English", 3)
    for _ in range(5): swipe(540, 1900, 540, 300, 200, 0.5)
    time.sleep(1); shot("30_pie")
    note(f"pie: {texts('Atlas')} {texts('Version')}")
    for _ in range(6): swipe(540, 500, 540, 2000, 200, 0.5)
    click("See the biggest files", 3, has=True); shot("31_pesados")
    click("Folders"); shot("32_carpetas_peso"); back(); back()

def t_vistas():
    fresh(); click("View"); shot("33_vista"); click("Mosaic"); back(); shot("34_mosaico")
    click("View"); click("List"); back(); shot("35_lista")
    click("View"); click("Grid"); back()
    click("foto_", 4, True); click("Edit", 5); alive("editor"); shot("36_editor"); back(); back(); alive("tras editor")
    swipe(900, 1700, 150, 1700, 200, 3); shot("37_deslizar_seccion")
    note(f"deslizar cambia de seccion: {texts(' videos')}")
    fresh(); click("View"); click("Cinema"); back(); shot("37b_cine")
    for i in range(2): swipe(540, 1700, 540, 600, 400, 1)
    shot("37c_cine_abajo")

def t_papelera():
    fresh(); n0 = total()
    hold(); click("Delete", 5); note(f"eliminar: en papelera {len(ls(T))}, fotos {total()} de {n0}")
    click("Settings", 3)
    for _ in range(3): swipe(540, 1900, 540, 400, 250, 0.8)
    click("Trash", 4); shot("38_papelera")
    hold(); click("Restore", 5); note(f"restaurar papelera: en papelera {len(ls(T))}, fotos {total()} de {n0}")

def t_p30():
    # mismo ancho en puntos que un P30 lite (360dp): el título y las tarjetas deben caber
    sh("wm density 480"); fresh(); shot("41_p30_inicio")
    note(f"titulo entero a 360dp: {find('PRO GALLERY') is not None}; botones {[find(b) is not None for b in ('Search', 'Organize', 'View', 'Settings')]}")
    click("folder ", 3, True); shot("42_p30_carpeta"); back()
    seccion("Albums"); shot("43_p30_albumes")
    seccion("Favorites"); shot("44_p30_favoritos")
    sh("wm density reset")
    sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{PKG}"); time.sleep(5); shot("45_icono")

def fotos_en_pantalla(): return [(d, x, y) for t, d, x, y in nodes() if d.startswith("foto_")]
def en(carpeta): return len([x for x in sh(f"ls /sdcard/Pictures/{carpeta}").split() if x.endswith(".jpg")])

def t_portada():
    fresh(); shot("50_portada")
    tap(540, 500, 3); shot("51_portada_abierta")
    note(f"tocar la foto grande la abre: {find('Search') is None}")
    back(); alive("tras portada")
    swipe(540, 1700, 540, 700, 500, 2); shot("52_bajando")
    fresh(); p = find("folder ", True)
    if p: swipe(p[0], p[1], p[0], p[1], 900)
    shot("53_menu_carpeta")
    note(f"mantener carpeta abre opciones: {find('Pin to the top') is not None or find('Unpin') is not None}")
    click("Pin to the top"); shot("54_carpeta_fijada")

def numero(d): return int(d.split("_")[1].split(".")[0])

def t_seleccion():
    fresh(); swipe(540, 1600, 540, 900, 700, 2)
    v = [p for p in fotos_en_pantalla() if 300 < p[2] < 1800]
    v.sort(key=lambda p: numero(p[0]))
    note(f"fotos visibles: {[(d, x, y) for d, x, y in v]}")
    a, b = v[0], v[-1]
    # mantener y arrastrar el dedo por varias fotos
    sh(f"input draganddrop {a[1]} {a[2]} {b[1]} {b[2]} 2500"); time.sleep(3); shot("55_arrastrando")
    note(f"seleccion arrastrando de {a[0]} a {b[0]} (esperadas {numero(b[0]) - numero(a[0]) + 1}): {texts('selected')}")
    # ya eligiendo, deslizar de lado sobre una elegida la desmarca
    w = [p for p in fotos_en_pantalla() if 500 < p[2] < 1500 and numero(a[0]) <= numero(p[0]) <= numero(b[0])]
    if w:
        d, x, y = w[0]
        swipe(x, y, x + 200 if x < 540 else x - 200, y, 500, 2); shot("56_desmarcar")
        note(f"tras deslizar de lado sobre {d}: {texts('selected')}")
    click("Cancel")
    fresh(); f = fotos_en_pantalla()[1:]
    n0, v0 = total(), en("Vacaciones")
    origen = [d for d, x, y in f if int(d.split("_")[1].split(".")[0]) % 8 in (1, 2, 3, 4)][:2]
    pts = [(x, y) for d, x, y in f if d in origen]
    if pts:
        swipe(pts[0][0], pts[0][1], pts[0][0], pts[0][1], 900)
        for p in pts[1:]: tap(*p, 1)
    shot("57_panel"); note(f"elegidas {origen}: {texts('selected')} carpetas en el panel: {texts('move to ')}")
    click("move to Vacaciones"); shot("58_confirmar"); click("Move", 5)
    note(f"mover desde el panel: Vacaciones {v0}->{en('Vacaciones')}, fotos {n0}->{total()}")

def t_editor():
    fresh(); n0 = total()
    click("foto_", 4, True); click("Edit", 5); shot("60_editor")
    click("Auto enhance", 4); shot("61_auto")
    click("Draw"); click("Pixelate", 1.5); swipe(350, 800, 750, 800, 700, 3); shot("62_pixelar")
    click("Text"); click("❤️", 3); shot("63_sticker")
    click("Frame"); click("Polaroid", 4); shot("64_marco")
    click("Filters"); click("Golden", 3); shot("65_filtro")
    click("Save", 1); shot("65b_guardando"); time.sleep(12); shot("66_guardado")
    note(f"avisos al guardar: {sh('logcat -d -s ProGallery AndroidRuntime:E | tail -30')}")
    note(f"guardar copia editada: fotos {n0}->{total()} {sh('find /sdcard/Pictures -name *_edit*').split()}")

def t_ancho():
    # un video ancho (16:9), como los grabados en horizontal: debe llenar la pantalla al girar
    os.system("ffmpeg -loglevel error -y -f lavfi -i testsrc=size=1280x720:rate=30:duration=30 -pix_fmt yuv420p video_ancho.mp4")
    adb("push", "video_ancho.mp4", "/sdcard/Pictures/Videos/video_ancho.mp4")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Videos/video_ancho.mp4")
    time.sleep(3); fresh(); seccion("Videos"); click("video_ancho", 4, True); shot("39_ancho_vertical")
    tap(540, 500, 1)
    if find("Rotate") is None: tap(540, 500, 1)
    if find("Rotate") is None: tap(540, 500, 0.3)
    click("Rotate", 2); time.sleep(5); shot("40_ancho_horizontal")
    back(3); alive("tras video ancho")

for test in [t_inicio, t_portada, t_foto, t_video, t_albumes, t_boveda, t_buscar, t_organizar, t_ajustes, t_vistas, t_papelera, t_seleccion, t_editor, t_ancho, t_p30]:
    note(f"=== {test.__name__}")
    try: test()
    except Exception as e: note(f"ERROR en la prueba {test.__name__}: {e!r}")
note(sh("find /sdcard/Pictures -type f | sort"))
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
