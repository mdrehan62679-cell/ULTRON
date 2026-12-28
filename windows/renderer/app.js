'use strict';
const $ = id => document.getElementById(id);
const big = new Globe($('globe')), mini = new Globe($('mini'));
let busy = false, voiceMode = false, recorder = null, sources = [], playAt = 0, level = 0, audio = null, analyser = null, waitingSpeech = false;

// ---- backdrop: painted once per window size, like the phone app
function paintBackdrop() {
  const c = $('backdrop'), W = c.width = Math.max(1, Math.round(innerWidth / 2)), H = c.height = Math.max(1, Math.round(innerHeight / 2));
  const g = c.getContext('2d');
  const base = g.createLinearGradient(0, 0, 0, H);
  base.addColorStop(0, '#050612'); base.addColorStop(.5, '#0b091c'); base.addColorStop(1, '#050612');
  g.fillStyle = base; g.fillRect(0, 0, W, H);
  g.globalCompositeOperation = 'lighter';
  const light = (x, y, r, rgb, a) => {
    const grad = g.createRadialGradient(x * W, y * H, 0, x * W, y * H, r * W);
    [1, .63, .33, .11, 0].forEach((k, i) => grad.addColorStop(i / 4, `rgba(${rgb},${a * k})`));
    g.fillStyle = grad; g.fillRect(0, 0, W, H);
  };
  light(1.05, .10, 1.0, '60,95,215', .50); light(-.05, .50, .95, '115,70,205', .30);
  light(-.02, .93, .85, '240,145,105', .50); light(1.05, .84, .95, '125,120,235', .44);
  const ribbon = (p, rgb, depth, body, halo, edge) => {
    const at = (i, d = 0) => [p[i] * W, (p[i + 1] + d) * H];
    const crest = () => { g.beginPath(); g.moveTo(...at(0)); g.bezierCurveTo(...at(2), ...at(4), ...at(6)); };
    g.filter = `blur(${W * .05}px)`; crest(); g.lineTo(...at(6, depth));
    g.bezierCurveTo(...at(4, depth), ...at(2, depth), ...at(0, depth)); g.closePath();
    g.fillStyle = `rgba(${rgb},${body})`; g.fill();
    g.filter = `blur(${W * .04}px)`; crest(); g.lineWidth = W * .07; g.strokeStyle = `rgba(${rgb},${halo})`; g.stroke();
    g.filter = `blur(${Math.max(.8, W * .006)}px)`; crest(); g.lineWidth = W * .007; g.strokeStyle = `rgba(225,220,255,${edge})`; g.stroke();
    g.filter = 'none';
  };
  ribbon([-.1, .72, .28, .64, .52, .90, 1.1, .64], '150,135,230', .11, .16, .24, .20);
  ribbon([-.1, .92, .30, .78, .68, 1.04, 1.1, .80], '120,150,255', .14, .19, .32, .32);
  ribbon([-.1, .99, .35, .90, .62, .86, 1.1, .97], '255,170,135', .07, .18, .25, .12);
  ribbon([.42, -.03, .66, .13, .86, .14, 1.12, .33], '100,120,235', .06, .11, .20, .13);
}
addEventListener('resize', paintBackdrop);
paintBackdrop();

// ---- animation
const still = matchMedia('(prefers-reduced-motion: reduce)');
let last = 0;
function frame(now) {
  requestAnimationFrame(frame);
  if (document.hidden || now - last < (waitingSpeech ? 110 : 33)) return;
  const dt = still.matches ? 0 : Math.min(.1, (now - last) / 1000);
  last = now;
  if (analyser) {
    const samples = new Float32Array(analyser.fftSize);
    analyser.getFloatTimeDomainData(samples);
    level = Math.min(1, Math.hypot(...samples) / Math.sqrt(samples.length) * 4);
  }
  const state = recorder ? 'listening' : sources.length ? 'speaking' : busy ? 'thinking' : 'idle';
  for (const globe of [big, mini]) { globe.state = state; globe.level = level; globe.draw(dt); }
  $('status').textContent = { listening: 'Listening...', speaking: 'Speaking...', thinking: 'Working...', idle: 'Ready' }[state];
  $('hint').textContent = { listening: 'Speak now...', speaking: 'Tap the globe to interrupt', thinking: 'Please wait a moment', idle: 'Type or press the mic' }[state];
  $('mic').classList.toggle('live', !!recorder);
  $('mic').textContent = $('text').value.trim() ? '➤' : '🎤';
  $('dot').classList.toggle('off', !navigator.onLine);
}
requestAnimationFrame(frame);

