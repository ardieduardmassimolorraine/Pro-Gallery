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
start(); shot("01_inicio")
tap(180, 520, 4); shot("02_abrir")
open("shots/crash.txt", "wb").write(adb("logcat", "-d", "-b", "crash"))
