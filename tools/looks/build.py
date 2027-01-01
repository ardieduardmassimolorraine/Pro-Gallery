# Genera Looks.kt a partir de looks.py:  python3 tools/looks/build.py
import os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
from looks import LOOKS, GROUPS

def f(v): return f"{float(v)}f"
def ints(p): return "intArrayOf(" + ", ".join(str(v) for v in p) + ")"
def floats(p): return "floatArrayOf(" + ", ".join(f(v) for v in p) + ")"

lines = []
for l in LOOKS:
    args = [f'"{l["es"]}"', str(l["group"])]
    for k in ("m", "r", "g", "b"):
        if k in l: args.append(f"{k} = {ints(l[k])}")
    for k in ("sat", "vib", "clarity", "bloom", "fade", "vignette", "grain"):
        if k in l: args.append(f"{k} = {f(l[k])}")
    if "mono" in l: args.append(f"mono = {floats(l['mono'])}")
    if "shadow" in l: args.append(f"shadow = {floats(l['shadow'])}")
    if "high" in l: args.append(f"high = {floats(l['high'])}")
    for k in ("aberr", "smear", "scan", "leak", "dust", "glitch"):
        if k in l: args.append(f"{k} = {f(l[k])}")
    if "stamp" in l: args.append(f"stamp = {l['stamp']}")
    if l.get("glint"): args.append("glint = true")
    lines.append("        FilterPreset(" + ", ".join(args) + ")")

out = '''package com.progallery.app

// Archivo generado por tools/looks/build.py: los filtros se editan en tools/looks/looks.py

/**
 * Un filtro. [name] es su nombre en español (así se guarda), [group] su familia (-1 el original);
 * m, r, g, b son puntos de curva (entrada, salida) de 0 a 255.
 */
class FilterPreset(
    val name: String, val group: Int,
    val m: IntArray? = null, val r: IntArray? = null, val g: IntArray? = null, val b: IntArray? = null,
    val sat: Float = 0f, val vib: Float = 0f, val clarity: Float = 0f, val bloom: Float = 0f, val fade: Float = 0f,
    val vignette: Float = 0f, val grain: Float = 0f, val mono: FloatArray? = null,
    val shadow: FloatArray? = null, val high: FloatArray? = null,
    /* efectos de cámara antigua: colores separados, color corrido, líneas, fuga de luz, motas, franjas */
    val aberr: Float = 0f, val smear: Float = 0f, val scan: Float = 0f, val leak: Float = 0f, val dust: Float = 0f, val glitch: Float = 0f,
    /** fecha impresa: 1 como cámara digital, 2 como videocámara */
    val stamp: Int = 0,
    /** estrellas en los puntos de luz */
    val glint: Boolean = false
)

object Filters {
    /** las familias de filtros, en inglés y en español */
    val groups = listOf(''' + ", ".join(f'"{en}" to "{es}"' for es, en in GROUPS) + ''')

    val all: List<FilterPreset> = listOf(
''' + ",\n".join(lines) + '''
    )

    /** el filtro que tiene ese nombre; los de versiones anteriores van al más parecido */
    fun indexOf(name: String): Int {
        val wanted = when (name) { "Película" -> "Fuji"; "Retro" -> "Años 90"; "Bosque" -> "Esmeralda"; "Frío" -> "Invierno"; "Noche" -> "Hora azul"; else -> name }
        return all.indexOfFirst { it.name == wanted }.coerceAtLeast(0)
    }
}
'''
open(os.path.join(HERE, "../../app/src/main/java/com/progallery/app/Looks.kt"), "w").write(out)
english = {l["es"]: l["en"] for l in LOOKS}
print(english)
