// Bass, clarity and a light metallic edge: a port of the phone app's VoiceDsp.
function shelf(rate, freq, db, low) {
  const a = Math.pow(10, db / 40), w = 2 * Math.PI * freq / rate, cs = Math.cos(w);
  const beta = 2 * Math.sqrt(a) * (Math.sin(w) / 2 * Math.SQRT2), s = low ? 1 : -1;
  const a0 = (a + 1) + s * (a - 1) * cs + beta;
  const b0 = a * ((a + 1) - s * (a - 1) * cs + beta) / a0;
  const b1 = s * 2 * a * ((a - 1) - s * (a + 1) * cs) / a0;
  const b2 = a * ((a + 1) - s * (a - 1) * cs - beta) / a0;
  const a1 = s * -2 * ((a - 1) + s * (a + 1) * cs) / a0;
  const a2 = ((a + 1) + s * (a - 1) * cs - beta) / a0;
  let x1 = 0, x2 = 0, y1 = 0, y2 = 0;
  return x => {
    const y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
    x2 = x1; x1 = x; y2 = y1; y1 = y;
    return y;
  };
}

function process(input, rate, bass = 0.8, metal = 0.25, presence = 2) {
  const low = shelf(rate, 180, 9 * bass, true), high = shelf(rate, 3200, presence, false);
  const line = new Float64Array(Math.max(1, Math.floor(rate * 0.0065)));
  const mix = 0.28 * metal, out = new Float64Array(input.length);
  let peak = 0;
  for (let i = 0; i < input.length; i++) {
    let x = high(low(input[i]));
    const d = line[i % line.length];
    line[i % line.length] = x + d * 0.25 * metal;
    x = x * (1 - mix) + d * mix;
    out[i] = x;
    peak = Math.max(peak, Math.abs(x));
  }
  const gain = peak > 0.95 ? 0.95 / peak : 1;
  const pcm = new Int16Array(input.length);
  for (let i = 0; i < out.length; i++) pcm[i] = Math.max(-32768, Math.min(32767, out[i] * gain * 32767));
  return pcm;
}

module.exports = { process };
