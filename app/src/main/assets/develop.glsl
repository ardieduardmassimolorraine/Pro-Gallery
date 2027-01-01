// Revelado de la foto en la tarjeta gráfica: la vista previa y la copia guardada usan este mismo programa.
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

varying vec2 vUv;
uniform sampler2D uSrc;    // la foto
uniform sampler2D uWide;   // muy borrosa: luz de la zona (sombras, luces, claridad, resplandor)
uniform sampler2D uFine;   // poco borrosa: estructura
uniform sampler2D uLut;    // 256x2: curvas del usuario (fila 0) y del filtro (fila 1)
uniform sampler2D uHue;    // 360x1: tono, saturación y luz por color
uniform vec2 uSize;        // tamaño de la foto que se está revelando
uniform vec4 uTile;        // qué trozo de la foto hay en uSrc (las grandes se revelan por partes)

vec4 photo(vec2 uv) { return texture2D(uSrc, (uv - uTile.xy) / uTile.zw); }

uniform float uExposure, uBrightness, uContrast, uHighlights, uShadows, uWhites, uBlacks, uFade;
uniform vec3 uGain;        // balance de blancos, temperatura y matiz juntos
uniform float uSat, uVib, uClarity, uStructure, uSharpen, uDenoise, uVignette, uGrain;
uniform float uMix;        // 1 si la mezcla de color está en uso
uniform float uHasCurve;

uniform int uLocals;
uniform vec4 uLocA[8];     // x, y, tamaño, tipo (0 punto, 1 desde arriba, 2 desde abajo)
uniform vec4 uLocB[8];     // luz, contraste, color, calidez
uniform vec3 uLocRef[8];   // color del punto tocado

uniform float uLook;       // intensidad del filtro (0 = sin filtro)
uniform float uLookSat, uLookVib, uLookMono, uLookFade, uLookVignette, uLookGrain, uLookBloom, uLookClarity;
uniform vec3 uMonoMix;
uniform vec4 uShadowTint;  // color y fuerza
uniform vec4 uHighTint;
// efectos de cámara antigua
uniform float uAberr;      // separación de colores en los bordes
uniform float uSmear;      // color corrido de cinta
uniform float uScan;       // líneas de televisor
uniform float uLeak;       // fuga de luz
uniform float uDust;       // motas y rayas de película
uniform float uGlitch;     // franjas desplazadas

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);
float luma(vec3 c) { return dot(c, LUMA); }

vec3 lut(vec3 c, float row) {
    vec3 x = clamp(c, 0.0, 1.0) * (255.0 / 256.0) + 0.5 / 256.0;
    return vec3(texture2D(uLut, vec2(x.r, row)).r, texture2D(uLut, vec2(x.g, row)).g, texture2D(uLut, vec2(x.b, row)).b);
}

// curva en S alrededor del gris medio; k > 1 da más contraste
vec3 sCurve(vec3 c, float k) {
    vec3 lo = 0.5 * pow(max(2.0 * c, 0.0), vec3(k));
    vec3 hi = 1.0 - 0.5 * pow(max(2.0 * (1.0 - c), 0.0), vec3(k));
    return mix(lo, hi, step(0.5, c));
}

vec3 saturate3(vec3 c, float s) { return clamp(mix(vec3(luma(c)), c, s), 0.0, 1.0); }

vec3 vibrance(vec3 c, float v) {
    float spread = max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b));
    return saturate3(c, 1.0 + v * (1.0 - spread));
}

vec3 rgb2hsv(vec3 c) {
    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
    float d = q.x - min(q.w, q.y);
    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + 1.0e-6)), d / (q.x + 1.0e-6), q.x);
}

vec3 hsv2rgb(vec3 c) {
    vec3 p = abs(fract(c.xxx + vec3(1.0, 2.0 / 3.0, 1.0 / 3.0)) * 6.0 - 3.0);
    return c.z * mix(vec3(1.0), clamp(p - 1.0, 0.0, 1.0), c.y);
}

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

