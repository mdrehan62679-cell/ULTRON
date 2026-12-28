const { contextBridge, ipcRenderer } = require('electron');

const on = name => fn => ipcRenderer.on(name, (_e, data) => fn(data));
contextBridge.exposeInMainWorld('ultron', {
  ask: q => ipcRenderer.invoke('ask', q),
  readScreen: () => ipcRenderer.invoke('read-screen'),
  stop: () => ipcRenderer.send('stop'),
  newChat: () => ipcRenderer.send('new-chat'),
  speak: text => ipcRenderer.send('speak', text),
  history: () => ipcRenderer.invoke('history'),
  clearHistory: () => ipcRenderer.invoke('clear-history'),
  settings: () => ipcRenderer.invoke('settings'),
  save: s => ipcRenderer.invoke('save-settings', s),
  onStep: on('step'),
  onAudio: on('audio'),
  onVoiceError: on('voice-error'),
  onHotkey: on('hotkey')
});
