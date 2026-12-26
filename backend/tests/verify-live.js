// Explicitly invoked only. Uses a synthetic greeting, never the user's audio.
// One synthesis and one transcription can consume subscription credits.
const https = require('node:https');
const { once } = require('node:events');
const { spawnSync } = require('node:child_process');
const { identity, readKey } = require('../bridge');
const { pairing } = require('../pairing');
const { createApp } = require('../server');

async function verify() {
  const apiKey = readKey();
  if (!apiKey || spawnSync('ffmpeg', ['-version'], { stdio: 'ignore' }).status !== 0) {
    throw new Error('Configure the private key and install FFmpeg first.');
  }
  const tls = identity();
  const sessions = pairing();
  const statuses = [];
  const upstream = async (url, options) => {
    const reply = await fetch(url, options);
    statuses.push(reply.status);
    console.log('Provider', new URL(url).pathname, reply.status);
    return reply;
  };
  const server = https.createServer(tls, createApp({ apiKey, sessions, fetchImpl: upstream }));
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  let token;
  async function request(route, method = 'GET', body, headers = {}) {
    const url = 'https://127.0.0.1:' + server.address().port + route;
    const message = new Request(url, { method, body, headers });
    const data = body ? Buffer.from(await message.arrayBuffer()) : undefined;
    const out = Object.fromEntries(message.headers);
    if (token) out['x-pairing-credential'] = token;
    return new Promise((resolve, reject) => {
      const call = https.request(url, { method, headers: out, ca: tls.cert, agent: false }, res => {
        const chunks = [];
        res.on('data', chunk => chunks.push(chunk));
        res.on('end', () => {
          console.log('Bridge', method, route, res.statusCode);
          if (res.statusCode === 204) return resolve({});
          if (res.statusCode !== 200) return reject(new Error('Route failed'));
          try { resolve(JSON.parse(Buffer.concat(chunks).toString())); } catch { reject(new Error('Invalid JSON')); }
        });
        res.on('error', reject);
      });
      call.on('error', reject);
      call.setTimeout(18_000, () => call.destroy());
      call.end(data);
    });
  }
  try {
    const health = await request('/health');
    if (health.protocol !== 2 || !health.speechAvailable) throw new Error('Not ready');
    token = (await request('/pairing-credential', 'POST', undefined, { 'x-pairing-code': sessions.issue() })).credential;
    if (!(await request('/session')).active) throw new Error('Inactive');
    const prompt = JSON.stringify({ text: 'नमस्ते, आप कैसे हैं?', target_language_code: 'hi-IN',
      speaker: 'priya', pace: 1, model: 'bulbul:v3', output_audio_codec: 'wav' });
    const answer = await request('/text-to-speech', 'POST', prompt, { 'content-type': 'application/json' });
    const pcm = spawnSync('ffmpeg', ['-v', 'error', '-i', 'pipe:0', '-ac', '1', '-ar', '16000',
      '-f', 's16le', 'pipe:1'], { input: Buffer.from(answer.audios[0], 'base64'), env: { PATH: process.env.PATH } });
    if (pcm.status !== 0 || !pcm.stdout.length) throw new Error('No audio');
    const header = Buffer.alloc(44);
    header.write('RIFF'); header.writeUInt32LE(pcm.stdout.length + 36, 4); header.write('WAVEfmt ', 8);
    header.writeUInt32LE(16, 16); header.writeUInt16LE(1, 20); header.writeUInt16LE(1, 22);
    header.writeUInt32LE(16000, 24); header.writeUInt32LE(32000, 28);
    header.writeUInt16LE(2, 32); header.writeUInt16LE(16, 34);
    header.write('data', 36); header.writeUInt32LE(pcm.stdout.length, 40);
    const form = new FormData();
    form.set('file', new Blob([header, pcm.stdout], { type: 'audio/wav' }), 'speech.wav');
    form.set('language_code', 'hi-IN');
    form.set('mode', 'transcribe');
    form.set('model', 'saaras:v4');
    const result = await request('/speech-to-text', 'POST', form);
    const matched = ['नमस्ते', 'आप', 'कैसे'].every(word => result.transcript.includes(word));
    console.log('Decoded audio length (s)', (pcm.stdout.length / 32000).toFixed(2), 'Hindi greeting matched', matched);
    if (!matched || statuses.length !== 2) throw new Error('Transcript mismatch');
  } finally {
    if (token) await request('/session', 'DELETE').catch(() => { process.exitCode = 1; });
    sessions.close();
    server.close();
  }
}

if (process.argv.includes('--live')) {
  verify().catch(() => {
    console.error('Live check incomplete. Check configuration, the reported status codes and connectivity.');
    process.exitCode = 1;
  });
}