// quitar ruido: promedia solo con vecinos parecidos, para no borrar los bordes
vec3 denoised(vec3 c) {
    vec2 px = 1.0 / uSize;
    float spread = max(1.0, max(uSize.x, uSize.y) / 1100.0);
    float sigma = 0.035 + 0.16 * uDenoise;
    float l = luma(c), total = 0.0;
    vec3 sum = vec3(0.0);
    for (int y = -2; y <= 2; y++) {
        for (int x = -2; x <= 2; x++) {
            vec3 q = photo(vUv + vec2(float(x), float(y)) * px * spread).rgb;
            float d = (luma(q) - l) / sigma;
            float w = exp(-d * d);
            sum += q * w;
            total += w;
        }
    }
    return mix(c, sum / total, min(1.0, uDenoise * 1.6));
}

void main() {
    vec2 at = vUv;
    if (uGlitch > 0.0) {
        float band = floor(vUv.y * 34.0);
        if (hash(vec2(band, 7.0)) > 0.7) at.x += (hash(vec2(band, 3.0)) - 0.5) * 0.085 * uGlitch;
    }
    float unit = max(uSize.x, uSize.y) / uSize.x;
    vec4 src = photo(at);
    if (uSmear > 0.0) {
        // como en una cinta: la luz se mantiene y el color se corre hacia un lado
        vec2 k = vec2(uSmear * unit, 0.0);
        vec3 soft = (src.rgb + photo(at + k).rgb + photo(at - k).rgb + photo(at - 2.0 * k).rgb) * 0.25;
        src.rgb = clamp(soft + (luma(src.rgb) - luma(soft)) * 0.55, 0.0, 1.0);
    }
    if (uAberr > 0.0) {
        vec2 k = vec2(uAberr * unit, 0.0);
        src.r = photo(at + k).r;
        src.b = photo(at - k).b;
    }
    vec3 c = clamp(src.rgb / max(src.a, 0.004), 0.0, 1.0);
    vec3 original = c;
    if (uDenoise > 0.0) c = denoised(c);

    float wide = luma(texture2D(uWide, vUv).rgb);
    float here = luma(c);

    if (uSharpen > 0.0) {
        vec2 px = max(1.0, max(uSize.x, uSize.y) / 1600.0) / uSize;
        float around = luma(photo(vUv + vec2(px.x, 0.0)).rgb) + luma(photo(vUv - vec2(px.x, 0.0)).rgb) +
            luma(photo(vUv + vec2(0.0, px.y)).rgb) + luma(photo(vUv - vec2(0.0, px.y)).rgb);
        c += clamp(uSharpen * 0.9 * (4.0 * here - around), -0.25, 0.25);
    }
    if (uStructure != 0.0) c += clamp((here - luma(texture2D(uFine, vUv).rgb)) * uStructure * (uStructure > 0.0 ? 1.9 : 0.7), -0.22, 0.22);
    float clarity = uClarity + uLookClarity * uLook;
    if (clarity != 0.0) {
        float t = here * 2.0 - 1.0;
        c += (here - wide) * clarity * (clarity > 0.0 ? 1.25 : 0.65) * (1.0 - t * t * t * t);
    }
    c = clamp(c * uGain, 0.0, 1.0);

    // exposición: en pasos de luz, con los blancos suavizados para no quemarse de golpe
    if (uExposure != 0.0) {
        c *= pow(2.0, uExposure * 1.6);
        if (uExposure > 0.0) c = mix(c, 0.82 + 0.18 * (1.0 - exp(-(c - 0.82) / 0.18)), step(0.82, c));
        c = clamp(c, 0.0, 1.0);
    }
    // brillo: aclara u oscurece toda la foto con fuerza
    if (uBrightness > 0.0) c = mix(pow(c, vec3(1.0 / (1.0 + 1.9 * uBrightness))), vec3(1.0), 0.16 * uBrightness * uBrightness);
    else if (uBrightness < 0.0) c = pow(c, vec3(1.0 - 2.2 * uBrightness)) * (1.0 + 0.3 * uBrightness);

    if (uContrast > 0.0) c = sCurve(c, 1.0 + 2.0 * uContrast);
    else if (uContrast < 0.0) c = mix(sCurve(c, 1.0 / (1.0 - 1.2 * uContrast)), vec3(0.5), -0.35 * uContrast);

    if (uShadows != 0.0 || uHighlights != 0.0) {
        // se mira la luz de la zona, así las sombras suben sin aplanar la textura
        float area = clamp(mix(luma(c), wide, 0.55), 0.0, 1.0);
        float dark = 1.0 - smoothstep(0.08, 0.82, area);
        float light = smoothstep(0.22, 0.9, area);
        if (uShadows > 0.0) c = mix(c, pow(c, vec3(0.28)), dark * uShadows);
        else if (uShadows < 0.0) c = mix(c, pow(c, vec3(3.2)), dark * -uShadows);
        if (uHighlights > 0.0) c = mix(c, 1.0 - pow(1.0 - c, vec3(3.2)), light * uHighlights);
        else if (uHighlights < 0.0) c = mix(c, pow(c, vec3(3.0)), light * -uHighlights);
    }
    if (uWhites != 0.0 || uBlacks != 0.0) {
        float white = 1.0 - 0.3 * uWhites;
        float black = -0.22 * uBlacks;
        c = clamp((c - black) / (white - black), 0.0, 1.0);
    }
    if (uFade > 0.0) c = c * (1.0 - 0.3 * uFade) + 0.19 * uFade;
    if (uHasCurve > 0.5) c = lut(c, 0.25);

    if (uMix > 0.5) {
        vec3 hsv = rgb2hsv(c);
        vec3 move = texture2D(uHue, vec2(hsv.x, 0.5)).rgb * 2.0 - 1.0;
        float strength = clamp((max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b))) * 5.0, 0.0, 1.0);
        hsv.x = fract(hsv.x + move.r * 0.125 * strength + 1.0);
        hsv.y = clamp(hsv.y * (1.0 + move.g), 0.0, 1.0);
        hsv.z = clamp(hsv.z * (1.0 + move.b * 0.6 * strength), 0.0, 1.0);
        c = hsv2rgb(hsv);
    }
    if (uSat != 0.0) c = saturate3(c, 1.0 + uSat * (uSat > 0.0 ? 1.4 : 1.0));
    if (uVib != 0.0) c = vibrance(c, uVib * 1.6);

    for (int i = 0; i < 8; i++) {
        if (i >= uLocals) break;
        vec4 a = uLocA[i];
        vec4 b = uLocB[i];
        float k;
        if (a.w < 0.5) {
            float d = length((vUv - a.xy) * uSize) / (a.z * max(uSize.x, uSize.y));
            vec3 diff = original - uLocRef[i];
            float like = 1.0 / (1.0 + dot(diff, diff) * 12.0);
            k = (1.0 - smoothstep(0.25, 1.0, d)) * (0.3 + 0.7 * like);
        } else {
            float d = (a.w < 1.5 ? a.y - vUv.y : vUv.y - a.y) * uSize.y / (a.z * max(uSize.x, uSize.y));
            k = smoothstep(-0.5, 0.5, d);
        }
        if (k <= 0.0) continue;
        vec3 n = c;
        if (b.x > 0.0) n = mix(pow(n, vec3(1.0 / (1.0 + 1.6 * b.x))), vec3(1.0), 0.12 * b.x * b.x);
        else if (b.x < 0.0) n = pow(n, vec3(1.0 - 1.9 * b.x)) * (1.0 + 0.25 * b.x);
        if (b.y != 0.0) n = sCurve(n, b.y > 0.0 ? 1.0 + 1.6 * b.y : 1.0 / (1.0 - b.y));
        if (b.z != 0.0) n = saturate3(n, 1.0 + b.z * (b.z > 0.0 ? 1.4 : 1.0));
        n = clamp(n + vec3(0.2, 0.02, -0.2) * b.w, 0.0, 1.0);
        c = mix(c, n, k);
    }

    float vignette = uVignette, grain = uGrain;
    if (uLook > 0.0) {
        vec3 f = lut(c, 0.75);
        if (uLookMono > 0.5) f = lut(vec3(clamp(dot(c, uMonoMix), 0.0, 1.0)), 0.75);
        else {
            if (uLookSat != 0.0) f = saturate3(f, 1.0 + uLookSat);
            if (uLookVib != 0.0) f = vibrance(f, uLookVib);
        }
        float l = luma(f);
        f += (uShadowTint.rgb - luma(uShadowTint.rgb)) * uShadowTint.a * (1.0 - smoothstep(0.0, 0.75, l));
        f += (uHighTint.rgb - luma(uHighTint.rgb)) * uHighTint.a * smoothstep(0.25, 1.0, l);
        if (uLookFade > 0.0) f = f * (1.0 - 0.3 * uLookFade) + 0.19 * uLookFade;
        if (uLookBloom > 0.0) {
            vec3 glow = texture2D(uWide, vUv).rgb;
            glow *= smoothstep(0.25, 0.95, luma(glow));
            f = 1.0 - (1.0 - clamp(f, 0.0, 1.0)) * (1.0 - glow * uLookBloom);
        }
        c = mix(c, clamp(f, 0.0, 1.0), uLook);
        vignette = clamp(vignette + uLookVignette * uLook, 0.0, 1.0);
        grain = clamp(grain + uLookGrain * uLook, 0.0, 1.0);
    }

    vec2 shape = uSize / max(uSize.x, uSize.y);
    if (uLeak > 0.0) {
        // luz que se coló en la cámara: naranja por un lado y rojizo por el otro
        float a = 1.0 - smoothstep(0.0, 0.85, length((vUv - vec2(-0.08, 0.3)) * vec2(1.5, 0.9)));
        float b = 1.0 - smoothstep(0.0, 0.7, length((vUv - vec2(1.1, 0.82)) * vec2(1.3, 1.0)));
        float s = 1.0 - smoothstep(0.0, 0.24, abs(vUv.x - 0.04 - vUv.y * 0.1));
        vec3 leak = vec3(1.0, 0.46, 0.08) * a * 0.95 + vec3(1.0, 0.12, 0.3) * b * 0.65 + vec3(1.0, 0.75, 0.25) * s * 0.4;
        c = 1.0 - (1.0 - clamp(c, 0.0, 1.0)) * (1.0 - clamp(leak * uLeak, 0.0, 1.0));
    }
    if (uDust > 0.0) {
        vec2 spot = vUv * shape * 130.0;
        vec2 cell = floor(spot);
        float pick = hash(cell + 3.0);
        if (pick > 0.992) {
            float dot1 = 1.0 - smoothstep(0.12, 0.42, length(fract(spot) - 0.5));
            c = mix(c, vec3(pick > 0.996 ? 0.96 : 0.05), dot1 * 0.85 * uDust);
        }
        float column = floor(vUv.x * shape.x * 420.0);
        if (hash(vec2(column, 11.0)) > 0.992 && hash(vec2(column, floor(vUv.y * 3.0))) > 0.35) c += 0.22 * uDust;
    }
    if (uScan > 0.0) {
        float line = sin(vUv.y * shape.y * 230.0 * 3.14159);
        c *= 1.0 - uScan * 0.32 * line * line;
        c += uScan * 0.05;
    }

    if (vignette > 0.0) {
        float d = length(vUv - 0.5) * 1.41421;
        c *= 1.0 - vignette * 0.92 * smoothstep(0.28, 1.02, d);
    }
    if (grain > 0.0) {
        // el grano se mide sobre la foto, para que la copia guardada salga igual que la vista previa
        vec2 cell = floor(vUv * uSize / max(uSize.x, uSize.y) * 900.0);
        float n = hash(cell) + hash(cell + 17.0) - 1.0;
        c += n * grain * 0.2 * (1.0 - 0.6 * abs(luma(c) * 2.0 - 1.0));
    }
    gl_FragColor = vec4(clamp(c, 0.0, 1.0) * src.a, src.a);
}
