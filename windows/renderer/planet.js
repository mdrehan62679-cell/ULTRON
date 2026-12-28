// The same glowing planet as the phone app: a rotating rocky sphere, neon rim, orbit ring and sound arcs.
'use strict';
(() => {
  const TW = 512, TH = 256, TAU = Math.PI * 2;
  const smooth = (a, b, v) => { const u = Math.min(1, Math.max(0, (v - a) / (b - a))); return u * u * (3 - 2 * u); };
  const hash = (x, y, z, s) => {
    let n = (Math.imul(x, 374761393) + Math.imul(y, 668265263) + Math.imul(z, 1442695041) + Math.imul(s, 1274126177)) | 0;
    n = Math.imul(n ^ (n >>> 13), 1103515245);
    return ((n ^ (n >>> 16)) & 0xffffff) / 16777215;
  };
  const lerp = (a, b, t) => a + (b - a) * t;
  function noise(x, y, z, s) {
    const ix = Math.floor(x), iy = Math.floor(y), iz = Math.floor(z);
    const fx = smooth(0, 1, x - ix), fy = smooth(0, 1, y - iy), fz = smooth(0, 1, z - iz);
    const line = (dy, dz) => lerp(hash(ix, iy + dy, iz + dz, s), hash(ix + 1, iy + dy, iz + dz, s), fx);
    return lerp(lerp(line(0, 0), line(1, 0), fy), lerp(line(0, 1), line(1, 1), fy), fz);
  }
  function fbm(x, y, z, k, seed, octaves) {
    let sum = 0, weight = 1, total = 0, f = k;
    for (let i = 0; i < octaves; i++) {
      sum += noise(x * f + 7, y * f + 13, z * f + 29, seed + i) * weight;
      total += weight; weight *= .5; f *= 2;
    }
    return sum / total;
  }
  function texture() {
    const out = new Float32Array(TW * TH);
    for (let row = 0; row < TH; row++) {
      const lat = ((row + .5) / TH - .5) * Math.PI;
      for (let col = 0; col < TW; col++) {
        const lon = (col + .5) / TW * TAU;
        const x = Math.cos(lat) * Math.sin(lon), y = Math.sin(lat), z = Math.cos(lat) * Math.cos(lon);
        const warp = (fbm(x, y, z, 5, 20, 3) - .5) * 1.1;
        const land = smooth(.38, .68, fbm(x, y, z, 2.6, 30, 5));
        const px = x * 5.5 + warp, py = y * 5.5 + warp, pz = z * 5.5 - warp;
        const ix = Math.floor(px), iy = Math.floor(py), iz = Math.floor(pz);
        let first = 9, second = 9, cell = 0;
        for (let a = ix - 1; a <= ix + 1; a++) for (let b = iy - 1; b <= iy + 1; b++) for (let c = iz - 1; c <= iz + 1; c++) {
          const d = (a + hash(a, b, c, 1) - px) ** 2 + (b + hash(a, b, c, 2) - py) ** 2 + (c + hash(a, b, c, 3) - pz) ** 2;
          if (d < first) { second = first; first = d; cell = hash(a, b, c, 4); } else if (d < second) second = d;
        }
        const crack = 1 - smooth(0, .14, Math.sqrt(second) - Math.sqrt(first));
        const fine = fbm(x, y, z, 14, 50, 3);
        out[row * TW + col] = Math.min(1, Math.max(0,
          land * (.40 + .45 * cell) * (.55 + .9 * fine) + crack * (.04 + .16 * land) + .34 * smooth(.45, .75, fine)));
      }
    }
    return out;
  }

  let map = null;
  class Sphere {
    constructor(size) {
      this.size = size;
      this.canvas = document.createElement('canvas');
      this.canvas.width = this.canvas.height = size;
      this.ctx = this.canvas.getContext('2d');
      this.image = this.ctx.createImageData(size, size);
      const half = size / 2, px = [];
      for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) {
        const nx = (x + .5 - half) / half, ny = (y + .5 - half) / half, d = Math.hypot(nx, ny);
        const cover = Math.min(1, Math.max(0, (1 - d) * half + .5));
        if (cover <= 0) continue;
        const rr = Math.min(d * d, 1), nz = Math.sqrt(1 - rr);
        const light = Math.min(1, Math.max(0, nx * .62 - ny * .62 + nz * .48));
        const fresnel = Math.pow(1 - nz, 1.9), angle = Math.atan2(ny, nx);
        const lobe = (deg, p) => Math.pow(Math.max(Math.cos(angle - deg * Math.PI / 180), 0), p);
        const cool = Math.min(lobe(-30, 1.3) + lobe(55, 2), 1.15), low = lobe(130, 1.5), violet = lobe(230, 2);
        const c = fresnel * (cool * 1.25 + .22), v = fresnel * (violet * .9 + .12);
        const edge = smooth(.945, .99, d) * Math.min(1, Math.max(0, .35 + cool * .8 + low * .4)) * .62;
        const deep = rr * Math.sqrt(rr), glint = light * light * light * .6;
        const at = (y * size + x) * 4;
        this.image.data[at + 3] = cover * 255;
        px.push(at, Math.min(TH - 1, Math.max(0, Math.floor((Math.asin(Math.max(-1, Math.min(1, ny))) / Math.PI + .5) * TH))) * TW,
          Math.atan2(nx, Math.max(nz, 1e-4)) / TAU * TW,
          2 + 7 * deep + 40 * glint + 95 * c + 140 * v + 190 * edge,
          3 + 12 * deep + 75 * glint + 185 * c + 115 * v + 225 * edge,
          13 + 36 * deep + 170 * glint + 255 * c + 255 * v + 255 * edge,
          .20 + 1.15 * Math.pow(light, 1.6), Math.pow(light, 2.2) * .9, fresnel * low * 1.35);
      }
      this.px = Float32Array.from(px);
    }
    render(turn, warm) {
      const p = this.px, out = this.image.data, shift = turn / TAU * TW + TW * 2;
      for (let k = 0; k < p.length; k += 9) {
        const u = p[k + 2] + shift, i = u | 0, f = u - i, line = p[k + 1];
        const a = map[line + (i & 511)], t = a + (map[line + ((i + 1) & 511)] - a) * f;
        const s = t * p[k + 6], patch = smooth(.45, .95, t) * p[k + 7], w = p[k + 8], at = p[k];
        out[at] = p[k + 3] + 66 * s + 150 * patch + warm[0] * w; // the array clamps at 255
        out[at + 1] = p[k + 4] + 108 * s + 200 * patch + warm[1] * w;
        out[at + 2] = p[k + 5] + 205 * s + 255 * patch + warm[2] * w;
      }
      this.ctx.putImageData(this.image, 0, 0);
      return this.canvas;
    }
  }

  const COOL = '95,185,255', VIOLET = '138,120,255';
  const WARM = { idle: [205, 85, 255], listening: [205, 85, 255], thinking: [232, 114, 224], speaking: [255, 164, 112] };
  const SPEED = { idle: .24, listening: .6, thinking: 1.3, speaking: .5 };

  /** Draws one globe on its own canvas. Set .state and .level; it animates itself. */
  class Globe {
    constructor(canvas) {
      this.canvas = canvas;
      this.state = 'idle';
      this.level = 0;
      this.turn = 1.1;
      this.time = 1.6;
      this.warm = WARM.idle.slice();
    }
    draw(dt) {
      const el = this.canvas, box = el.getBoundingClientRect();
      if (!box.width) return;
      const ratio = window.devicePixelRatio || 1;
      const W = Math.round(box.width * ratio), H = Math.round(box.height * ratio);
      if (el.width !== W || el.height !== H) { el.width = W; el.height = H; }
      const g = el.getContext('2d');
      g.clearRect(0, 0, W, H);
      this.turn = (this.turn + SPEED[this.state] * dt) % TAU;
      this.time += dt;
      this.warm = this.warm.map((v, i) => lerp(v, WARM[this.state][i], Math.min(1, dt * 5)));
      const loud = Math.min(1, Math.max(0, this.level)), breathe = .5 + .5 * Math.sin(this.time * 1.7);
      const r = Math.min(W, H) * .30 * (1 + loud * .06 + breathe * .008), cx = W / 2, cy = H / 2;
      const glow = .82 + .18 * breathe + loud * .35, warm = this.warm.map(Math.round).join(',');
      const sounding = this.state === 'listening' || this.state === 'speaking';
      const halo = (dx, dy, color, a, reach) => {
        const x = cx + dx * r, y = cy + dy * r, grad = g.createRadialGradient(x, y, 0, x, y, r * reach);
        a = Math.min(1, a);
        for (const [at, k] of [[0, 0], [.80 / reach, 0], [1 / reach, 1], [1.18 / reach, .36], [1, 0]]) grad.addColorStop(at, `rgba(${color},${a * k})`);
        g.fillStyle = grad; g.beginPath(); g.arc(x, y, r * reach, 0, TAU); g.fill();
      };
      halo(0, 0, '85,110,255', .34 * glow, 1.75);
      halo(.07, -.06, COOL, .40 * glow, 1.46);
      halo(-.08, .08, warm, .44 * glow, 1.46);
      if (sounding) this.arcs(g, cx, cy, r, loud, this.state === 'listening' ? VIOLET : warm);
      else this.ring(g, cx, cy, r, false);
      map ||= texture();
      const size = Math.max(24, Math.min(360, Math.round(r * 2)));
      if (!this.sphere || this.sphere.size !== size) this.sphere = new Sphere(size);
      g.drawImage(this.sphere.render(this.turn, this.warm), cx - r, cy - r, r * 2, r * 2);
      const rim = g.createConicGradient(0, cx, cy);
      for (const [at, color] of [[0, `rgb(${COOL})`], [.16, `rgb(${COOL})`], [.36, `rgb(${warm})`], [.50, `rgba(${warm},.75)`],
        [.64, `rgba(${VIOLET},.85)`], [.84, '#a9dcff'], [1, `rgb(${COOL})`]]) rim.addColorStop(at, color);
      g.strokeStyle = rim;
      for (const [width, alpha, mode] of [[.20, .10 * glow, 'lighter'], [.09, .20 * glow, 'lighter'], [.045, .30, 'lighter'], [.018, .85, 'source-over']]) {
        g.globalCompositeOperation = mode; g.globalAlpha = Math.min(1, alpha); g.lineWidth = r * width;
        g.beginPath(); g.arc(cx, cy, r, 0, TAU); g.stroke();
      }
      g.globalAlpha = 1; g.globalCompositeOperation = 'source-over';
      if (!sounding) this.ring(g, cx, cy, r, true);
    }
    ring(g, cx, cy, r, front) {
      const bright = this.state === 'thinking';
      const tilt = ((bright ? -6 : -17) + 1.6 * Math.sin(this.time * .5)) * Math.PI / 180;
      const a = r * 1.62, b = r * .52;
      g.save(); g.translate(cx, cy); g.rotate(tilt); g.globalCompositeOperation = 'lighter';
      const grad = g.createLinearGradient(-a, 0, a, 0);
      if (bright) { grad.addColorStop(0, `rgb(${COOL})`); grad.addColorStop(.5, '#8fa0ff'); grad.addColorStop(1, '#ff8ad8'); }
      else { grad.addColorStop(0, '#bea5ff'); grad.addColorStop(1, '#a5d7ff'); }
      g.strokeStyle = grad;
      const half = (width, alpha) => {
        g.globalAlpha = alpha; g.lineWidth = r * width; g.beginPath();
        g.ellipse(0, 0, a, b, 0, front ? 0 : Math.PI, front ? Math.PI : TAU); g.stroke();
      };
      half(bright ? .16 : .075, bright ? .20 : .13);
      if (bright) half(.07, .34);
      half(bright ? .030 : .013, bright ? 1 : .8);
      const angle = (this.time * (bright ? 2.6 : .8)) % TAU;
      if ((Math.sin(angle) >= 0) === front) {
        const x = a * Math.cos(angle), y = b * Math.sin(angle), s = g.createRadialGradient(x, y, 0, x, y, r * .14);
        s.addColorStop(0, '#fff'); s.addColorStop(.5, 'rgba(143,184,255,.4)'); s.addColorStop(1, 'rgba(143,184,255,0)');
        g.globalAlpha = 1; g.fillStyle = s; g.beginPath(); g.arc(x, y, r * .14, 0, TAU); g.fill();
      }
      g.restore();
    }
    arcs(g, cx, cy, r, loud, color) {
      g.save(); g.globalCompositeOperation = 'lighter'; g.lineCap = 'round'; g.strokeStyle = `rgb(${color})`;
      for (let i = 0; i < 3; i++) {
        const wave = .5 + .5 * Math.sin(this.time * 5 - i * 1.3);
        const reach = r * (1.30 + i * .27 + wave * .04 + loud * .08);
        const alpha = Math.min(1, (.62 - i * .17) * (.6 + .4 * wave) + loud * .25);
        for (const start of [-30, 150]) for (const [width, k] of [[.09, .25], [.022, 1]]) {
          g.globalAlpha = alpha * k; g.lineWidth = r * width; g.beginPath();
          g.arc(cx, cy, reach, start * Math.PI / 180, (start + 60) * Math.PI / 180); g.stroke();
        }
      }
      g.restore();
    }
  }
  window.Globe = Globe;
})();
