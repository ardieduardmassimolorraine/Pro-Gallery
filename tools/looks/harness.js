// las mismas cuentas que hace Gpu.kt para preparar las texturas y los valores
function curveTable(p) {
  const n = p.length / 2
  if (n < 2) return Array.from({length: 256}, (_, i) => i / 255)
  const xs = [], ys = []
  for (let i = 0; i < n; i++) { xs.push(p[i * 2]); ys.push(p[i * 2 + 1]) }
  const d = []; for (let i = 0; i < n - 1; i++) d.push((ys[i + 1] - ys[i]) / Math.max(0.001, xs[i + 1] - xs[i]))
  const m = new Array(n).fill(0); m[0] = d[0]; m[n - 1] = d[n - 2]
  for (let i = 1; i < n - 1; i++) m[i] = d[i - 1] * d[i] <= 0 ? 0 : (d[i - 1] + d[i]) / 2
  for (let i = 0; i < n - 1; i++) {
    if (d[i] === 0) { m[i] = 0; m[i + 1] = 0; continue }
    const a = m[i] / d[i], b = m[i + 1] / d[i], q = a * a + b * b
    if (q > 9) { const t = 3 / Math.sqrt(q); m[i] = t * a * d[i]; m[i + 1] = t * b * d[i] }
  }
  return Array.from({length: 256}, (_, k) => {
    const x = k / 255
    if (x <= xs[0]) return ys[0]
    if (x >= xs[n - 1]) return ys[n - 1]
    let i = 0; while (i < n - 2 && x > xs[i + 1]) i++
    const h = Math.max(0.001, xs[i + 1] - xs[i]), t = (x - xs[i]) / h, t2 = t * t, t3 = t2 * t
    return Math.min(1, Math.max(0, (2*t3 - 3*t2 + 1) * ys[i] + (t3 - 2*t2 + t) * h * m[i] + (-2*t3 + 3*t2) * ys[i + 1] + (t3 - t2) * h * m[i + 1]))
  })
}
const clamp01 = v => Math.min(1, Math.max(0, v))
function lutRow(l) {
  const points = k => l && l[k] ? curveTable(l[k].map(v => v / 255)) : null
  const master = points('m'), own = [points('r'), points('g'), points('b')]
  return Array.from({length: 256}, (_, v) => [0, 1, 2].map(c => {
    let x = v / 255
    if (master) x = master[Math.round(x * 255)]
    if (own[c]) x = own[c][Math.round(clamp01(x) * 255)]
    return Math.round(clamp01(x) * 255)
  }))
}
function texture(gl, unit, w, h, pixels, linear) {
  const t = gl.createTexture()
  gl.activeTexture(gl.TEXTURE0 + unit); gl.bindTexture(gl.TEXTURE_2D, t)
  if (pixels instanceof HTMLElement) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, pixels)
  else gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, pixels)
  for (const k of [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T]) gl.texParameteri(gl.TEXTURE_2D, k, gl.CLAMP_TO_EDGE)
  for (const k of [gl.TEXTURE_MIN_FILTER, gl.TEXTURE_MAG_FILTER]) gl.texParameteri(gl.TEXTURE_2D, k, linear ? gl.LINEAR : gl.NEAREST)
  return t
}
function shrink(img, w) {
  // reducir por mitades da un promedio de verdad
  let src = img, cw = img.width, ch = img.height
  const h = Math.max(1, Math.round(w * img.height / img.width))
  while (cw / 2 > w) { cw = Math.floor(cw / 2); ch = Math.floor(ch / 2); const c = document.createElement('canvas'); c.width = cw; c.height = ch; c.getContext('2d').drawImage(src, 0, 0, cw, ch); src = c }
  const c = document.createElement('canvas'); c.width = w; c.height = h
  const x = c.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(src, 0, 0, w, h); return c
}
function box(img, passes) {
  const x = img.getContext('2d'), w = img.width, h = img.height, d = x.getImageData(0, 0, w, h)
  for (let p = 0; p < passes; p++) {
    const s = d.data.slice()
    for (let y = 0; y < h; y++) for (let i = 0; i < w; i++) for (let c = 0; c < 3; c++) {
      let t = 0
      for (let dy = -1; dy <= 1; dy++) for (let dx = -1; dx <= 1; dx++)
        t += s[(Math.min(h - 1, Math.max(0, y + dy)) * w + Math.min(w - 1, Math.max(0, i + dx))) * 4 + c]
      d.data[(y * w + i) * 4 + c] = t / 9
    }
  }
  x.putImageData(d, 0, 0); return img
}
const load = src => new Promise(ok => { const i = new Image(); i.onload = () => ok(i); i.src = src })

