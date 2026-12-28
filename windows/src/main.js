const { app, BrowserWindow, ipcMain, globalShortcut, dialog, safeStorage, screen, session, shell, utilityProcess } = require('electron');
const fs = require('fs');
const path = require('path');
const { Agent, geminiClient } = require('./agent');
const { Computer } = require('./computer');

const smoke = process.argv.find(a => a.startsWith('--smoke='))?.slice(8);
if (!smoke && !app.requestSingleInstanceLock()) app.quit();

let win, pill, agent, computer, voice, running = null, utterance = 0;

const file = name => path.join(app.getPath('userData'), name);
const readJson = (name, fallback) => { try { return JSON.parse(fs.readFileSync(file(name), 'utf8')); } catch { return fallback; } };
const writeJson = (name, value) => fs.writeFileSync(file(name), JSON.stringify(value));

let settings = null;
const load = () => (settings ||= { key: '', model: '', voiceOn: true, askAll: false, ...readJson('settings.json', {}) });
function apiKey() {
  const key = load().key;
  if (!key) return '';
  try { return safeStorage.decryptString(Buffer.from(key, 'base64')); } catch { return ''; }
}

const voiceDir = () => app.isPackaged ? path.join(process.resourcesPath, 'voice') : path.join(__dirname, '..', 'voice');

function startVoice() {
  voice = utilityProcess.fork(path.join(__dirname, 'tts-worker.js'));
  voice.on('message', m => {
    if (m.fatal || m.error) return win?.webContents.send('voice-error', m.fatal || m.error);
    if (m.id === utterance) win?.webContents.send('audio', m);
  });
  voice.on('exit', () => { voice = null; });
  voice.postMessage({ dir: voiceDir() });
}

function speak(text) {
  utterance++;
  if (!voice) startVoice();
  voice.postMessage({ id: utterance, text });
}

const webPreferences = { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, backgroundThrottling: false };

