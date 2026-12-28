const test = require('node:test');
const assert = require('node:assert');
const { Agent, geminiClient } = require('../src/agent');
const { needsConfirm } = require('../src/policy');
const speech = require('../src/speech');
const dsp = require('../src/dsp');

const screen = { window: 'Notepad', process: 'notepad', hwnd: 5, width: 1920, height: 1080, image: 'AAAA',
  elements: [{ id: 1, type: 'Button', name: 'Delete file', x: 10, y: 20 }, { id: 2, type: 'Edit', name: 'Text', x: 50, y: 60 }] };
const fake = log => ({ call: async (op, a) => { log.push([op, a]); return op === 'observe' ? screen : op === 'at' ? { name: 'Send' } : {}; } });
const script = replies => { const bodies = []; return { bodies, generate: async b => { bodies.push(b); return replies.shift(); } }; };
const call = (name, args) => [{ functionCall: { name, args } }];

test('looks, types, then answers', async () => {
  const log = [], model = script([call('look', {}), call('type_text', { text: 'hello' }), [{ text: 'Ho gaya Boss.' }]]);
  const agent = new Agent({ generate: model.generate, computer: fake(log), confirm: async () => assert.fail('no confirmation expected') });
  assert.strictEqual(await agent.ask([{ text: 'type hello' }]), 'Ho gaya Boss.');
  assert.deepStrictEqual(log.map(l => l[0]), ['observe', 'focus', 'type_text', 'observe']);
  const images = model.bodies[2].contents.flatMap(c => c.parts).filter(p => p.inlineData);
  assert.strictEqual(images.length, 1, 'only the newest screenshot is sent');
});

test('a refused delete click never reaches the laptop', async () => {
  const log = [], asked = [];
  const model = script([call('look', {}), call('click', { element: 1 }), [{ text: 'Theek hai.' }]]);
  const agent = new Agent({ generate: model.generate, computer: fake(log), confirm: async r => { asked.push(r); return false; } });
  await agent.ask([{ text: 'delete it' }]);
  assert.strictEqual(asked.length, 1);
  assert.ok(!log.some(l => l[0] === 'click'));
});

test('a click by position is checked by what is under it', async () => {
  const log = [], asked = [];
  const model = script([call('look', {}), call('click', { x: 500, y: 500 }), [{ text: 'ok' }]]);
  const agent = new Agent({ generate: model.generate, computer: fake(log), confirm: async r => { asked.push(r); return true; } });
  await agent.ask([{ text: 'go' }]);
  assert.match(asked[0], /Send/);
  assert.deepStrictEqual(log.find(l => l[0] === 'click')[1].x, 960);
});

test('commands and terminals always ask', () => {
  assert.ok(needsConfirm('run_powershell', { command: 'dir' }));
  assert.ok(needsConfirm('type_text', { text: 'x' }, { process: 'WindowsTerminal' }));
  assert.ok(needsConfirm('press_keys', { keys: 'shift+delete' }));
  assert.strictEqual(needsConfirm('click', {}, screen, 'File'), null);
});

test('a failed turn leaves the chat usable', async () => {
  const agent = new Agent({ generate: async () => { throw new Error('offline'); }, computer: fake([]), confirm: async () => true });
  await assert.rejects(agent.ask([{ text: 'hi' }]));
  assert.strictEqual(agent.history.length, 0);
});

test('falls back to the next model and keeps the key out of the address', async () => {
  const urls = [];
  const generate = geminiClient(() => 'KEY', () => 'old-model', async url => {
    urls.push(url);
    return urls.length === 1 ? { ok: false, status: 404, statusText: '', text: async () => '' }
      : { ok: true, json: async () => ({ candidates: [{ content: { parts: [{ text: 'hi' }] } }] }) };
  });
  assert.deepStrictEqual(await generate({}), [{ text: 'hi' }]);
  assert.strictEqual(urls.length, 2);
  assert.ok(!urls.join().includes('KEY'));
});

test('voice text and tone', () => {
  assert.strictEqual(speech.prepare('Aapka kaam ho gaya').lang, 'hi');
  assert.strictEqual(speech.prepare('The file is open').lang, 'en');
  const out = dsp.process(Float32Array.from({ length: 4410 }, (_, i) => Math.sin(i / 7)), 44100);
  assert.strictEqual(out.length, 4410);
  assert.ok(Math.max(...out) <= 31130);
});
