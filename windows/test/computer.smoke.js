// Runs on a real Windows desktop: reads the screen and types into Notepad like ULTRON would.
const assert = require('assert');
const fs = require('fs');
const { spawn } = require('child_process');
const { Computer } = require('../src/computer');

(async () => {
  const computer = new Computer();
  const notepad = spawn('notepad.exe', [], { detached: true, stdio: 'ignore' });
  try {
    await new Promise(r => setTimeout(r, 5000));
    let seen = await computer.call('observe');
    console.log('window:', seen.window, seen.process, seen.width, seen.height, 'elements:', seen.elements.length);
    console.log('problem:', seen.problem || 'none');
    const area = seen.elements.find(e => e.type === 'Edit' || e.type === 'Document');
    if (area) await computer.call('click', { x: area.x, y: area.y });
    await computer.call('type_text', { text: 'ULTRON typed this: \u0928\u092e\u0938\u094d\u0915\u093e\u0930 123' });
    seen = await computer.call('observe');
    fs.mkdirSync('shots', { recursive: true });
    fs.writeFileSync('shots/notepad.jpg', Buffer.from(seen.image, 'base64'));
    console.log('after typing:', seen.problem || 'none');
    fs.writeFileSync('shots/elements.json', JSON.stringify(seen.elements, null, 1));
    assert.ok(seen.elements.some(e => e.value.includes('ULTRON typed this')), 'typed text was not read back');
    await computer.call('press_keys', { keys: 'ctrl+a' });
    await computer.call('press_keys', { keys: 'backspace' });
    await computer.call('scroll', { direction: 'down', amount: 2 });
    const out = await computer.call('run_powershell', { command: 'Write-Output (6*7)' });
    assert.strictEqual(out.output, '42');
    await assert.rejects(computer.call('open_url', { url: 'file:///c:/windows' }));
    console.log('computer control OK');
  } finally {
    computer.stop();
    try { process.kill(notepad.pid); } catch {}
  }
})().catch(e => { console.error(e); process.exit(1); });
