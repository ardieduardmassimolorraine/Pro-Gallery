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
        if (x, y) == (0, 0): continue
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
def start():
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(8)
    if find("Skip"): click("Skip", 3)
def fresh(): sh(f"am force-stop {PKG}"); start()
def mantener(label, **kw):
    p = find(label, **kw)
    note(f"mantener {label}: {p}")
    if p: swipe(p[0], p[1], p[0], p[1], 900)
    return p
def tocar_buscador():
    p = find("Name, folder", True) or find("Nombre, carpeta", True)
    note(f"campo de busqueda: {p}")
    if p: tap(*p, 1.5)
def escribir(campo, texto):
    if click(campo, 1.5): sh(f"input text {texto}"); time.sleep(1.5)
def crear_pin(boton):
    """pantalla o diálogo para crear el PIN de la bóveda"""
    campo = "New PIN (4 to 8 digits)" if find("New PIN (4 to 8 digits)") else "4 to 8 digits"
    escribir(campo, "1234"); escribir("Repeat the PIN", "1234")
    if find(boton) is None: back()
    click(boton, 4)
def abrir_boveda():
    mantener("Pro Gallery")
    time.sleep(1.5)
def entrar_boveda():
    abrir_boveda()
    if find("Create your vault PIN"): crear_pin("Create and enter")
    else:
        escribir("PIN", "1234")
        if find("Unlock") is None: back()
        click("Unlock", 3)
def bajar(label, w=3):
    """baja por una pantalla hasta ver el botón y lo toca"""
    for _ in range(8):
        p = find(label)
        if p and 100 < p[1] < 2100: break
        swipe(540, 1800, 540, 900, 500, 0.8)
    return click(label, w)
def archivo(ruta): return sh(f"ls {ruta} 2>/dev/null").split()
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
# el mismo ancho en puntos que un P30 lite (360dp): así se prueba todo como en el teléfono
sh("wm density 480")
time.sleep(5); adb("logcat", "-c")

