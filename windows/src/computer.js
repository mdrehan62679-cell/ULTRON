// Talks to the PowerShell helper that reads the screen and moves the mouse and keyboard.
const { spawn } = require('child_process');
const path = require('path');
const readline = require('readline');

class Computer {
  constructor(script = path.join(__dirname, 'computer.ps1').replace('app.asar', 'app.asar.unpacked')) {
    this.script = script;
    this.waiting = new Map();
    this.id = 0;
  }

  start() {
    if (this.child) return;
    const child = spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', this.script], { windowsHide: true });
    this.child = child;
    let errors = '';
    child.stderr.on('data', d => { errors = (errors + d).slice(-600); });
    readline.createInterface({ input: child.stdout }).on('line', line => {
      let msg;
      try { msg = JSON.parse(line); } catch { return; }
      const job = this.waiting.get(msg.id);
      if (!job) return;
      this.waiting.delete(msg.id);
      clearTimeout(job.timer);
      msg.error ? job.reject(new Error(msg.error)) : job.resolve(msg.result || {});
    });
    const end = why => {
      if (this.child !== child) return;
      this.child = null;
      for (const job of this.waiting.values()) { clearTimeout(job.timer); job.reject(new Error(why)); }
      this.waiting.clear();
    };
    child.on('error', e => end(e.message));
    child.on('exit', () => end(`Screen helper stopped. ${errors}`));
    child.stdin.on('error', () => {});
  }

  call(op, args = {}) {
    this.start();
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => { this.stop(); reject(new Error(`${op} took too long`)); }, 60000);
      this.waiting.set(id, { resolve, reject, timer });
      const data = Buffer.from(JSON.stringify({ ...args, id, op }), 'utf8').toString('base64');
      this.child.stdin.write(data + '\n');
    });
  }

  stop() {
    const child = this.child;
    if (!child) return;
    this.child = null;
    child.kill();
    for (const job of this.waiting.values()) { clearTimeout(job.timer); job.reject(new Error('Stopped')); }
    this.waiting.clear();
  }
}

module.exports = { Computer };