function createWindow() {
  win = new BrowserWindow({
    width: 460, height: 760, minWidth: 380, minHeight: 560, backgroundColor: '#050612', show: false, title: 'ULTRON',
    titleBarStyle: 'hidden', titleBarOverlay: { color: '#050612', symbolColor: '#dfe0ff', height: 34 }, webPreferences
  });
  win.removeMenu();
  win.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));
  win.once('ready-to-show', () => win.show());
  win.webContents.setWindowOpenHandler(({ url }) => { if (url.startsWith('https://')) shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', e => e.preventDefault());
  win.on('closed', () => app.quit());
}

/** While ULTRON uses the laptop its window steps aside; a small bar with Stop stays on top. */
async function stepAside() {
  if (pill) return;
  const area = screen.getPrimaryDisplay().workArea;
  pill = new BrowserWindow({
    width: 420, height: 48, x: area.x + area.width - 432, y: area.y + 12, frame: false, alwaysOnTop: true,
    focusable: false, skipTaskbar: true, resizable: false, show: false, webPreferences
  });
  pill.setContentProtection(true); // keeps the bar out of ULTRON's own screenshots
  await pill.loadFile(path.join(__dirname, 'pill.html'));
  pill.showInactive();
  win.minimize();
  await new Promise(r => setTimeout(r, 500));
}

function comeBack() {
  if (!pill) return;
  pill.destroy();
  pill = null;
  win.restore();
  win.focus();
}

async function confirm(reason, detail, why) {
  const { response } = await dialog.showMessageBox({
    type: 'warning', title: 'ULTRON needs your OK', message: reason,
    detail: [why, detail.slice(0, 700)].filter(Boolean).join('\n\n'),
    buttons: ['No', 'Yes, do it'], defaultId: 0, cancelId: 0, noLink: true
  });
  await new Promise(r => setTimeout(r, 250));
  return response === 1;
}

/** Reading and acting on the screen only happens through here, so the window is moved first. */
const guardedComputer = {
  async call(op, args) {
    if (op === 'observe') await stepAside();
    return computer.call(op, args);
  }
};

function remember(you, ultron) {
  const list = readJson('history.json', []);
  list.push({ at: Date.now(), you, ultron });
  writeJson('history.json', list.slice(-200));
}

async function converse(text, audio) {
  if (running) return { error: 'Boss, pichhla kaam abhi chal raha hai. Stop dabayein ya intezaar karein.' };
  if (!apiKey()) return { error: 'Settings mein apni free Gemini API key paste karein. Uske bina main soch nahi sakta.' };
  running = new AbortController();
  try {
    const parts = audio
      ? [{ text: 'The Boss said this aloud. First line: exactly what he said, prefixed "HEARD: ". Then act on it.' }, { inlineData: { mimeType: 'audio/wav', data: audio } }]
      : [{ text }];
    let reply = await agent.ask(parts, running.signal);
    let heard = text;
    const match = reply.match(/^\s*HEARD:\s*(.*)\n?/i);
    if (audio) { heard = match ? match[1].trim() : '🎤'; reply = reply.replace(/^\s*HEARD:.*\n?/i, '').trim() || 'Ji Boss.'; }
    remember(heard, reply);
    if (load().voiceOn) speak(reply);
    return { heard, reply };
  } catch (e) {
    return { error: running.signal.aborted ? 'Rok diya, Boss.' : String(e.message || e) };
  } finally {
    running = null;
    comeBack();
  }
}

/** Screen reader: with a key the model explains the screen, without one ULTRON reads what is there. */
async function readScreen() {
  if (running) return { error: 'Boss, pehle yeh kaam poora hone dein.' };
  win.minimize();
  await new Promise(r => setTimeout(r, 600));
  let seen;
  try { seen = await computer.call('observe'); } catch (e) { return { error: String(e.message || e) }; } finally { win.restore(); }
  const lines = [seen.window, ...seen.elements.filter(e => e.type !== 'Button').map(e => e.value || e.name)];
  const plain = [...new Set(lines.filter(Boolean))].join('. ').slice(0, 1500);
  let reply = plain ? `Screen par yeh hai: ${plain}` : 'Boss, is screen par padhne layak text nahi mila.';
  if (apiKey() && seen.image) {
    try {
      agent.screen = seen;
      running = new AbortController();
      reply = await agent.ask([{ text: 'Read this screen to me: say which app is open and what it shows, including the important text. Do not use any tool.' },
        { screen: true, inlineData: { mimeType: 'image/jpeg', data: seen.image } }], running.signal);
    } catch (e) {
      reply = `${reply}\n\n(${e.message})`;
    } finally {
      running = null;
    }
  }
  remember('Read my screen', reply);
  speak(reply);
  return { heard: 'Read my screen', reply };
}

function stop() {
  utterance++;
  voice?.postMessage({ id: utterance });
  if (running) { running.abort(); computer.stop(); }
  win?.webContents.send('hotkey', 'quiet');
}

function handlers() {
  ipcMain.handle('ask', (_e, q) => converse(String(q.text || ''), q.audio));
  ipcMain.handle('read-screen', readScreen);
  ipcMain.on('stop', stop);
  ipcMain.on('new-chat', () => { stop(); agent.newChat(); });
  ipcMain.on('speak', (_e, text) => speak(String(text)));
  ipcMain.handle('history', () => readJson('history.json', []));
  ipcMain.handle('clear-history', () => writeJson('history.json', []));
  ipcMain.handle('settings', () => { const s = load(); return { hasKey: !!apiKey(), model: s.model, voiceOn: s.voiceOn, askAll: s.askAll, version: app.getVersion() }; });
  ipcMain.handle('save-settings', (_e, next) => {
    const s = load();
    for (const k of ['model', 'voiceOn', 'askAll']) if (k in next) s[k] = next[k];
    if (next.key) s.key = safeStorage.encryptString(String(next.key).trim()).toString('base64');
    writeJson('settings.json', s);
  });
}

/** Used by the build to prove the installed app really starts, speaks and reads the screen. */
async function smokeTest() {
  const result = { window: false, voice: false, screen: false };
  try {
    await new Promise(r => win.webContents.once('did-finish-load', r));
    await new Promise(r => setTimeout(r, 5000));
    fs.writeFileSync(path.join(smoke, 'app.png'), (await win.webContents.capturePage()).toPNG());
    result.window = true;
    // The same path the app uses: the voice process, one sentence, real audio back.
    const audio = await new Promise((resolve, reject) => {
      startVoice();
      voice.on('message', m => (m.pcm ? resolve(m) : reject(new Error(m.fatal || m.error))));
      setTimeout(() => reject(new Error('voice timed out')), 120000);
      voice.postMessage({ id: 1, text: 'Assalamualaikum Boss, ULTRON online hai' });
    });
    result.seconds = audio.pcm.length / 2 / audio.rate;
    result.voice = result.seconds > 0.5;
    const seen = await computer.call('observe');
    result.screen = seen.elements.length > 0;
    result.elements = seen.elements.length;
  } catch (e) {
    result.error = String(e.stack || e);
  }
  fs.writeFileSync(path.join(smoke, 'smoke.json'), JSON.stringify(result, null, 2));
  computer.stop();
  app.exit(result.window && result.voice && result.screen ? 0 : 1);
}

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler((_w, permission, done) => done(permission === 'media'));
  computer = new Computer();
  agent = new Agent({
    generate: geminiClient(apiKey, () => load().model), computer: guardedComputer, confirm,
    askAll: () => load().askAll, onStep: text => pill?.webContents.send('step', text)
  });
  handlers();
  createWindow();
  if (smoke) return smokeTest();
  startVoice();
  globalShortcut.register('Control+Alt+X', stop);
  globalShortcut.register('Control+Alt+U', () => { if (!running) { win.restore(); win.focus(); win.webContents.send('hotkey', 'talk'); } });
  globalShortcut.register('Control+Alt+R', () => win.webContents.send('hotkey', 'read'));
  app.on('second-instance', () => { win.restore(); win.focus(); });
});

app.on('will-quit', () => { globalShortcut.unregisterAll(); computer?.stop(); voice?.kill(); });
