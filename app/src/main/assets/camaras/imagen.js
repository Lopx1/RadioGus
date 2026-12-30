// Mejora la imagen de las cámaras que se ven en su página, en la placa de video: un lienzo arriba del video, que sigue
// andando abajo. Si algo falla se saca, y queda el video como estaba. Es la versión liviana de lo que hace la app Cámaras de la
// PC (noche.js y nitida.js), para la tele y el teléfono: lee pocos puntos por cada uno que dibuja.
// En orden: de noche junta los cuadros seguidos (saca el grano) y levanta las sombras; saca los escalones de color; agranda;
// afila; y en La Mano corrige el color. Los pasos `agrandar` (EASU) y `afilar` (RCAS) son FSR 1, pasado a WebGL de ffx_fsr1.h:
// Copyright (c) 2021 Advanced Micro Devices, Inc. All rights reserved. Permission is hereby granted, free of charge, to any
// person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software
// without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense,
// and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the
// following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial
// portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
// NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL
// THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT
// OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
(() => {
  if (window.__mrImagen) return;
  const D = document, L = D.createElement('canvas'); L.id = 'mr-imagen';
  let gl = null, roto = '', prog = {}, hojas = {}, entrada = null, fino = false;
  let video = null, turno = 0, o = {}, clave = '', hay = false, cero = true, curva = 0, medido = 0, lectura = null, niv = null, nivCuando = 0;
  let dibujados = 0, primero = 0, ultimoCuadro = 0, llegados = 0, flojas = 0, placa = 0, cadaCuanto = 40, desde = 0, vuelta = 0;
  const M = [48, 27], mide = D.createElement('canvas'); mide.width = 96; mide.height = 54;

  // Colores en media precisión (la placa de la tele rinde el doble); los lugares, en precisión entera
  const CABEZA = `#version 300 es
precision mediump float; precision highp int; precision mediump sampler2D; in highp vec2 u; out vec4 s;
const vec3 LUZ = vec3(.213, .715, .072);
float azar(highp vec2 q) { return fract(52.9829189 * fract(dot(q, vec2(.06711056, .00583715)))); }\n`;
  const VECINOS = [['b', 0, -1], ['c', 1, -1], ['e', -1, 0], ['f', 0, 0], ['g', 1, 0], ['h', 2, 0], ['i', -1, 1], ['j', 0, 1], ['k', 1, 1], ['l', 2, 1], ['n', 0, 2], ['o', 1, 2]];
  const LIMPIAR = `uniform vec3 neg, gana; uniform float velo; uniform sampler2D bruma;
vec3 niebla(highp vec2 p, float f) { if (velo <= 0.) return vec3(0.); vec3 b = texture(bruma, p).rgb; return min(max(b, dot(b, LUZ) * .93) * velo * f, .75); }
vec3 limpiar(vec3 c, vec3 b, float f) { c = max(c - b, 0.) / (1. - b); return max(c - neg * f, 0.) * mix(vec3(1.), gana, f); }\n`;
  // EASU, en dos partes: las funciones, y la cuenta con los 12 vecinos ya leídos
  const EASU = `uniform sampler2D a; uniform highp vec4 m; ivec2 T; vec3 ver(ivec2 p) { return texelFetch(a, clamp(p, ivec2(0), T - 1), 0).rgb; } float luz(vec3 c) { return c.b * .5 + (c.r * .5 + c.g); }
void borde(inout vec2 dir, inout float len, float w, float lA, float lB, float lC, float lD, float lE) {
float d = lD - lB, k = clamp(abs(d) / max(max(abs(lD - lC), abs(lC - lB)), 1e-3), 0., 1.); dir.x += d * w; len += k * k * w;
d = lE - lA; k = clamp(abs(d) / max(max(abs(lE - lC), abs(lC - lA)), 1e-3), 0., 1.); dir.y += d * w; len += k * k * w; }
void toma(inout vec3 aC, inout float aW, vec2 q, vec2 dir, vec2 len, float lob, float clp, vec3 c) {
vec2 v = vec2(dot(q, dir), dot(q, vec2(-dir.y, dir.x))) * len; float d2 = min(dot(v, v), clp), wB = .4 * d2 - 1., wA = lob * d2 - 1.;
wB *= wB; wA *= wA; float w = (1.5625 * wB - .5625) * wA; aC += c * w; aW += w; }
`;
  const BUSCAR = `vec2 dir = vec2(0.); float len = 0.;
borde(dir, len, (1. - pp.x) * (1. - pp.y), bL, eL, fL, gL, jL); borde(dir, len, pp.x * (1. - pp.y), cL, fL, gL, hL, kL);
borde(dir, len, (1. - pp.x) * pp.y, fL, iL, jL, kL, nL); borde(dir, len, pp.x * pp.y, gL, jL, kL, lL, oL);
dir *= 16.; float r = dot(dir, dir); dir = r < 1. / 128. ? vec2(1., 0.) : dir * inversesqrt(r); len *= .5; len *= len;
vec2 len2 = vec2(1. + (1. / max(abs(dir.x), abs(dir.y)) - 1.) * len, 1. - .5 * len); float lob = .5 + (.21 - .5) * len, clp = 1. / lob; vec3 aC = vec3(0.); float aW = 0.;
${VECINOS.map(([n, x, y]) => `toma(aC, aW, vec2(${x}, ${y}) - pp, dir, len2, lob, clp, ${n});`).join('\n')}`;
  // RCAS: cuánto afilar el punto `e` según sus cuatro vecinos
  const FILO = `float luz(vec3 c) { return c.b * .5 + (c.r * .5 + c.g); }
vec3 filo(vec3 e, vec3 b, vec3 d, vec3 f, vec3 h, float fuerza) {
float bL = luz(b), dL = luz(d), eL = luz(e), fL = luz(f), hL = luz(h), alto = max(max(bL, dL), max(fL, hL)), bajo = min(min(bL, dL), min(fL, hL)), nz = .25 * (bL + dL + fL + hL) - eL;
nz = 1. - .5 * clamp(abs(nz) / max(max(alto, eL) - min(bajo, eL), 1e-3), 0., 1.);
vec3 mn = min(min(b, d), min(f, h)), mx = max(max(b, d), max(f, h)), hMin = min(mn, e) / max(4. * mx, 1e-3), hMax = (1. - max(mx, e)) / min(4. * mn - 4., -1e-3), lo = max(-hMin, hMax);
float solo = max(eL - alto, bajo - eL), lobe = max(-.1875, min(max(max(lo.r, lo.g), lo.b), 0.)) * fuerza * nz * (1. - smoothstep(0., .02, solo)); // un punto suelto es grano, no un borde
return (lobe * (b + d + h + f) + e) / (4. * lobe + 1.); }\n`;
  // Lo último: el color de La Mano, y medio escalón de azar para que los degradés no hagan bandas. `q`: lugar en la imagen, de 0 a 1
  const FIN = `uniform vec3 orilla, abajo, estira;
vec4 fin(vec3 e, highp vec2 q) { if (estira.z > 0.) { q.y = 1. - q.y; float z = pow(min(1., length((q - vec2(.47, .45)) / vec2(.55, .75))), 1.6), y = clamp((q.y - .45) / .3, 0., 1.);
e *= clamp((1. + z * orilla) * (1. + y * abajo), .9, 1.1); e = (mix(vec3(dot(e, LUZ)), e, estira.z) - estira.x) / (estira.y - estira.x); }
return vec4(clamp(e + (azar(gl_FragCoord.xy) - .5) / 255., 0., 1.), 1.); }\n`;
  const PASOS = {
    // Promedio de cuadros. En alfa, cuántos van sumados. El cambio se mide en una zona, así el grano se cancela
    sumar: `precision highp float; uniform highp sampler2D v, a; uniform float n, r; uniform vec2 px; uniform bool cero;
void main() { vec3 c = texture(v, u).rgb; if (cero) { s = vec4(c, 1.); return; } vec4 p = texture(a, u); vec3 d = (c - p.rgb) * .5;
for (int i = 0; i < 4; i++) { vec2 q = u + vec2(i < 2 ? -1.5 : 1.5, (i & 1) == 0 ? -1.5 : 1.5) * px; d += texture(v, q).rgb - texture(a, q).rgb; }
d = abs(d / 4.5); float m = smoothstep(r, r * 2.5, max(dot(d, LUZ), max(d.r, max(d.g, d.b)) * .6)), k = mix(min(p.a + 1., n), 1., m); s = vec4(mix(p.rgb, c, 1. / k), k); }`,
    achicar: `uniform sampler2D a; uniform highp vec2 px; void main() { s = vec4(0.); for (int y = 0; y < 4; y++) for (int x = 0; x < 4; x++) s += vec4(texture(a, u + (vec2(x, y) - 1.5) * px * 2.).rgb, 1.) / 16.; }`,
    minimo: `uniform sampler2D a; uniform highp vec2 paso; void main() { s = vec4(1.); for (int i = -7; i <= 7; i++) s = min(s, texture(a, u + float(i) * paso)); }`,
    borrar: `precision highp float; uniform highp sampler2D a; uniform vec2 paso; void main() { vec4 t = vec4(0.); float w = 0.; for (int i = -6; i <= 6; i++) { float k = exp(-float(i * i) / 18.); t += k * texture(a, u + float(i) * paso); w += k; } s = t / w; }`,
    chica: LIMPIAR + `uniform sampler2D a; void main() { float k = dot(limpiar(texture(a, u).rgb, niebla(u, 1.), 1.), LUZ); s = vec4(k, k * k, 0., 1.); }`,
    recta: `precision highp float; uniform highp sampler2D a; void main() { vec2 m = texture(a, u).rg; float e = max(m.g - m.r * m.r, 0.), k = e / (e + .0025); s = vec4(k, m.r * (1. - k), m.r, 1.); }`,
    copiar: 'uniform sampler2D a; void main() { s = vec4(texture(a, u).rgb, 1.); }',
    // Levanta las sombras según la luz de cada zona, sin quemar los focos. El color manchado sale de la copia chica
    color: LIMPIAR + `uniform sampler2D a, b, chico; uniform highp vec2 px; uniform float sat, f, curva, hasta, det, n, liso, t;
void main() { vec4 o = texture(a, u); vec3 B = niebla(u, f), c = limpiar(o.rgb, B, f); float l = dot(c, LUZ), W = 1.; vec3 S = c;
float suelto = liso + .05 * (1. - smoothstep(1., n * .5, o.a)); suelto = 1. / (suelto * suelto);
if (o.a < n * .5) for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) if (x != 0 || y != 0) { vec3 q = limpiar(texture(a, u + vec2(x, y) * px * 1.3).rgb, B, f); float d = dot(q, LUZ) - l; float k = .7 * exp(-min(d * d * suelto, 12.)); S += k * q; W += k; }
S /= W; float ls = dot(S, LUZ); vec3 C = limpiar(texture(chico, u).rgb, B, f); float lc = dot(C, LUZ), e = (lc - ls) * 16.; C -= lc;
vec3 r = ls + mix(S - ls, C, .6 * f * exp(-min(e * e, 12.))); vec2 k = texture(b, u).rg; float luz = clamp(k.r * ls + k.g, .002, 1.);
float g = 1. + curva * exp(-luz / hasta) * f; g *= pow(clamp(ls / luz, .3, 3.), det * f * smoothstep(.02, .15, luz)); r *= g;
float fin = dot(r, LUZ); r = fin + (r - fin) * mix(1., sat, f); float alto = max(r.r, max(r.g, r.b)); if (alto > 1.) r = mix(r / alto, vec3(1.), min(1., (alto - 1.) * .6));
s = vec4(r + (azar(gl_FragCoord.xy + t) - .5) / 255., 1.); }`,
    // Escalones de color en el cielo: si cuatro puntos lejanos, en cruz, son casi iguales a este, es un degradé y va el promedio
    bandas: `uniform sampler2D a; uniform highp vec2 px; void main() { highp vec2 p = gl_FragCoord.xy; vec3 e = texture(a, u).rgb; float g = azar(p + 37.) * 6.2832; highp float d = .012 / px.x * (.4 + .6 * azar(p.yx + 11.));
highp vec2 A = d * vec2(cos(g), sin(g)) * px, B = d * vec2(-sin(g), cos(g)) * px; vec3 m1 = texture(a, u + A).rgb, m2 = texture(a, u - A).rgb, m3 = texture(a, u + B).rgb, m4 = texture(a, u - B).rgb;
vec3 z = max(max(abs(m1 - e), abs(m2 - e)), max(abs(m3 - e), abs(m4 - e))); s = vec4(max(z.r, max(z.g, z.b)) < .014 ? (m1 + m2 + m3 + m4) * .25 : e, 1.); }`,
    agrandar: EASU + `void main() { T = textureSize(a, 0); highp vec2 q = gl_FragCoord.xy * m.xy + m.zw - .5, fp = floor(q); vec2 pp = q - fp; ivec2 p = ivec2(fp);
${VECINOS.map(([n, x, y]) => `vec3 ${n} = ver(p + ivec2(${x}, ${y})); float ${n}L = luz(${n});`).join('\n')}
${BUSCAR}
s = vec4(clamp(aC / aW, min(min(f, g), min(j, k)), max(max(f, g), max(j, k))), 1.); }`,
    // Para la placa de la tele, que rinde más con pasadas cortas que con una larga: afila al tamaño del video, que son menos de la
    // mitad de los puntos, y el agrandado lo hace la propia placa. Buscar los bordes (EASU) ahí tarda más de lo que dura un cuadro
    filo: FILO + `uniform sampler2D a; uniform highp vec2 px; uniform float fuerza; void main() { s = vec4(filo(texture(a, u).rgb, texture(a, u - vec2(0., px.y)).rgb, texture(a, u - vec2(px.x, 0.)).rgb, texture(a, u + vec2(px.x, 0.)).rgb, texture(a, u + vec2(0., px.y)).rgb, fuerza), 1.); }`,
    salida: `uniform sampler2D a; uniform highp vec4 m; void main() { s = vec4(texture(a, gl_FragCoord.xy * m.xy + m.zw).rgb + (azar(gl_FragCoord.xy) - .5) / 255., 1.); }`,
    salidaColor: FIN + `uniform sampler2D a; uniform highp vec4 m; void main() { highp vec2 q = gl_FragCoord.xy * m.xy + m.zw; s = fin(texture(a, q).rgb, q); }`,
    afilar: FILO + FIN + `uniform sampler2D a; uniform highp vec4 m; uniform highp vec2 px; uniform float fuerza; void main() { vec3 e = texture(a, u).rgb;
if (fuerza > 0.) e = filo(e, texture(a, u - vec2(0., px.y)).rgb, texture(a, u - vec2(px.x, 0.)).rgb, texture(a, u + vec2(px.x, 0.)).rgb, texture(a, u + vec2(0., px.y)).rgb, fuerza); s = fin(e, gl_FragCoord.xy * m.xy + m.zw); }`,
  };

  function armar() {
    if (gl || roto) return;
    try {
      gl = L.getContext('webgl2', { alpha: false, antialias: false, depth: false, stencil: false, powerPreference: 'high-performance' });
      if (!gl) throw new Error('sin WebGL 2');
      fino = !!gl.getExtension('EXT_color_buffer_float') || !!gl.getExtension('EXT_color_buffer_half_float');
      gl.bindVertexArray(gl.createVertexArray());
    } catch (e) { fallo(e); }
  }
  const usar = (k) => { // cada paso se prepara la primera vez que hace falta
    if (prog[k]) return prog[k];
    const p = gl.createProgram();
    for (const [t, c] of [[gl.VERTEX_SHADER, '#version 300 es\nout highp vec2 u; void main() { u = vec2(gl_VertexID & 1, gl_VertexID >> 1) * 2.; gl_Position = vec4(u * 2. - 1., 0., 1.); }'], [gl.FRAGMENT_SHADER, CABEZA + PASOS[k]]]) {
      const q = gl.createShader(t); gl.shaderSource(q, c); gl.compileShader(q); if (!gl.getShaderParameter(q, gl.COMPILE_STATUS)) throw new Error(k + ': ' + gl.getShaderInfoLog(q)); gl.attachShader(p, q);
    }
    gl.linkProgram(p); if (!gl.getProgramParameter(p, gl.LINK_STATUS)) throw new Error(k + ': ' + gl.getProgramInfoLog(p));
    return prog[k] = { p, u: {} };
  };
  function textura() { const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); for (const [a, b] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, a, b); return t; }
  function hoja(n, w, h, f) { // se reusa mientras no cambie de tamaño
    const v = hojas[n]; if (v && v.w === w && v.h === h) return v;
    if (v) { gl.deleteTexture(v.t); gl.deleteFramebuffer(v.b); }
    gl.activeTexture(gl.TEXTURE0); const t = textura(), b = gl.createFramebuffer(); gl.texStorage2D(gl.TEXTURE_2D, 1, f, w, h); gl.bindFramebuffer(gl.FRAMEBUFFER, b); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0);
    return hojas[n] = { t, b, w, h };
  }
  function pasar(k, a, datos) {
    const g = usar(k); gl.useProgram(g.p); gl.bindFramebuffer(gl.FRAMEBUFFER, a ? a.b : null); gl.viewport(0, 0, a ? a.w : L.width, a ? a.h : L.height);
    gl.invalidateFramebuffer(gl.FRAMEBUFFER, [a ? gl.COLOR_ATTACHMENT0 : gl.COLOR]); let i = 0; // la placa no tiene que traer lo que había
    for (const n in datos) {
      const d = datos[n], l = g.u[n] ??= gl.getUniformLocation(g.p, n);
      if (d instanceof WebGLTexture) { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, d); gl.uniform1i(l, i++); }
      else if (Array.isArray(d)) gl['uniform' + d.length + 'fv'](l, d); else if (typeof d === 'boolean') gl.uniform1i(l, d); else gl.uniform1f(l, d);
    }
    gl.drawArrays(gl.TRIANGLES, 0, 3);
  }
  // Lee una copia chica sin frenar la placa: se pide ahora y se mira cuando llegó
  function espiar(tex, alLlegar) {
    if (lectura) {
      const e = gl.clientWaitSync(lectura.s, 0, 0); if (e === gl.TIMEOUT_EXPIRED) return;
      const l = new Uint8Array(M[0] * M[1] * 4); gl.bindBuffer(gl.PIXEL_PACK_BUFFER, lectura.b); gl.getBufferSubData(gl.PIXEL_PACK_BUFFER, 0, l); gl.bindBuffer(gl.PIXEL_PACK_BUFFER, null); gl.deleteSync(lectura.s); gl.deleteBuffer(lectura.b); const f = lectura.f; lectura = null; f(l); return;
    }
    if (!alLlegar) return;
    pasar('copiar', hoja('espia', M[0], M[1], gl.RGBA8), { a: tex }); const b = gl.createBuffer(); gl.bindBuffer(gl.PIXEL_PACK_BUFFER, b); gl.bufferData(gl.PIXEL_PACK_BUFFER, M[0] * M[1] * 4, gl.STREAM_READ);
    gl.readPixels(0, 0, M[0], M[1], gl.RGBA, gl.UNSIGNED_BYTE, 0); gl.bindBuffer(gl.PIXEL_PACK_BUFFER, null); lectura = { b, s: gl.fenceSync(gl.SYNC_GPU_COMMANDS_COMPLETE, 0), f: alLlegar }; gl.flush();
  }
  // De noche: `n` son los valores de la cámara (los mismos nombres que en la app de la PC)
  function noche(n, w, h, px) {
    const neg = n.neg || [0, 0, 0], gana = n.gana || [1, 1, 1], f = o.f, MF = gl.RGBA16F;
    if (hojas.a?.w !== w || hojas.a?.h !== h) cero = true;
    let A = hoja('a', w, h, MF), B = hoja('b', w, h, MF);
    pasar('sumar', B, { v: entrada, a: A.t, n: n.cuadros, r: n.ruido, px, cero }); [hojas.a, hojas.b] = [B, A]; A = B; cero = false;
    if (n.grano) return A.t; // solo el grano: los colores no se tocan
    const cw = Math.ceil(w / 8), ch = Math.ceil(h / 8), chico = hoja('chico', cw, ch, MF); pasar('achicar', chico, { a: A.t, px });
    const velo = n.velo || 0, quita = { neg, gana, velo }; let v = hoja('v', cw, ch, MF), x = hoja('x', cw, ch, MF);
    if (velo) {
      const z = Math.max(1, ch / 135), X = z / cw, Y = z / ch; pasar('minimo', v, { a: chico.t, paso: [X, 0] }); pasar('minimo', x, { a: v.t, paso: [0, Y] });
      for (const k of [1, 2]) { pasar('borrar', v, { a: x.t, paso: [X * k, 0] }); pasar('borrar', x, { a: v.t, paso: [0, Y * k] }); }
    }
    quita.bruma = velo ? x.t : chico.t;
    const c = hoja('c', cw, ch, MF), d = hoja('d', cw, ch, MF); pasar('chica', c, { a: chico.t, ...quita });
    const ahora = performance.now(); if (lectura) espiar(); else if (!medido || ahora - medido > 2000) espiar(c.t, (l) => {
      const q = []; for (let i = 0; i < l.length; i += 4) q.push(l[i] / 255); q.sort((a, b) => a - b); const medio = Math.max(0.01, q[q.length >> 1]);
      const a = Math.min(n.sube, Math.max(0, (n.meta / medio - 1) * Math.exp(medio / n.hasta))); curva = medido ? curva + (a - curva) * 0.2 : a; medido = performance.now(); // de a poco, para que no salte
    });
    const cx = [1.5 / cw, 0], cy = [0, 1.5 / ch];
    pasar('borrar', d, { a: c.t, paso: cx }); pasar('borrar', c, { a: d.t, paso: cy }); pasar('recta', d, { a: c.t }); pasar('borrar', c, { a: d.t, paso: cx }); pasar('borrar', d, { a: c.t, paso: cy });
    const r = hoja('revelada', w, h, gl.RGB10_A2);
    pasar('color', r, { a: A.t, b: d.t, chico: chico.t, px, ...quita, sat: n.sat ?? 1, f, curva, hasta: n.hasta, det: n.detalle ?? 0.25, n: n.cuadros, liso: n.liso ?? 0.015, t: vuelta = (vuelta + 5.588) % 64 });
    return r.t;
  }
  // La Mano: el negro y el blanco se miden en la imagen cada 5 segundos y se estiran de a poco
  function nivelar(v) {
    if (niv && Date.now() - nivCuando < 5000) return; nivCuando = Date.now();
    const g = mide.getContext('2d', { willReadFrequently: true }); g.drawImage(v, 0, 0, 96, 54); const p = g.getImageData(0, 0, 96, 54).data, l = [];
    for (let i = 0; i < p.length; i += 4) l.push(0.213 * p[i] + 0.715 * p[i + 1] + 0.072 * p[i + 2]); l.sort((a, b) => a - b); if (l[l.length - 1] < 8) return;
    const neg = Math.min(0.2, Math.max(0, l[Math.floor(l.length * 0.01)] / 255 - 0.03)), bla = Math.min(1, Math.max(neg + 0.55, l[Math.floor(l.length * 0.99)] / 255 * 1.05));
    niv = niv ? [niv[0] + (neg - niv[0]) * 0.3, niv[1] + (bla - niv[1]) * 0.3] : [neg, bla];
  }
  function dibujar(v) {
    const w = v.videoWidth, h = v.videoHeight; if (!w || v.readyState < 2) return;
    // El lienzo ocupa justo la imagen: toda la pantalla si llena, o sin las franjas si se ve entera
    const P = devicePixelRatio, e0 = (o.recorta ? Math.max : Math.min)(innerWidth / w, innerHeight / h), aw = Math.min(innerWidth, w * e0), ah = Math.min(innerHeight, h * e0), W = Math.round(aw * P), H = Math.round(ah * P), e = e0 * P;
    const caja = [aw, ah, (innerWidth - aw) / 2, (innerHeight - ah) / 2].map((n) => n.toFixed(2) + 'px').join();
    if (L.width !== W || L.height !== H) { L.width = W; L.height = H; }
    if (caja !== dibujar.caja) { dibujar.caja = caja; ['width', 'height', 'left', 'top'].forEach((k, i) => L.style.setProperty(k, caja.split(',')[i], 'important')); }
    const m = [1 / e, 1 / e, (w - W / e) / 2, (h - H / e) / 2], px = [1 / w, 1 / h];
    gl.activeTexture(gl.TEXTURE0); entrada ??= textura(); gl.bindTexture(gl.TEXTURE_2D, entrada); gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, gl.RGBA, gl.UNSIGNED_BYTE, v);
    // Un video protegido llega negro: entonces no se tapa el de abajo
    if (!hay) { pasar('copiar', hoja('espia', M[0], M[1], gl.RGBA8), { a: entrada }); const l = new Uint8Array(M[0] * M[1] * 4); gl.readPixels(0, 0, M[0], M[1], gl.RGBA, gl.UNSIGNED_BYTE, l); hay = l.some((n, i) => i % 4 < 3 && n > 6); if (!hay) return; }
    const liviano = o.liviano ?? placa > 0, chica = liviano ? Math.min(1, 720 / h) : 1, nw = Math.round(w * chica), nh = Math.round(h * chica); // en la liviana, de noche se trabaja a 720p como mucho
    let t = o.noche && o.f > 0 && fino ? noche(o.noche, nw, nh, [1 / nw, 1 / nh]) : entrada; const revelada = t !== entrada;
    if (o.nivel) nivelar(v);
    const color = { orilla: o.nivel?.slice(0, 3) || [0, 0, 0], abajo: o.nivel?.slice(3, 6) || [0, 0, 0], estira: o.nivel && niv ? [niv[0], niv[1], o.nivel[6]] : [0, 1, 0] };
    const mu = [1 / e / w, 1 / e / h, m[2] / w, m[3] / h];
    if (liviano) {
      if (o.deband && !revelada) { const b = hoja('lisa', w, h, gl.RGB10_A2); pasar('bandas', b, { a: t, px }); t = b.t; } // de noche ya salen lisas de juntar cuadros
      if (o.fsr && e > 1.05 && placa < 2 && !(revelada && cadaCuanto < 50)) { const b = hoja('filosa', w, h, gl.RGB10_A2); pasar('filo', b, { a: t, px, fuerza: 0.8 }); t = b.t; }
      if (o.nivel) pasar('salidaColor', null, { a: t, m: mu, ...color }); else pasar('salida', null, { a: t, m: mu });
      dibujados++; L.style.setProperty('display', 'block', 'important'); return;
    }
    if (o.deband) { const b = hoja('lisa', w, h, gl.RGB10_A2); pasar('bandas', b, { a: t, px }); t = b.t; }
    const agranda = o.fsr && e > 1.05, x = hoja('grande', W, H, gl.RGB10_A2);
    pasar(agranda ? 'agrandar' : 'llevar', x, agranda ? { a: t, m } : { a: t, m, px });
    pasar('afilar', null, { a: x.t, px: [1 / W, 1 / H], m: mu, fuerza: !o.fsr ? 0 : agranda ? 0.8 : 0.4, ...color });
    dibujados++; L.style.setProperty('display', 'block', 'important');
  }
  PASOS.llevar = 'uniform sampler2D a; uniform highp vec4 m; uniform highp vec2 px; void main() { s = vec4(texture(a, (gl_FragCoord.xy * m.xy + m.zw) * px).rgb, 1.); }';

  // Cuánto tarda un cuadro: dibuja `n` seguidos y espera a que la placa termine
  function costo(n) {
    const l = new Uint8Array(4), espera = () => { gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.readPixels(0, 0, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, l); }; dibujar(video); espera();
    const t = performance.now(); for (let i = 0; i < n; i++) dibujar(video); espera(); return (performance.now() - t) / n;
  }
  // Escalones según lo que aguanta la placa: 0, todo; 1, la versión liviana (la tele arranca acá); 2, además sin afilar; 3, nada.
  // Si en dos tandas de 5 segundos dibuja bastante menos de lo que llega, baja uno. La app se acuerda para las que siguen
  function vigilar(v, seg) {
    const q = v.getVideoPlaybackQuality().totalVideoFrames, n = q - llegados; llegados = q; if (n < 20) { flojas = 0; return; } // recién arranca o está cortada
    cadaCuanto = seg * 1000 / n; if (!o.juzga || dibujados > n * 0.8) { flojas = 0; return; } if (++flojas >= 2) { placa++; flojas = 0; }
  }
  function sacar() { video = null; turno++; hay = false; cero = true; medido = 0; niv = null; L.remove(); }
  function fallo(e) { roto = String(e).slice(0, 160); sacar(); }
  function girar(v, n, meta) {
    if (turno !== n || roto) return;
    if (meta) { primero ||= meta.presentedFrames; ultimoCuadro = meta.presentedFrames; }
    try { dibujar(v); } catch (e) { fallo(e); return; }
    v.requestVideoFrameCallback((_, m) => girar(v, n, m));
  }
  L.addEventListener('webglcontextlost', () => fallo('se perdió la placa'));

  // Se llama una vez por segundo, y apenas la cámara se empieza a ver. `ve`: si está a la vista; escondida no gasta nada.
  // Devuelve cómo va; con `medir`, los cuadros que llegan, los que se dibujan y cuánto tarda la placa
  window.__mrCosto = (nuevas, n) => { if (!video) return -1; o = nuevas; cero = false; return costo(n); };
  window.__mrImagen = (nuevas) => {
    o = nuevas; placa = Math.max(placa, o.placa || 0); const v = D.querySelector('.mr-video');
    if (roto) return 'roto: ' + roto;
    if (!v || !v.requestVideoFrameCallback || !(o.fsr || o.deband || o.noche || o.nivel) || placa > 2) { sacar(); return 'nada|' + placa; }
    armar(); if (roto) return 'roto: ' + roto;
    if (!o.ve) { if (video) sacar(); return 'escondida'; }
    if (!L.isConnected) { L.style.cssText = 'position:fixed!important;margin:0!important;max-width:none!important;max-height:none!important;transform:none!important;visibility:visible!important;pointer-events:none!important;z-index:2147483647!important;display:none!important'; dibujar.caja = ''; D.documentElement.append(L); }
    if (video !== v) { video = v; hay = false; cero = true; medido = 0; dibujados = primero = flojas = 0; llegados = v.getVideoPlaybackQuality().totalVideoFrames; desde = performance.now(); girar(v, ++turno); if (roto) return 'roto: ' + roto; }
    const ahora = performance.now(), seg = (ahora - desde) / 1000; if (seg < 5) return 'anda|' + placa;
    vigilar(v, seg); const r = !o.medir ? 'anda|' + placa : `mide|${placa}|${v.videoWidth}x${v.videoHeight} a ${L.width}x${L.height}, llegan ${(1000 / cadaCuanto).toFixed(1)}, dibuja ${(dibujados / seg).toFixed(1)}, cada uno ${costo(4).toFixed(1)} ms, curva ${curva.toFixed(2)}`;
    desde = ahora; dibujados = 0; primero = ultimoCuadro; return r;
  };
})();