async function run(shader, photos, jobs) {
  const canvas = document.getElementById('c')
  const gl = canvas.getContext('webgl', {preserveDrawingBuffer: true, premultipliedAlpha: true})
  const compile = (type, src) => { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s)
    if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s)); return s }
  const prog = gl.createProgram()
  gl.attachShader(prog, compile(gl.VERTEX_SHADER, 'attribute vec2 aPos; varying vec2 vUv; uniform float uFlip; void main() { vUv = vec2(aPos.x * 0.5 + 0.5, 0.5 - aPos.y * 0.5); gl_Position = vec4(aPos, 0.0, 1.0); }'))
  gl.attachShader(prog, compile(gl.FRAGMENT_SHADER, shader))
  gl.linkProgram(prog)
  if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(prog))
  gl.useProgram(prog)
  const buf = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, buf)
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW)
  const a = gl.getAttribLocation(prog, 'aPos'); gl.enableVertexAttribArray(a); gl.vertexAttribPointer(a, 2, gl.FLOAT, false, 0, 0)
  const loc = n => gl.getUniformLocation(prog, n)
  const out = []
  const pics = []
  for (const p of photos) pics.push(await load(p))
  for (const job of jobs) {
    const row = []
    for (const img of pics) {
      canvas.width = img.width; canvas.height = img.height
      gl.viewport(0, 0, img.width, img.height)
      const l = job.look || {}, adj = job.adj || {}
      texture(gl, 0, 0, 0, img, true)
      texture(gl, 1, 0, 0, box(shrink(img, 48), 4), true)
      texture(gl, 2, 0, 0, box(shrink(img, Math.max(8, img.width >> 2)), 2), true)
      const lut = new Uint8Array(256 * 2 * 4)
      lutRow(null).forEach((c, i) => lut.set([...c, 255], i * 4))
      lutRow(l).forEach((c, i) => lut.set([...c, 255], (256 + i) * 4))
      texture(gl, 3, 256, 2, lut, false)
      texture(gl, 4, 1, 1, new Uint8Array([128, 128, 128, 255]), false)
      ;['uSrc', 'uWide', 'uFine', 'uLut', 'uHue'].forEach((n, i) => gl.uniform1i(loc(n), i))
      gl.uniform2f(loc('uSize'), img.width, img.height); gl.uniform4f(loc('uTile'), 0, 0, 1, 1)
      const v = n => (adj[n] || 0) / 100
      for (const [u, n] of [['uExposure','exposure'],['uBrightness','brightness'],['uContrast','contrast'],['uHighlights','highlights'],['uShadows','shadows'],['uWhites','whites'],['uBlacks','blacks'],['uFade','fade'],['uSat','saturation'],['uVib','vibrance'],['uClarity','clarity'],['uStructure','structure'],['uSharpen','sharpen'],['uDenoise','denoise'],['uVignette','vignette'],['uGrain','grain']]) gl.uniform1f(loc(u), v(n))
      const t = v('warmth'), m = v('tint')
      gl.uniform3f(loc('uGain'), (1 + 0.38 * t) * (1 + 0.14 * m), (1 + 0.04 * t) * (1 - 0.28 * m), (1 - 0.38 * t) * (1 + 0.14 * m))
      gl.uniform1f(loc('uMix'), 0); gl.uniform1f(loc('uHasCurve'), 0); gl.uniform1i(loc('uLocals'), 0)
      gl.uniform1f(loc('uLook'), job.look && job.look.group >= 0 ? job.amt : 0)
      for (const [u, n] of [['uLookSat','sat'],['uLookVib','vib'],['uLookFade','fade'],['uLookVignette','vignette'],['uLookGrain','grain'],['uLookBloom','bloom'],['uLookClarity','clarity']]) gl.uniform1f(loc(u), l[n] || 0)
      gl.uniform1f(loc('uLookMono'), l.mono ? 1 : 0)
      for (const [u, n] of [['uAberr','aberr'],['uSmear','smear'],['uScan','scan'],['uLeak','leak'],['uDust','dust'],['uGlitch','glitch']]) gl.uniform1f(loc(u), l[n] || 0)
      gl.uniform3f(loc('uMonoMix'), ...(l.mono || [0.3, 0.6, 0.1]))
      gl.uniform4f(loc('uShadowTint'), ...(l.shadow || [0, 0, 0, 0]))
      gl.uniform4f(loc('uHighTint'), ...(l.high || [0, 0, 0, 0]))
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4)
      row.push(canvas.toDataURL('image/png'))
    }
    out.push(row)
  }
  return out
}