// ---- conversation
function showChat(on) { $('chat').hidden = !on; $('home').hidden = on; }
function say(text, cls) {
  const p = document.createElement('div');
  p.className = cls;
  p.textContent = text;
  $('captions').append(p);
  $('captions').scrollTop = 1e9;
  return p;
}
async function send(question) {
  if (busy) return;
  hush(); showChat(true);
  busy = true; waitingSpeech = false;
  const you = say(question.text || '🎤 …', 'you glass');
  const answer = await (question.read ? window.ultron.readScreen() : window.ultron.ask(question));
  busy = false;
  if (answer.heard) you.textContent = answer.heard;
  if (answer.error) { say(answer.error, 'ai error'); voiceMode = false; return; }
  say(answer.reply, 'ai');
  const settings = await window.ultron.settings();
  if (settings.voiceOn || question.read) waitingSpeech = !sources.length;
  else if (voiceMode) listen();
}

// ---- the offline voice arrives sentence by sentence
function output() {
  if (!audio) {
    audio = new AudioContext();
    analyser = audio.createAnalyser();
    analyser.fftSize = 512;
    analyser.connect(audio.destination);
  }
  audio.resume();
  return audio;
}
function hush() {
  for (const s of sources) { s.onended = null; s.stop(); }
  sources = []; level = 0; playAt = 0; waitingSpeech = false;
}
window.ultron.onAudio(({ pcm, rate, last: final }) => {
  if (recorder) return;
  const ctx = output(), ints = new Int16Array(pcm.buffer, pcm.byteOffset, pcm.byteLength / 2);
  if (!ints.length) return;
  const buffer = ctx.createBuffer(1, ints.length, rate);
  buffer.getChannelData(0).set(Float32Array.from(ints, v => v / 32768));
  const source = ctx.createBufferSource();
  source.buffer = buffer;
  source.connect(analyser);
  playAt = Math.max(playAt, ctx.currentTime);
  source.start(playAt);
  playAt += buffer.duration + .15;
  sources.push(source);
  if (final) waitingSpeech = false;
  source.onended = () => {
    sources = sources.filter(s => s !== source);
    if (!sources.length) { level = 0; if (final && voiceMode && !busy) listen(); }
  };
});
window.ultron.onVoiceError(message => { waitingSpeech = false; say(`Voice: ${message}`, 'ai error'); });

// ---- microphone: stops by itself after a short silence
function wav(samples, rate) {
  const view = new DataView(new ArrayBuffer(44 + samples.length * 2));
  const text = (at, s) => [...s].forEach((c, i) => view.setUint8(at + i, c.charCodeAt(0)));
  text(0, 'RIFF'); view.setUint32(4, 36 + samples.length * 2, true); text(8, 'WAVEfmt ');
  view.setUint32(16, 16, true); view.setUint16(20, 1, true); view.setUint16(22, 1, true);
  view.setUint32(24, rate, true); view.setUint32(28, rate * 2, true); view.setUint16(32, 2, true); view.setUint16(34, 16, true);
  text(36, 'data'); view.setUint32(40, samples.length * 2, true);
  samples.forEach((v, i) => view.setInt16(44 + i * 2, Math.max(-1, Math.min(1, v)) * 32767, true));
  let binary = '';
  const bytes = new Uint8Array(view.buffer);
  for (let i = 0; i < bytes.length; i += 32768) binary += String.fromCharCode(...bytes.subarray(i, i + 32768));
  return btoa(binary);
}

