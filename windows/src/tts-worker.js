// ULTRON's one permanent voice ("style 7"), made on the laptop. Runs in its own process so the
// window never freezes while a sentence is being prepared.
const path = require('path');
const speech = require('./speech');
const dsp = require('./dsp');

const STYLE = Object.freeze({ speaker: 6, pitch: 0.9, speed: 1.0, steps: 5 });

function createVoice(dir) {
  const sherpa = require('sherpa-onnx-node');
  const f = n => path.join(dir, n);
  const tts = new sherpa.OfflineTts({
    model: {
      supertonic: {
        durationPredictor: f('duration_predictor.int8.onnx'), textEncoder: f('text_encoder.int8.onnx'),
        vectorEstimator: f('vector_estimator.int8.onnx'), vocoder: f('vocoder.int8.onnx'),
        ttsJson: f('tts.json'), unicodeIndexer: f('unicode_indexer.bin'), voiceStyle: f('voice.bin')
      },
      numThreads: 4, provider: 'cpu', debug: false
    },
    maxNumSentences: 1
  });
  return chunk => {
    const { text, lang } = speech.prepare(chunk);
    const audio = tts.generate({
      text, enableExternalBuffer: false,
      generationConfig: new sherpa.GenerationConfig({ sid: STYLE.speaker, speed: STYLE.speed, numSteps: STYLE.steps, extra: { lang } })
    });
    return { pcm: dsp.process(audio.samples, audio.sampleRate), rate: Math.round(audio.sampleRate * STYLE.pitch) };
  };
}

module.exports = { createVoice, STYLE };

if (process.parentPort) {
  let say = null, latest = 0;
  const queue = [];
  let busy = false;
  async function drain() {
    if (busy) return;
    busy = true;
    while (queue.length) {
      const job = queue.shift();
      if (job.id !== latest) continue;
      try {
        const audio = say(job.chunk);
        process.parentPort.postMessage({ id: job.id, pcm: Buffer.from(audio.pcm.buffer), rate: audio.rate, last: job.last });
      } catch (e) {
        process.parentPort.postMessage({ id: job.id, error: String(e.message || e) });
      }
      await new Promise(r => setImmediate(r)); // lets a "stop" arrive between sentences
    }
    busy = false;
  }
  process.parentPort.on('message', ({ data }) => {
    if (data.dir) { try { say = createVoice(data.dir); } catch (e) { process.parentPort.postMessage({ fatal: String(e.message || e) }); } return; }
    latest = data.id;
    if (!data.text || !say) return;
    const list = speech.chunks(data.text);
    list.forEach((chunk, i) => queue.push({ id: data.id, chunk, last: i === list.length - 1 }));
    drain();
  });
}