def pantalla_tactil():
    """el dispositivo táctil del emulador y sus valores máximos, para poder usar dos dedos"""
    dev = None
    info = sh("getevent -pl")
    for bloque in info.split("add device")[1:]:
        if "ABS_MT_POSITION_X" in bloque:
            dev = re.search(r"(/dev/input/event\d+)", bloque).group(1)
            mx = int(re.search(r"ABS_MT_POSITION_X.*?max (\d+)", bloque).group(1))
            my = int(re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", bloque).group(1))
            return dev, mx, my
    return None

def pellizco(x, y, desde, hasta, giro=0.0, pasos=10):
    """dos dedos alrededor de (x, y) que pasan de estar a [desde] píxeles a [hasta], girando [giro] grados"""
    import math
    t = pantalla_tactil()
    note(f"pantalla táctil: {t}")
    if not t: return
    dev, mx, my = t
    ancho, alto = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    orden = []
    def ev(a, b, c): orden.append(f"sendevent {dev} {a} {b} {c}")
    def dedo(slot, px, py):
        ev(3, 47, slot); ev(3, 53, int(px * mx / ancho)); ev(3, 54, int(py * my / alto)); ev(3, 58, 50)
    for i in range(pasos + 1):
        d = (desde + (hasta - desde) * i / pasos) / 2
        a = math.radians(giro * i / pasos)
        dx, dy = d * math.cos(a), d * math.sin(a)
        for slot, signo in ((0, -1), (1, 1)):
            if i == 0: ev(3, 47, slot); ev(3, 57, 100 + slot)
            dedo(slot, x + signo * dx, y + signo * dy)
        if i == 0: ev(1, 330, 1)
        ev(0, 0, 0)
    for slot in (0, 1): ev(3, 47, slot); ev(3, 57, -1)
    ev(1, 330, 0); ev(0, 0, 0)
    open("pellizco.sh", "w").write("\n".join(orden) + "\n")
    adb("push", "pellizco.sh", "/data/local/tmp/pellizco.sh")
    r = sh("sh /data/local/tmp/pellizco.sh 2>&1 | head -3")
    if r.strip(): note(f"pellizco: {r.strip()}")
    time.sleep(2)
V, T = "/sdcard/.ProGalleryVault", "/sdcard/.ProGalleryTrash"
def ls(d): return sorted(x for x in sh(f"ls {d}").split() if x.endswith((".jpg", ".mp4")))
def total(): return len(sh("find /sdcard/Pictures -type f -name '*.jpg'").split())
def hold(label="foto_"):
    p = find(label, True)
    note(f"mantener {label}: {p}")
    if p: swipe(p[0], p[1], p[0], p[1], 900)

def t_inicio():
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(8)
    shot("00_guia_1")
    note(f"guia al entrar: {find('Skip') is not None}")
    for i in range(2, 6):
        click("Next", 2); shot(f"00_guia_{i}")
    click("theme Midnight", 2); shot("00_guia_tema_oscuro"); click("theme Snow", 2)
    click("Start", 4); shot("01_inicio")
    note(f"titulo: {texts('Pro Gallery')} circulos de carpetas: {texts('folder ')}")
    note(f"botones de la portada: {[find(b) is not None for b in ('Search', 'Organize', 'View', 'Settings')]}")
    for i in range(4): swipe(540, 1700, 540, 500, 180, 0.6)
    for i in range(5): swipe(540, 600, 540, 1800, 180, 0.6)
    time.sleep(2)

def t_foto():
    fresh(); click("foto_", 4, True); shot("02_foto"); alive("abrir foto")
    a = texts("/3"); swipe(900, 1100, 120, 1100, 200); b = texts("/3")
    note(f"deslizar en foto: {a} -> {b}")
    click("More"); shot("03_mas"); back()
    a = texts("/3"); swipe(760, 1100, 440, 1100, 700, 2); b = texts("/3")
    note(f"arrastre corto y lento en foto: {a} -> {b}")
    swipe(880, 900, 300, 1200, 250, 2); c = texts("/3")
    note(f"arrastre en diagonal en foto: {b} -> {c}")
    back(); alive("tras mas")

def t_secciones():
    fresh(); time.sleep(4)
    # apenas se toca, la sección ya está dibujada
    for nombre in ("Videos", "Albums", "Favorites", "Gallery"):
        seccion(nombre, 0.4); shot("40s_al_instante_" + nombre)
        time.sleep(1.5)
        note(f"{nombre}: estreno={find('layout Stage') is not None} albumes={find('layout Covers') is not None} galeria={find('layout Mosaic') is not None}")
    # quitar los botones de diseño sección por sección
    for nombre in ("Gallery", "Videos", "Albums"):
        seccion(nombre, 2); click("View", 2); shot("41s_vista_" + nombre)
        bajar("Layout buttons", 1.5) if find("Layout buttons") is None else click("Layout buttons", 1.5)
        p = find("Layout buttons")
        if p: tap(930, p[1] + 20, 1.5)
        back(); shot("42s_sin_botones_" + nombre)
        note(f"{nombre} sin botones: {[x for x in texts('layout ')]}")
    seccion("Gallery", 2); seccion("Videos", 2); shot("43s_videos_sin_botones")
    click("Settings", 3); bajar("Layout buttons in every section", 1.5); shot("44s_ajustes"); back()
    for nombre in ("Gallery", "Videos", "Albums"):
        seccion(nombre, 2); note(f"{nombre} con botones otra vez: {len(texts('layout '))}")
        shot("45s_con_botones_" + nombre)

def t_presentacion():
    fresh(); click("foto_", 4, True)
    note(f"miniaturas apagadas de fabrica: {texts('thumb ')}"); shot("46p_foto_sin_miniaturas")
    click("More", 2); click("Thumbnails", 2); note(f"miniaturas: {texts('thumb ')}")
    shot("46p_foto_con_miniaturas")
    click("thumb 3", 2); note(f"tocar miniatura 3: {texts('/3')}")
    click("thumb 1", 2); click("More", 2); click("Slideshow", 0.3); shot("47p_presentacion_inicio")
    time.sleep(3); shot("48p_presentacion_siguiente")
    time.sleep(3); shot("49p_presentacion_otra")
    # mientras se mueve, Android no deja leer la pantalla: se pausa por posición
    tap(540, 1100, 0.8); shot("50p_presentacion_controles"); tap(540, 1980, 1.5)
    a = texts("slideshow "); time.sleep(6); b = texts("slideshow ")
    note(f"en pausa no avanza: {a} -> {b}; controles: {find('Play')} {find('Close')}")
    tap(980, 1100, 1.5); c = texts("slideshow "); tap(100, 1100, 1.5); d = texts("slideshow ")
    note(f"toque derecha e izquierda: {b} -> {c} -> {d}")
    swipe(900, 1100, 150, 1100, 250, 1.5); note(f"deslizar: {d} -> {texts('slideshow ')}")
    shot("50q_en_pausa")
    click("Close", 2); note(f"al cerrar queda en: {texts('/3')}"); shot("51p_al_cerrar")
    fresh(); seccion("Albums", 3); mantener("album Vacaciones"); time.sleep(1); shot("52p_menu_album")
    click("Slideshow", 0.8); shot("53p_desde_album")
    back(2); note(f"atrás vuelve a álbumes: {find('album Vacaciones') is not None}")

def t_mover():
    fresh(); swipe(540, 1600, 540, 900, 700, 2); n0, v0 = total(), en("Vacaciones")
    f = [p for p in fotos_en_pantalla() if 300 < p[2] < 1500]
    origen = [d for d, x, y in f if int(d.split("_")[1].split(".")[0]) % 8 in (1, 2, 3, 4)][:2]
    pts = [(x, y) for d, x, y in f if d in origen]
    note(f"en pantalla: {[p[0] for p in f]}")
    if not pts: note("sin fotos para mover"); return
    swipe(pts[0][0], pts[0][1], pts[0][0], pts[0][1], 900)
    for p in pts[1:]: tap(*p, 1)
    shot("57_panel"); note(f"elegidas {origen}: {texts('selected')}")
    click("More", 2); shot("57b_mas_seleccion"); back()
    click("Move", 2); shot("58_carpetas")
    click("Vacaciones", 2); shot("58b_deshacer")
    note(f"mover: Vacaciones {v0}->{en('Vacaciones')}, fotos {n0}->{total()}")
    click("Undo", 4); note(f"deshacer: Vacaciones {en('Vacaciones')} (antes {v0}), fotos {total()}")
    # desde el visor: panel "Guardar en" y "Mover a"
    fresh(); swipe(540, 1600, 540, 900, 700, 2)
    g = [p for p in fotos_en_pantalla() if 300 < p[2] < 1500 and int(p[0].split("_")[1].split(".")[0]) % 8 in (1, 2, 3, 4)]
    if g: tap(g[0][1], g[0][2], 4)
    v0 = en("Vacaciones"); click("More", 2); shot("59_mas_foto")
    click("Sort into", 2); shot("59b_guardar_en"); back()
    click("More", 2); click("Move to", 2); shot("59c_mover_a")
    click("Vacaciones", 2); shot("59d_movida_visor")
    note(f"mover desde visor: Vacaciones {v0}->{en('Vacaciones')}")
    click("Undo", 4); shot("59e_deshecho"); note(f"deshacer en visor: Vacaciones {en('Vacaciones')} (antes {v0}), {texts('.jpg')}")

def pagina(): return next((x.split("  ")[-1] for x in texts("  ·  ") if "/" in x), None)
def tiempos(): return [x for x in texts(":") if re.fullmatch(r"\d+:\d\d", x)]

def t_video():
    fresh(); seccion("Videos", 6); shot("04_videos_estreno")
    note(f"estreno: {texts('premiere ')} selector: {find('layout Stage') is not None}")
    swipe(540, 1800, 540, 600, 400, 2); shot("04b_estantes"); swipe(540, 600, 540, 1900, 300, 2)
    click("premiere ", 4, True); alive("abrir video"); shot("05_video_limpio")
    note(f"video sin barra al abrir: {find('Share') is None}")
    tap(540, 700, 1.0); shot("06_video_controles")
    # en pausa los controles no se esconden mientras se leen
    tap(540, 1137, 1.0)
    note(f"controles al tocar: share={find('Share')} rotar={find('Rotate')} bloquear={find('Lock screen')} pistas={find('Subtitles and audio')} capturar={find('Capture')}")
    tap(540, 1137, 1.0)
    # deslizar por el centro cambia de video
    a = pagina() or (tap(540, 700, 1) or pagina())
    tap(540, 700, 1)
    swipe(950, 900, 100, 900, 200, 3); tap(540, 700, 1); b = pagina()
    note(f"deslizar por el centro cambia de video: {a} -> {b}")
    tap(540, 700, 1); swipe(100, 900, 950, 900, 200, 3)
    during_swipe("07b_entre_videos", 950, 900, 450, 900, 3000); tap(540, 700, 1); shot("07c_video_siguiente")
    note(f"arrastre corto en video: {a} -> {pagina()}")
    tap(540, 700, 1); swipe(100, 900, 950, 900, 200, 3)
    tap(540, 700, 1); c = pagina(); tap(540, 700, 1); swipe(850, 800, 300, 1100, 250, 3); tap(540, 700, 1)
    note(f"arrastre en diagonal en video: {c} -> {pagina()}")
    tap(540, 700, 1); swipe(100, 900, 950, 900, 200, 3)
    # deslizar por abajo mueve el tiempo (video de 2:30)
    tap(540, 700, 0.8); antes = tiempos(); tap(540, 700, 1)
    during_swipe("07_adelantar", 150, 1820, 950, 1820, 4000)
    tap(540, 700, 0.8); despues = tiempos()
    note(f"deslizar abajo adelanta: {antes} -> {despues} pagina {pagina()}")
    tap(540, 700, 1)
    during_swipe("08_brillo", 200, 1200, 200, 700)
    during_swipe("08b_volumen", 880, 1200, 880, 800)
    tap(540, 700, 1)
    if find("Rotate") is None: tap(540, 700, 1)
    tap(540, 1137, 1.0)
    click("Capture", 0.3); shot("09a_capturando"); time.sleep(1); shot("09b_captura"); time.sleep(4)
    note(f"fotograma guardado: {archivo('/sdcard/Pictures/ProGallery/')}")
    note(f"registro: {sh('logcat -d -s ProGallery | tail -5')}")
    if find("Speed") is None: tap(540, 700, 1)
    click("Speed", 2); shot("09c_velocidad"); click("1.5×", 2)
    note(f"velocidad elegida: {texts('×')}")
    if find("More") is None: tap(540, 700, 1)
    click("More", 2); shot("09d_mas_video"); back()
    mostrar_controles(); click("Mini player", 5); shot("09e_mini"); note(f"mini: {re.findall(r'mPictureInPicture.*|mBounds.*', sh('dumpsys activity activities'))[:2]}")
    sh(f"am start -n {PKG}/.MainActivity"); time.sleep(4)
    mostrar_controles(); tap(540, 1137, 1.0); mostrar_controles()
    click("Rotate", 4); shot("09_horizontal"); tap(1100, 400, 1.2); shot("10_horizontal_controles")
    back(3); alive("volver de video")
    note(f"un atras sale del video: {find('Rotate') is None and find('Search') is not None}")

def abrir_video(nombre):
    fresh(); click("Search", 3); tap(540, 400, 1.5); sh(f"input text {nombre}"); time.sleep(3); back(2)
    return click(nombre + ".mp4", 4)

def mostrar_controles():
    sh("input keyevent 127"); time.sleep(1.5)
    if find("Subtitles and audio") is None: tap(540, 700, 1.0)
    if find("Subtitles and audio") is None: tap(540, 700, 1.0)

def t_doblaje():
    # un audio aparte con el nombre del video (película doblada): se ofrece y suena al elegirlo
    ruta = sh("find /sdcard/Pictures -name video_1.mp4").split()[0]
    os.system("ffmpeg -loglevel error -y -f lavfi -i sine=frequency=600:duration=30 -c:a aac doblaje.m4a")
    otro = ruta.replace(".mp4", ".doblaje.m4a"); adb("push", "doblaje.m4a", otro)
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{otro}")
    abrir_video("video_1"); time.sleep(2); mostrar_controles(); click("Subtitles and audio", 2); shot("79_doblaje")
    note(f"audio aparte ofrecido: {texts('.doblaje')} opcion de anadir: {find('Add an audio file (dubbing)…') is not None}")
    click("video_1.doblaje.m4a", 3); shot("79b_doblaje_elegido"); back(); sh("input keyevent 126"); time.sleep(4)
    note(f"suena el doblaje: {[l for l in sh('dumpsys media_session').splitlines() if 'PlaybackState' in l][:2]}")
    mostrar_controles(); click("Subtitles and audio", 2); shot("79c_sigue_elegido"); back()
    note(f"errores: {sh('logcat -d -s AndroidRuntime:E ExoPlayerImplInternal:E | tail -8')}")
    sh(f"rm {otro}")

def t_pistas():
    abrir_video("video_1"); time.sleep(2); shot("75_subtitulos")
    mostrar_controles(); tap(540, 1137, 1.0); shot("75b_subtitulos_controles")
    mostrar_controles(); click("Subtitles and audio", 2); shot("76_pistas")
    note(f"subtitulos cargados solos: {texts('.srt')}")
    click("Large", 2); back(); shot("76b_letra_grande")
    # zoom con dos dedos y fijar el encuadre
    # por encima de los botones del centro
    pellizco(540, 700, 200, 800); shot("77_zoom")
    note(f"zoom: {texts('×')} fijar={find('Lock frame') is not None}")
    swipe(540, 800, 250, 600, 400, 1.5); shot("77b_zoom_movido")
    click("Lock frame", 1.5); note(f"encuadre fijo: {find('Unlock frame') is not None}")
    a = pagina(); swipe(950, 900, 100, 900, 200, 3); shot("77c_fijo_tras_deslizar")
    note(f"con encuadre fijo no cambia de video: {a} -> {pagina()}")
    click("Reset", 2); note(f"zoom quitado: {find('Lock frame') is None}")
    abrir_video("video_2"); mostrar_controles(); tap(540, 1137, 1.0); mostrar_controles()
    click("Subtitles and audio", 2); shot("78_audio")
    note(f"pistas de audio: {texts('Spanish')} {texts('English')}")
    click("English", 2); shot("78b_audio_elegido"); back()
    note(f"errores: {sh('logcat -d -s AndroidRuntime:E ExoPlayerImplInternal:E | tail -8')}")

def t_disenos():
    fresh()
    for n in ("Grid", "Mosaic", "List", "Cinema"): click("layout " + n, 3); shot("70_fotos_" + n)
    seccion("Videos", 4)
    for n in ("Posters", "Cinema", "List", "Stage"): click("layout " + n, 4); shot("71_videos_" + n)
    seccion("Albums", 3)
    for n in ("Covers", "List", "Cinema"):
        click("layout " + n, 3); shot("72_albumes_" + n)
    note(f"selector de albumes visible: {find('layout Covers') is not None}")
    seccion("Favorites", 3); shot("73_favoritos")

def t_albumes():
    fresh(); seccion("Albums"); shot("11_albumes")
    note(f"sin tarjetas arriba: {texts('smart ')}")
    click("layout Covers", 3); click("View"); shot("12_albumes_vista"); click("4"); back(); shot("13_albumes_4")
    click("View"); click("3"); back()
    p = find("album Vacaciones"); note(f"album: {p}")
    if p: swipe(p[0], p[1], p[0], p[1], 900)
    shot("14_album_menu")
    n0 = total()
    click("Hide folder in the vault"); click("Hide", 3); shot("14b_crear_pin")
    note(f"sin PIN no se oculta nada todavia: en boveda {len(ls(V))}")
    crear_pin("Save"); time.sleep(3)
    note(f"ocultar carpeta: en boveda {len(ls(V))}, fotos {n0}->{total()}")
    fresh(); abrir_boveda(); shot("15_boveda_pide_pin")
    note(f"la boveda pide PIN: {find('Unlock') is not None}; fotos visibles sin PIN: {len(fotos_en_pantalla())}")
    escribir("PIN", "9999"); click("Unlock", 2); note(f"PIN malo: {texts('Wrong')}")
    escribir("PIN", "1234"); click("Unlock", 3)
    note(f"PIN bueno: {len(fotos_en_pantalla())} fotos; barra de abajo oculta: {find('Favorites') is None}")
    # salir de la app cierra la boveda
    sh("input keyevent 3"); time.sleep(3); start(); shot("15b_al_volver")
    note(f"al volver a la app se ve la galeria, no la boveda: {find('layout Cinema') is not None}")
    entrar_boveda()
    mantener("foto_", prefix=True); click("Select all"); click("Restore", 6)
    note(f"restaurar carpeta: en boveda {len(ls(V))}, fotos {total()} de {n0}")

def t_boveda():
    fresh(); n0 = total()
    entrar_boveda(); shot("16_boveda_vacia")
    click("Add photos and videos"); shot("17_elegir")
    fotos = [(x, y) for t, d, x, y in nodes() if d.startswith("foto_")]
    for p in fotos[:2]: tap(*p, 1)
    shot("18_elegidas"); click("Hide 2", 5)
    note(f"agregar a boveda: en boveda {len(ls(V))}, fotos {n0}->{total()}")
    hold(); click("Select all"); click("Restore", 6)
    note(f"restaurar: en boveda {len(ls(V))}, fotos {total()} de {n0}")
    fresh(); click("Settings", 3)
    for _ in range(5): swipe(540, 1900, 540, 500, 250, 0.8)
    note(f"sin opcion de quitar PIN: {find('Remove PIN') is None}")
    bajar("Change PIN", 2); shot("19_cambiar_pin"); note(f"cambiar pide el actual: {find('Current PIN') is not None}")

def t_buscar():
    fresh(); click("Search"); shot("20_buscar")
    tocar_buscador(); shot("20b_teclado"); sh("input text vacaciones"); time.sleep(3); shot("21_resultados")
    note(f"resultados: {texts('results')}")
    back(); back(); alive("tras buscar")
    if find("Search") is None: back()
    click("Search"); shot("21b_otra_vez"); note(f"buscador limpio al volver: {not texts('vacaciones')}")
    for c in ("Blue", "Red", "Orange"):
        click("color " + c, 4); shot("21c_color_" + c); note(f"color {c}: {texts('results')}")
        click("Clear color", 2)
    back()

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
    # carpeta chica hasta el final: se ve el resumen
    fresh(); seccion("Albums", 3); click("album Vacaciones", 3); click("Organize", 4)
    p = find("Keep")
    note(f"boton conservar: {p}")
    if p:
        for i in range(40):
            tap(*p, 0.9)
            if i == 1: shot("26b_organizar_botones")
            if i % 4 == 3 and find("Finish"): break
    shot("26c_resumen"); click("Finish", 3); alive("tras resumen")

def t_ajustes():
    fresh(); click("Settings"); shot("27_ajustes")
    click("theme Cream", 2); shot("27b_crema"); back(); shot("27c_inicio_crema")
    click("Settings", 3); p = find("theme Cream")
    if p:
        for _ in range(3): swipe(950, p[1], 150, p[1], 250, 1)
    click("theme Midnight", 2); shot("27d_oscuro"); back(); shot("27e_inicio_oscuro")
    seccion("Albums", 3); shot("27f_albumes_oscuro"); seccion("Videos", 4); shot("27g_videos_oscuro")
    seccion("Gallery", 3); click("Settings", 3); p = find("theme Midnight")
    if p:
        for _ in range(3): swipe(150, p[1], 950, p[1], 250, 1)
    click("theme Snow", 2)
    click("Everything Pro Gallery does", 3); shot("27h_guia"); click("Skip", 3)
    click("Español", 3); shot("28_ajustes_es"); back(); shot("29_inicio_es")
    click("Ajustes"); click("English", 3)
    for _ in range(5): swipe(540, 1900, 540, 300, 200, 0.5)
    time.sleep(1); shot("30_pie")
    note(f"pie: {texts('Atlas')} {texts('Version')}")
    for _ in range(3): swipe(540, 600, 540, 1900, 200, 0.5)
    bajar("Storage"); shot("31_pesados")
    click("Folders"); shot("32_carpetas_peso"); back(); back()

def t_vistas():
    fresh(); click("View"); shot("33_vista"); back()
    click("foto_", 4, True); click("Edit", 5); alive("editor"); shot("36_editor"); back(); back(); alive("tras editor")
    swipe(900, 1700, 150, 1700, 200, 3); shot("37_deslizar_seccion")
    note(f"deslizar cambia de seccion: {texts(' videos')} {find('layout Stage') is not None}")
    fresh(); shot("37b_cine")
    for i in range(2): swipe(540, 1700, 540, 600, 400, 1)
    shot("37c_cine_abajo")

def t_papelera():
    fresh(); n0 = total()
    hold(); click("Delete", 5); note(f"eliminar: en papelera {len(ls(T))}, fotos {total()} de {n0}")
    click("Settings", 3)
    bajar("Trash", 4); shot("38_papelera")
    hold(); click("Restore", 5); note(f"restaurar papelera: en papelera {len(ls(T))}, fotos {total()} de {n0}")

def t_p30():
    fresh(); shot("41_p30_inicio")
    note(f"botones {[find(b) is not None for b in ('Search', 'Organize', 'View', 'Settings')]}")
    seccion("Albums"); shot("43_p30_albumes"); click("album Camera", 3); shot("43b_p30_album"); back()
    seccion("Favorites"); shot("44_p30_favoritos")
    seccion("Videos", 4); shot("44b_p30_videos")
    # elegir videos: aparece "Pin"
    mantener("premiere ", prefix=True); shot("44d_fijar_video"); click("More", 2); click("Pin videos", 3); shot("44e_fijado")
    fresh(); click("Settings", 3); shot("44c_p30_ajustes"); back()
    sh(f"am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:{PKG}"); time.sleep(5); shot("45_icono")

def fotos_en_pantalla(): return [(d, x, y) for t, d, x, y in nodes() if d.startswith("foto_")]
def en(carpeta): return len([x for x in sh(f"ls /sdcard/Pictures/{carpeta}").split() if x.endswith(".jpg")])

def t_portada():
    fresh(); shot("50_portada")
    click("portada ", 3, True); shot("51_portada_abierta")
    note(f"tocar la foto grande la abre: {find('Search') is None}")
    back(); alive("tras portada")
    swipe(540, 1700, 540, 700, 500, 2); shot("52_bajando")
    fresh(); seccion("Albums", 3); p = find("album Camera")
    if p: swipe(p[0], p[1], p[0], p[1], 900)
    shot("53_menu_carpeta")
    note(f"mantener carpeta abre opciones: {find('Pin to the top') is not None or find('Unpin') is not None}")
    click("Pin to the top"); shot("54_carpeta_fijada")
    # usar de portada y volver a la automática
    seccion("Gallery", 3); abrir_mas("Use as cover"); click("More", 2); shot("54b_quitar_portada")
    note(f"se puede quitar la portada: {find('Remove cover') is not None}")
    click("Remove cover", 2)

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
    # las fotos deben quedar por encima del panel que sale al seleccionar
    fresh(); swipe(540, 1600, 540, 900, 700, 2)
    f = [p for p in fotos_en_pantalla() if 300 < p[2] < 1500]
    n0, v0 = total(), en("Vacaciones")
    origen = [d for d, x, y in f if int(d.split("_")[1].split(".")[0]) % 8 in (1, 2, 3, 4)][:2]
    pts = [(x, y) for d, x, y in f if d in origen]
    if pts:
        swipe(pts[0][0], pts[0][1], pts[0][0], pts[0][1], 900)
        for p in pts[1:]: tap(*p, 1)
    shot("57_panel"); note(f"elegidas {origen}: {texts('selected')}")
    click("Move", 2); click("Vacaciones", 4); shot("58_movidas")
    note(f"mover desde la selección: Vacaciones {v0}->{en('Vacaciones')}, fotos {n0}->{total()}")

def regla(nombre, dx):
    """arrastra el deslizador de un ajuste: hacia la derecha sube, hacia la izquierda baja"""
    p = find(nombre + "  ", prefix=True)
    note(f"regla {nombre}: {p and texts(nombre + '  ')}")
    if p: swipe(540, p[1] + 90, 540 + dx, p[1] + 90, 600, 2.5)
    note(f"regla {nombre} queda: {texts(nombre + '  ')}")

def pestana(nombre, w=2.5):
    """toca una herramienta del editor, deslizando la barra si hace falta"""
    for paso in range(4):
        p = find(nombre)
        if p and p[1] > 1900: break
        y = next((y for t, d, x, y in nodes() if t in ("Filters", "Adjust", "Crop", "Text", "Draw", "Frame") and y > 1900), 2100)
        swipe(900, y, 200, y, 300, 1.5) if paso < 2 else swipe(200, y, 900, y, 300, 1.5)
    note(f"herramienta {nombre}: {p}")
    if p: tap(*p, w)

def fila(nombre, w=2):
    """toca un botón de una fila que se desliza hacia los lados"""
    p = find(nombre)
    for _ in range(3):
        if p: break
        ancla = next((y for t, d, x, y in nodes() if t in ("Vivid", "Portrait", "Cinema", "Film", "Mood")), None)
        if ancla is None: break
        swipe(950, ancla, 250, ancla, 300, 1.5); p = find(nombre)
    note(f"fila {nombre}: {p}")
    if p: tap(*p, w)

def correr(nombre, y, w=2, al_reves=False):
    """toca un botón de una fila a la altura [y], deslizándola hasta que aparezca"""
    p = find(nombre)
    for _ in range(4):
        if p: break
        swipe(250, y, 950, y, 300, 1.5) if al_reves else swipe(950, y, 250, y, 300, 1.5)
        p = find(nombre)
    note(f"fila {nombre}: {p}")
    if p: tap(*p, w)

def avisos():
    return sh("logcat -d | grep -iE 'lowmemorykiller|progallery|FATAL|has died|out of memory' | grep -v Choreographer | tail -25")

def t_editor():
    sh("logcat -c")
    fresh(); n0 = total()
    click("foto_", 4, True); click("Edit", 9); shot("60_editor")
    click("Auto enhance", 5); shot("60b_auto"); click("Undo", 4)
    fila("Film"); click("Golden", 3); shot("61_filtro")
    fila("Cinema"); click("Neon", 3); shot("61b_filtro_neon")
    fila("My filters"); click("Save this", 4); shot("61c_filtro_propio")
    note(f"filtro propio: {texts('My filter')}")
    p = find("My filter 1")
    if p: swipe(p[0], p[1] - 90, p[0], p[1] - 90, 900, 2); shot("61d_menu_filtro"); click("Export to Downloads", 4)
    note(f"filtro exportado: {sh('ls /sdcard/Download/ProGallery').split()}")
    pestana("Adjust"); shot("62_ajuste")
    regla("Brightness", 450); shot("62a_brillo_al_maximo")
    regla("Brightness", -450); shot("62a_brillo_al_minimo")
    p = find("Brightness  ", prefix=True)
    if p: tap(*p, 2)
    note(f"brillo devuelto a cero: {texts('Brightness  ')}")
    swipe(300, 800, 800, 800, 600, 3); shot("62a_deslizar_foto"); note(f"deslizar sobre la foto: {texts('Brightness  ')}")
    during_swipe("62b_lista", 540, 600, 540, 1000, 5000); note(f"elegir con el dedo: {texts('  ')}")
    regla("Highlights", -350)
    click("Color", 2); regla("Temperature", 350); shot("62c_color")
    swipe(950, 1530, 150, 1530, 300, 2); shot("62d_blanco"); click("Pick white", 2); shot("62e_tocar_blanco"); tap(540, 700, 3)
    note(f"blanco tomado: {find('As shot') is not None}")
    click("Detail", 2); click("Noise", 2); regla("Noise", 300); shot("62f_ruido")
    click("Clarity", 2); regla("Clarity", 400); shot("62g_claridad")
    click("Curves", 3); shot("62h_curvas")
    p = find("Matte")
    if p: swipe(330, p[1] - 140, 330, p[1] - 330, 700, 3); shot("62i_curva_movida")
    click("Red", 1.5); click("Matte", 2); shot("62i2_mate"); click("Reset", 2); click("Done", 2, has=True)
    click("Mix", 2); click("Saturation", 1.5); regla("Saturation", -450); shot("62j_mezcla")
    click("Auto enhance", 5); shot("62k_auto")
    pestana("Crop"); shot("63_recorte"); click("Perspective", 2); regla("Vertical", 250); shot("63b_perspectiva")
    click("Rotate", 2); regla("Straighten", 200); shot("63c_enderezar"); click("Shape", 2)
    pestana("Erase"); shot("64_borrar")
    during_swipe("64a_lupa", 350, 800, 750, 830, 6000); time.sleep(25); shot("64b_borrado")
    note(f"borrado: {find('Bring back the last one')}")
    tap(540, 600, 25); shot("64b2_toque")
    click("Bring back all", 4)
    pellizco(540, 750, 200, 600); shot("64c_acercado"); note(f"zoom: {texts('×')}"); click("✕", 1.5, has=True)
    click("Adjust an area", 2); tap(540, 650, 3); shot("64d_zona"); regla("Light", -350); click("Size", 1.5); regla("Size", 250)
    shot("64e_zona_clara"); click("Done", 1.5); click("Fade from top", 3); shot("64f_degradado"); click("Done", 1.5)
    pestana("Cut out"); shot("64g_fondo")
    click("Remove background", 30); shot("64h_sin_fondo")
    click("Color", 3); shot("64i_fondo_color")
    click("Blurred", 4); shot("64j_fondo_borroso")
    click("Restore", 2); during_swipe("64k_recuperando", 150, 500, 500, 560, 5000); time.sleep(5); shot("64k_recuperado")
    click("Remove more", 2); swipe(400, 800, 700, 850, 600, 5); shot("64l_quitar_mas")
    click("Undo my touch-ups", 3); click("Transparent", 3); shot("64m_transparente")
    note(f"avisos del fondo: {sh('logcat -d -s ProGallery AndroidRuntime:E | tail -30')}")
    pestana("Draw"); shot("65_dibujo"); click("Arrow", 1.5); click("Outlined", 1.5); swipe(300, 1000, 700, 750, 500, 2)
    correr("Box", 1374, 1.5); swipe(250, 500, 600, 800, 500, 2)
    shot("65b_formas")
    correr("Pixelate", 1374, 1.5, al_reves=True); click("Medium", 1); swipe(350, 900, 750, 900, 700, 3); shot("65c_pixelar")
    click("Honeycomb", 1.5); swipe(350, 700, 750, 700, 700, 3); shot("65c2_panal")
    during_swipe("65c3_lupa_dibujo", 300, 600, 800, 640, 5000)
    correr("Eraser", 1374, 1.5); tap(250, 650, 2.5); shot("65d_borrado")
    pestana("Text"); click("Add text", 2); sh("input text Hola"); time.sleep(1.5); shot("65e_escribiendo")
    click("Plain", 1.5, has=True); click("Label", 1.5, has=True); click("Shade", 1.5, has=True); shot("65e2_contorno")
    click("Done", 3); shot("65f_texto")
    swipe(540, 750, 540, 550, 600, 2); pellizco(540, 550, 200, 550, giro=30); shot("65g_texto_girado")
    note(f"texto sigue tras pellizcar sobre la X: {texts('Change style')}")
    pestana("Frame", 4); shot("66_marcos"); click("White", 3); regla("Thickness", 200); shot("66b_marco")
    correr("Gradient", 1464, 3); shot("66d_degradado")
    correr("Stamp", 1464, 3); shot("66d_sello")
    correr("Date", 1464, 3); shot("66e_fecha")
    click("History", 3); shot("66f_historial"); back()
    click("Undo", 3); click("Redo", 3)
    click("Save", 3); shot("67_guardar"); click("Save copy", 1); shot("67_guardando"); time.sleep(40); shot("67b_guardado")
    note(f"avisos al guardar: {avisos()}")
    nuevas = sh('find /sdcard/Pictures -name *_edit*').split()
    note(f"guardar copia editada: fotos {n0}->{total()} {nuevas}")
    for n in nuevas: adb("pull", n, "shots/67c_copia" + os.path.splitext(n)[1])
    fresh(); click("_edit", 4, has=True); click("Edit", 9); shot("67d_reabrir")
    click("Edited here before", 30, has=True); shot("67e_seguir_desde_original")
    click("Save", 3); click("1080 px", 1); click("WebP", 1); click("Save copy", 40)
    note(f"segunda copia en WebP: {sh('find /sdcard/Pictures -name *.webp').split()}")

def t_recorte():
    # una persona delante de un fondo, del tamaño de una foto de teléfono: borrar algo, quitar el fondo y guardar
    import skimage
    from PIL import Image
    a = Image.open(os.path.join(os.path.dirname(skimage.__file__), "data", "astronaut.png")).convert("RGB")
    a.resize((3000, 3000), Image.LANCZOS).save("persona.jpg", quality=92)
    f = "/sdcard/Pictures/Camera/persona.jpg"
    adb("push", "persona.jpg", f)
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")
    time.sleep(3); sh("logcat -c"); fresh(); shot("69_inicio")
    click("layout List", 3); shot("69_inicio_lista"); click("layout Cinema", 3)
    click("persona", 4, has=True); click("Edit", 9); shot("69a_persona")
    pestana("Erase"); time.sleep(3)
    for x in (860, 910, 960): swipe(x, 960, x + 20, 1230, 900, 4)
    time.sleep(10); shot("69b_borrado")
    note(f"avisos tras borrar: {avisos()}")
    pestana("Cut out"); click("Remove background", 25); shot("69c_sin_fondo")
    note(f"avisos tras quitar el fondo: {avisos()}")
    click("Color", 4); shot("69d_blanco")
    click("Blurred", 5); shot("69d2_borroso")
    click("Transparent", 4); shot("69e_transparente")
    note(f"memoria: {sh('dumpsys meminfo com.progallery.app | grep -E \'TOTAL|Native Heap|Graphics\' | head -5')}")
    click("Save", 3); click("Save copy", 40); shot("69f_guardado")
    nuevas = sh('find /sdcard/Pictures -name persona_edit*').split()
    note(f"guardado con borrado y sin fondo: {nuevas}")
    note(f"avisos: {avisos()}")
    for n in nuevas:
        adb("pull", n, "copia_persona.png")
        im = Image.open("copia_persona.png"); note(f"copia: {im.size} {im.mode} alfa {im.getextrema()[-1] if im.mode == 'RGBA' else None}")
        im.thumbnail((900, 900)); im.save("shots/69g_copia.png")
    sh("rm -f /sdcard/Pictures/Camera/persona*")
    for n in [f] + nuevas:  # que la biblioteca de Android también las olvide
        sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{n}")

def trazo(puntos, pasos=8):
    """un dedo que recorre los puntos sin levantarse (para el lazo)"""
    t = pantalla_tactil()
    if not t: return
    dev, mx, my = t
    ancho, alto = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    orden = []
    def ev(a, b, c): orden.append(f"sendevent {dev} {a} {b} {c}")
    def en_(x, y): ev(3, 53, int(x * mx / ancho)); ev(3, 54, int(y * my / alto)); ev(3, 58, 50)
    ev(3, 47, 0); ev(3, 57, 200); en_(*puntos[0]); ev(1, 330, 1); ev(0, 0, 0)
    for (x0, y0), (x1, y1) in zip(puntos, puntos[1:]):
        for i in range(1, pasos + 1):
            en_(x0 + (x1 - x0) * i / pasos, y0 + (y1 - y0) * i / pasos); ev(0, 0, 0); orden.append("sleep 0.03")
    ev(3, 47, 0); ev(3, 57, -1); ev(1, 330, 0); ev(0, 0, 0)
    open("trazo.sh", "w").write("\n".join(orden) + "\n")
    adb("push", "trazo.sh", "/data/local/tmp/trazo.sh")
    sh("sh /data/local/tmp/trazo.sh"); time.sleep(1)

MAGENTA, AMARILLO, CIAN = (255, 0, 255), (255, 230, 0), (0, 230, 255)

def manchas(ruta, color, caja=None):
    """cuántos puntos de ese color hay y dónde está su centro"""
    import numpy as np
    from PIL import Image
    a = np.asarray(Image.open(ruta).convert("RGB")).astype(int)
    m = (np.abs(a - np.array(color)).max(axis=2) < 70)
    if caja: m[:caja[0]] = False; m[caja[1]:] = False
    ys, xs = np.nonzero(m)
    return (len(xs), int(xs.mean()), int(ys.mean())) if len(xs) else (0, 0, 0)

def ver(nombre, color):
    shot(nombre); return manchas(f"shots/{nombre}.png", color, (150, 1700))

def abrir_v14():
    click("v14", 4, has=True); click("Edit", 9)

def geometria(nombre):
    """dónde quedó la foto de prueba en la pantalla (el aviso puede taparle la parte de abajo)"""
    import numpy as np
    from PIL import Image
    shot(nombre)
    a = np.asarray(Image.open(f"shots/{nombre}.png").convert("RGB")).astype(int)
    m = a.max(axis=2) < 8
    m[:230] = False; m[1300:] = False
    ys, xs = np.nonzero(m)
    izq, arriba, k = xs.min(), ys.min(), (xs.max() + 1 - xs.min()) / 3000
    return lambda x, y: (int(izq + x * k), int(arriba + y * k))

def borrar_copias_v14():
    for n in sh("find /sdcard/Pictures -name 'v14_edit*'").splitlines():
        sh(f"rm '{n}'"); sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file://{n}'")

def t_v14():
    import skimage
    from PIL import Image, ImageDraw
    a = Image.open(os.path.join(os.path.dirname(skimage.__file__), "data", "astronaut.png")).convert("RGB")
    im = Image.new("RGB", (3000, 4000), (0, 0, 0))
    im.paste(a.resize((2600, 2600), Image.LANCZOS), (200, 0))
    d = ImageDraw.Draw(im)
    d.ellipse((480, 3180, 720, 3420), fill=MAGENTA)
    d.ellipse((1380, 3180, 1620, 3420), fill=AMARILLO)
    d.rectangle((2280, 3180, 2520, 3420), fill=CIAN)
    im.save("v14.jpg", quality=95)
    f = "/sdcard/Pictures/Camera/v14.jpg"
    adb("push", "v14.jpg", f)
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")
    time.sleep(3); sh("logcat -c"); fresh(); click("layout List", 3); click("layout Cinema", 3)
    abrir_v14(); shot("v00_editor")

    # ---- borrar: pincel sobre fondo liso, lazo y devolver
    pestana("Erase", 3); shot("v01_borrar")
    en = geometria("v02_antes")
    m, y, c = en(600, 3300), en(1500, 3300), en(2400, 3300)
    r = en(760, 3300)[0] - m[0]
    swipe(m[0] - r, m[1], m[0] + r, m[1], 500, 6)
    swipe(y[0] - r, y[1], y[0] + r, y[1], 500, 6)
    note(f"tras el pincel: magenta {ver('v03_pincel', MAGENTA)[0]} amarillo {ver('v03_pincel', AMARILLO)[0]} cian {ver('v03_pincel', CIAN)[0]}")
    click("Lasso", 1.5)
    r2 = int(r * 1.5)
    trazo([(c[0] - r2, c[1] - r2), (c[0] + r2, c[1] - r2), (c[0] + r2, c[1] + r2), (c[0] - r2, c[1] + r2), (c[0] - r2, c[1] - r2)])
    time.sleep(6); note(f"tras el lazo: cian {ver('v04_lazo', CIAN)[0]}")
    click("Brush", 1); click("Restore", 1.5)
    swipe(y[0] - r, y[1], y[0] + r, y[1], 500, 5)
    note(f"tras devolver: amarillo {ver('v05_devolver', AMARILLO)[0]}")
    click("Erase", 1)

    # ---- guardar: rápido, del tamaño completo e igual a la vista
    click("Save", 3); shot("v06_guardar"); note(f"aviso de tamaño: {texts('Your copy')}")
    t0 = time.time(); click("Save copy", 1)
    nuevas = []
    while time.time() - t0 < 90 and not nuevas:
        time.sleep(2); nuevas = sh("find /sdcard/Pictures -name 'v14_edit*'").split()
    time.sleep(4); note(f"guardado en menos de {time.time() - t0:.0f} s: {nuevas}")
    for n in nuevas[:1]:
        adb("pull", n, "copia_v14.jpg")
        k = Image.open("copia_v14.jpg")
        note(f"copia: {k.size} magenta {manchas('copia_v14.jpg', MAGENTA)[0]} cian {manchas('copia_v14.jpg', CIAN)[0]} amarillo {manchas('copia_v14.jpg', AMARILLO)[0]} negro {k.convert('RGB').getpixel((600, 3300))}")
        k.convert("RGB").resize((900, 1200), Image.LANCZOS).save("shots/v07_copia.png")

    # ---- atrás sin querer: se puede recuperar
    borrar_copias_v14(); fresh(); abrir_v14()
    pestana("Filters"); click("Retro", 1.5); shot("v10_retro")
    y0 = (find("VHS") or (0, 1900))[1]
    click("VHS", 3); shot("v11_vhs")
    back(2); shot("v12_atras"); click("Discard", 4)
    if not find("Auto enhance"): click("Edit", 9)
    shot("v13_reabierto"); click("unfinished", 4, has=True); shot("v14_recuperado")
    click("Undo", 3)
    pestana("Filters"); click("Retro", 1.5)
    for nombre, foto in [("Disposable", "v15_desechable"), ("Super 8", "v16_super8"), ("Light leak", "v17_fuga"), ("Glitch", "v18_glitch")]:
        correr(nombre, y0 - 90, 3); shot(f"{foto}")

    # ---- curvas sin tapar la foto
    pestana("Adjust"); click("Curves", 3); shot("v20_curvas")
    p = find("Matte")
    if p: swipe(540, p[1] - 340, 540, p[1] - 480, 700, 2)
    shot("v21_curva_movida"); click("Done", 2, has=True)

    # ---- recorte con medidas
    pestana("Crop"); shot("v30_recorte"); click("Size", 2); shot("v31_medidas"); click("Post 4:5", 1.5); click("Use", 3)
    shot("v32_medidas_puestas"); note(f"nota de medidas: {texts('exactly')}")
    click("Free", 2); shot("v33_libre")
    click("Size", 2); click("Post 4:5", 1.5); click("Use", 3)
    click("Save", 3); click("Save copy", 25)
    for n in sh("find /sdcard/Pictures -name 'v14_edit*'").splitlines()[:1]:
        adb("pull", n, "copia_med.jpg"); note(f"copia con medidas: {n} {Image.open('copia_med.jpg').size}")
    borrar_copias_v14()

    # ---- texto completo y stickers
    fresh(); abrir_v14(); pestana("Text"); shot("v40_texto")
    click("Add text", 2); sh("input text HOLA"); time.sleep(1.5); shot("v41_letra")
    click("Effects", 1.5)
    for nombre in ("Spacing", "Glow"):
        p = find(nombre + "  ", prefix=True)
        if p: swipe(p[0], p[1] + 90, p[0] + 170, p[1] + 90, 500, 1.5)
    click("Behind the person", 3); shot("v42_efectos")
    click("Back", 1.5) if find("Back") else None; shot("v43_fondo")
    click("Done", 5); shot("v44_puesto")
    click("Stickers", 2); shot("v45_stickers"); tap(540, 1500, 2); shot("v46_sticker")

    # ---- varita para el fondo
    fresh(); abrir_v14(); pestana("Cut out"); shot("v50_fondo")
    click("Magic wand", 3, has=True); shot("v51_varita")
    en = geometria("v51_varita")
    m = en(600, 3300); antes = ver("v51_varita", MAGENTA)[0]
    tap(*en(1050, 3700), 5); shot("v52_negro_quitado")
    tap(*m, 4); note(f"magenta tras la varita: {ver('v53_magenta_quitado', MAGENTA)[0]} (antes {antes})")
    click("Restore", 1.5); tap(*m, 4); note(f"magenta recuperado: {ver('v54_recuperado', MAGENTA)[0]}")
    click("Done", 2, has=True); shot("v55_listo")

    # ---- ajustar una zona pintada
    fresh(); abrir_v14(); pestana("Erase"); click("Adjust an area", 2); shot("v60_zona")
    click("Paint area", 1.5); swipe(350, 700, 750, 800, 900, 3); shot("v61_pintada")
    click("Color", 1.5); p = find("Color  ", prefix=True)
    if p: swipe(540, p[1] + 90, 990, p[1] + 90, 500, 2)
    shot("v62_con_color")

    # ---- unir
    fresh(); click("foto_", 4, True); click("Edit", 6); pestana("Join", 4)
    tap(540, 500, 1); tap(900, 500, 1); click("Join 3", 5); time.sleep(3); shot("v70_unir")
    swipe(540, 2000, 540, 1800, 400, 1.5); shot("v71_mas_disenos")
    click("Border", 2); shot("v72_borde")

    note(f"avisos v14: {avisos()}")
    borrar_copias_v14(); sh("rm -f /sdcard/Pictures/Camera/v14*")
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")

def t_unir():
    fresh(); n0 = total()
    click("foto_", 4, True); click("Edit", 6); pestana("Join", 4); shot("68_elegir")
    tap(540, 500, 1); tap(900, 500, 1); shot("68b_marcadas")
    click("Join 3", 5); time.sleep(3); shot("68c_tres")
    click("Stack", 3); shot("68d_tira"); click("Grid 1", 3); shot("68e_cuadro")
    click("Add photos", 3); shot("68e2_cambiar"); tap(180, 860, 1.5); click("Use 4", 5)
    click("Border", 2); shot("68f_borde")
    click("Save", 10); shot("68g_guardado")
    note(f"unir: fotos {n0}->{total()} {sh('find /sdcard/Pictures -name collage_*').split()}")

def t_ancho():
    # un video ancho (16:9), como los grabados en horizontal: debe llenar la pantalla al girar
    os.system("ffmpeg -loglevel error -y -f lavfi -i testsrc=size=1280x720:rate=30:duration=30 -pix_fmt yuv420p video_ancho.mp4")
    adb("push", "video_ancho.mp4", "/sdcard/Pictures/Videos/video_ancho.mp4")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Videos/video_ancho.mp4")
    time.sleep(3); fresh(); seccion("Videos", 4); click("video_ancho", 4, has=True); shot("39_ancho_vertical")
    mostrar_controles(); tap(540, 1137, 1.0); mostrar_controles()
    click("Rotate", 2); time.sleep(5); shot("40_ancho_horizontal")
    back(3); alive("tras video ancho")

def abrir_mas(opcion, w=3):
    click("foto_", 4, True); click("More", 2); return click(opcion, w)

def t_tamano():
    fresh(); abrir_mas("Resize"); shot("80_tamano")
    p = find("Width")
    if p:
        tap(*p, 1); sh("input keyevent 123"); sh("input keyevent " + "67 " * 6); sh("input text 500"); time.sleep(2); shot("81_tamano_500")
        click("Save copy", 8)
    nuevos = sh("find /sdcard/Pictures -name '*_500x*'").split()
    note(f"copia al tamaño pedido: {nuevos}")

def t_fondo():
    fresh(); abrir_mas("Wallpaper", 6); shot("82_fondo")
    swipe(700, 1000, 300, 1000, 400, 1); shot("83_fondo_movido")
    click("Both", 10)
    note(f"fondo puesto, vuelve a la foto: {find('More') is not None or find('Share') is not None}")
    sh("input keyevent 3"); time.sleep(4); shot("84_pantalla_inicio")
    fresh(); seccion("Videos", 5); click("As wallpaper", 8); shot("85_video_fondo_vista")
    note(f"vista previa de Android: {'LiveWallpaperPreview' in sh('dumpsys window | grep mCurrentFocus')}")
    for n in ("Set wallpaper", "SET WALLPAPER", "Set Wallpaper"):
        if find(n): click(n, 4); break
    for n in ("Home screen", "HOME SCREEN", "Home screen and lock screen"):
        if find(n): click(n, 4); break
    sh("input keyevent 3"); time.sleep(5); shot("86_video_de_fondo")
    note(f"video de fondo activo: {'VideoWallpaper' in sh('dumpsys wallpaper')}")

def t_conectar():
    import urllib.request, urllib.error, json, http.cookiejar
    fresh(); click("Settings", 3); bajar("Connect to computer", 5); shot("87_conectar")
    codigo = next((x for x in texts("") if re.fullmatch(r"\d{6}", x)), None)
    note(f"direccion: {texts('http://')} codigo: {codigo}")
    adb("forward", "tcp:8765", "tcp:8765")
    base = "http://127.0.0.1:8765"
    jar = http.cookiejar.CookieJar()
    web = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    try:
        web.open(base + "/api/list", timeout=20); note("SIN CODIGO ENTRA (mal)")
    except urllib.error.HTTPError as e: note(f"sin codigo: {e.code}")
    web.open(base + "/login", b"code=000000" if codigo != "000000" else b"code=111111", timeout=20)
    note(f"codigo malo no entra: {len(jar) == 0}")
    web.open(base + "/login", f"code={codigo}".encode(), timeout=20)
    lista = json.load(web.open(base + "/api/list", timeout=30))
    note(f"lista: {len(lista)} archivos")
    mini = web.open(base + "/api/thumb?id=" + lista[0]["id"], timeout=30).read()
    r = web.open(urllib.request.Request(base + "/api/file?id=" + lista[0]["id"], headers={"Range": "bytes=0-99"}), timeout=30)
    note(f"miniatura {len(mini)} bytes; parte del archivo: {r.status} {len(r.read())} bytes")
    pagina_web = web.open(base + "/", timeout=20).read().decode()
    os.system("ffmpeg -loglevel error -y -f lavfi -i testsrc=size=400x300 -frames:v 1 desde_pc.jpg")
    web.open(urllib.request.Request(base + "/api/upload?name=desde_pc.jpg", data=open("desde_pc.jpg", "rb").read(), method="POST"), timeout=30)
    time.sleep(3)
    note(f"subida desde la computadora: {archivo('/sdcard/Pictures/ProGallery/PC/')}")
    shot("88_recibido")
    try:
        from playwright.sync_api import sync_playwright
        with sync_playwright() as p:
            b = p.chromium.launch(); pg = b.new_page(viewport={"width": 1100, "height": 700})
            pg.goto(base); pg.screenshot(path="shots/89_web_codigo.png")
            pg.fill("input[name=code]", codigo); pg.click("button"); time.sleep(8); pg.screenshot(path="shots/90_web_galeria.png"); b.close()
    except Exception as e: note(f"sin navegador para la captura web: {e!r}")
    back(); time.sleep(1)
    try:
        urllib.request.urlopen(base + "/", timeout=5).read(); note("SIGUE ABIERTO al salir (mal)")
    except Exception: note("al salir de la pantalla la conexion se cierra")

def t_duplicados():
    sh("cp /sdcard/Pictures/Screenshots/foto_8.jpg /sdcard/Pictures/Camera/copia_de_1.jpg")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Camera/copia_de_1.jpg")
    time.sleep(3); n0 = total(); fresh(); time.sleep(8); click("Settings", 3); bajar("Duplicates and look-alikes", 8); shot("91_duplicados")
    note(f"grupos: {texts('groups')} {texts('Identical')} {texts('Look alike')}")
    click("Move ", 6, True); note(f"borrar copias sobrantes: fotos {n0}->{total()}")

def t_renombrar():
    fresh()
    f = [p for p in fotos_en_pantalla() if 300 < p[2] < 1350]
    if len(f) < 2: swipe(540, 1600, 540, 900, 700, 2); f = [p for p in fotos_en_pantalla() if 300 < p[2] < 1350]
    note(f"para renombrar: {[p[0] for p in f[:2]]}")
    if len(f) < 2: return
    swipe(f[0][1], f[0][2], f[0][1], f[0][2], 900); tap(f[1][1], f[1][2], 1)
    click("More", 2); click("Rename", 2)
    c = find("Cancel")
    if c: tap(540, c[1] - 210, 1)
    sh("input text viaje"); time.sleep(1.5); shot("92_renombrar"); click("Rename", 6, False)
    if not sh("find /sdcard/Pictures -name 'viaje_*'").split():
        p = [(x, y) for t, d, x, y in nodes() if t == "Rename"]
        if p: tap(*p[-1], 6)
    note(f"renombrar en bloque: {sh('find /sdcard/Pictures -name viaje_*').split()}")

def t_barra():
    # con muchas fotos aparece la barra lateral: no debe tapar el boton de ajustes
    sh("mkdir -p /sdcard/Pictures/Muchas")
    for i in range(70): sh(f"cp /sdcard/Pictures/Camera/foto_1.jpg /sdcard/Pictures/Muchas/m_{i}.jpg")
    sh("cd /sdcard/Pictures/Muchas; for f in *.jpg; do am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://$PWD/$f >/dev/null; done")
    time.sleep(5); fresh(); click("layout Grid", 3)
    swipe(540, 1700, 540, 600, 300, 1.5); shot("93_barra")
    swipe(540, 700, 540, 2000, 300, 1); swipe(540, 700, 540, 2000, 300, 1)
    time.sleep(3); p = find("Settings"); note(f"ajustes: {p}")
    swipe(540, 1700, 540, 1500, 200, 0.2); swipe(540, 1500, 540, 1900, 100, 0.1)
    if p: tap(*p, 3)
    note(f"la rueda responde con la barra visible: {find('Theme') is not None}")
    shot("94_ajustes_tras_deslizar")

for test in [t_inicio, t_secciones, t_presentacion, t_mover, t_portada, t_foto, t_video, t_pistas, t_doblaje, t_disenos, t_albumes, t_boveda, t_buscar, t_organizar, t_ajustes, t_vistas, t_papelera, t_seleccion, t_editor, t_recorte, t_v14, t_unir, t_tamano, t_renombrar, t_fondo, t_conectar, t_duplicados, t_ancho, t_p30, t_barra]:
    # para repetir solo algunas pruebas: tools/solo.txt con sus nombres
    if os.path.exists("tools/solo.txt") and test.__name__ not in open("tools/solo.txt").read().split(): continue
    note(f"=== {test.__name__}")
    try: test()
    except Exception as e: note(f"ERROR en la prueba {test.__name__}: {e!r}")
note(sh("find /sdcard/Pictures -type f | sort"))
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