async function listen() {
  if (recorder || busy) return;
  hush(); window.ultron.stop(); showChat(true);
  let stream;
  try { stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } }); }
  catch { voiceMode = false; say('Microphone nahi mila. Windows Settings → Privacy → Microphone mein desktop apps ko allow karein.', 'ai error'); return; }
  const ctx = new AudioContext({ sampleRate: 16000 }), source = ctx.createMediaStreamSource(stream), tap = ctx.createScriptProcessor(2048, 1, 1);
  const parts = [], started = Date.now();
  let heard = 0;
  const finish = async keep => {
    if (recorder !== finish) return;
    recorder = null; level = 0;
    tap.disconnect(); source.disconnect(); stream.getTracks().forEach(t => t.stop()); ctx.close();
    if (!keep || !heard) { voiceMode = false; return; }
    const all = new Float32Array(parts.reduce((n, p) => n + p.length, 0));
    parts.reduce((at, p) => (all.set(p, at), at + p.length), 0);
    send({ audio: wav(all, 16000) });
  };
  recorder = finish;
  tap.onaudioprocess = e => {
    const data = e.inputBuffer.getChannelData(0).slice();
    parts.push(data);
    const rms = Math.sqrt(data.reduce((s, v) => s + v * v, 0) / data.length);
    level = Math.min(1, rms * 8);
    const now = Date.now();
    if (rms > .018) heard = now;
    if ((heard && now - heard > 1400) || (!heard && now - started > 8000) || now - started > 45000) finish(true);
  };
  source.connect(tap); tap.connect(ctx.destination);
}

function endChat() {
  voiceMode = false;
  recorder?.(false);
  hush(); window.ultron.newChat();
  $('captions').replaceChildren();
  showChat(false);
}

$('bar').onsubmit = e => {
  e.preventDefault();
  const text = $('text').value.trim();
  if (text) { if (busy) return; $('text').value = ''; voiceMode = false; recorder?.(false); send({ text }); }
  else if (recorder) recorder(true);
  else { voiceMode = true; output(); listen(); }
};
const readNow = () => { voiceMode = false; recorder?.(false); output(); send({ read: true, text: 'Read my screen' }); };
$('read').onclick = readNow;
$('stop').onclick = () => { voiceMode = false; recorder?.(false); hush(); window.ultron.stop(); };
$('end').onclick = endChat;
$('mini').onclick = () => { if (sources.length) { hush(); window.ultron.stop(); if (voiceMode) listen(); } };

// ---- drawer, history, settings
const close = () => { $('drawer').hidden = $('history').hidden = $('settings').hidden = true; };
$('menu').onclick = () => { $('drawer').hidden = !$('drawer').hidden; };
document.querySelectorAll('.close').forEach(b => { b.onclick = close; });
addEventListener('keydown', e => { if (e.key === 'Escape') close(); });

async function openHistory() {
  const list = await window.ultron.history();
  $('rows').replaceChildren(...list.reverse().map(item => {
    const b = document.createElement('button'), time = document.createElement('small');
    b.className = 'item';
    time.textContent = new Date(item.at).toLocaleString([], { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' });
    b.append(time, item.you);
    b.onclick = () => { close(); showChat(true); say(item.you, 'you glass'); say(item.ultron, 'ai'); };
    return b;
  }));
  $('history').hidden = false;
}
async function openSettings() {
  const s = await window.ultron.settings();
  $('voiceOn').checked = s.voiceOn;
  $('askAll').checked = s.askAll;
  $('key').value = '';
  $('key').placeholder = s.hasKey ? 'Key saved. Paste to change.' : 'Paste your key';
  $('settings').hidden = false;
}
$('drawer').onclick = e => {
  const go = e.target.dataset.go;
  if (!go) return;
  close();
  if (go === 'home') showChat(false);
  if (go === 'new') endChat();
  if (go === 'history') openHistory();
  if (go === 'read') readNow();
  if (go === 'settings') openSettings();
};
$('clear').onclick = async () => { await window.ultron.clearHistory(); openHistory(); };
$('save').onclick = async () => {
  await window.ultron.save({ key: $('key').value, voiceOn: $('voiceOn').checked, askAll: $('askAll').checked });
  close();
};

window.ultron.onHotkey(key => {
  if (key === 'talk') { voiceMode = true; output(); listen(); }
  if (key === 'read') readNow();
  if (key === 'quiet') { voiceMode = false; recorder?.(false); hush(); }
});
window.ultron.settings().then(s => { if (!s.hasKey) openSettings(); });
