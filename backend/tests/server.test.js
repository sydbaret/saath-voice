const { test } = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { Readable } = require('node:stream');
const { createApp } = require('../server');

// Only the Sarvam transport is replaced. Requests to Express use real local HTTP.
const testKey = 'synthetic-test-subscription';
const jsonHeaders = { 'content-type': 'application/json' };
const textRequest = {
  text: 'মায়াকে কল করব?', model: 'bulbul:v3', target_language_code: 'bn-IN',
  speaker: 'priya', pace: 1, output_audio_codec: 'wav'
};

function wav(size = 3200) {
  const data = Buffer.alloc(44 + size);
  data.write('RIFF');
  data.writeUInt32LE(data.length - 8, 4);
  data.write('WAVEfmt ', 8);
  data.writeUInt32LE(16, 16);
  data.writeUInt16LE(1, 20);
  data.writeUInt16LE(1, 22);
  data.writeUInt32LE(16000, 24);
  data.writeUInt32LE(32000, 28);
  data.writeUInt16LE(2, 32);
  data.writeUInt16LE(16, 34);
  data.write('data', 36);
  data.writeUInt32LE(data.length - 44, 40);
  return data;
}

function recording(bytes = wav()) {
  const form = new FormData();
  form.set('file', new Blob([bytes], { type: 'audio/wav' }), 'private-device-name.wav');
  form.set('language_code', 'hi-IN');
  form.set('mode', 'transcribe');
  form.set('model', 'saaras:v4');
  return form;
}

async function bridge(t, { key = testKey, upstream, timeoutMs } = {}) {
  const calls = [];
  const app = createApp({
    apiKey: key, timeoutMs,
    fetchImpl: async (url, options) => {
      calls.push({ url, ...options });
      if (!upstream) throw new Error('Unexpected upstream request');
      return upstream(options);
    }
  });
  const server = app.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => new Promise(resolve => {
    server.close(resolve);
    server.closeAllConnections();
  }));
  const base = 'http://127.0.0.1:' + server.address().port;
  const request = (path, options) => fetch(base + path, options);
  const pair = await request('/pairing-credential');
  assert.equal(pair.status, 200);
  assert.equal(pair.headers.get('cache-control'), 'no-store');
  const { credential } = await pair.json();
  assert.ok(credential);
  const headers = { 'X-Pairing-Credential': credential };
  const transcribe = (body = recording()) =>
    request('/speech-to-text', { method: 'POST', headers, body });
  const synthesize = (input = textRequest) => request('/text-to-speech', {
    method: 'POST', headers: { ...headers, ...jsonHeaders }, body: JSON.stringify(input)
  });
  return { calls, headers, request, transcribe, synthesize };
}

test('server starts and health check works without sending anything to Sarvam', async t => {
  const { request, calls } = await bridge(t);
  const res = await request('/health');
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.status, 'ok');
  assert.equal(body.speechAvailable, true);
  assert.equal(JSON.stringify(body).includes(testKey), false);
  assert.equal(calls.length, 0);
});

for (const [label, headers] of [
  ['invalid', { 'X-API-Key': 'wrong' }], ['missing', {}],
  ['invalid pairing', { 'X-Pairing-Credential': 'expired' }]
]) {
  test(label + ' authentication returns 401 on both speech routes', async t => {
    const { request, calls } = await bridge(t);
    for (const path of ['/speech-to-text', '/text-to-speech']) {
      const res = await request(path, { method: 'POST', headers });
      assert.equal(res.status, 401);
      assert.equal((await res.json()).error.code, 'UNAUTHORIZED');
    }
    assert.equal(calls.length, 0);
  });
}

test('an unconfigured bridge reports unavailable and never transmits speech', async t => {
  const { request, calls, transcribe, synthesize } = await bridge(t, { key: '  ' });
  assert.equal((await (await request('/health')).json()).speechAvailable, false);
  for (const send of [transcribe, synthesize]) {
    const res = await send();
    assert.equal(res.status, 503);
    assert.equal((await res.json()).error.code, 'SPEECH_NOT_CONFIGURED');
  }
  assert.equal(calls.length, 0);
});

test('speech-to-text forwards Android multipart WAV to Saaras and returns only the transcript', async t => {
  const { transcribe, calls } = await bridge(t, {
    upstream: () => Response.json({ transcript: '  माया की चैट खोलो।  ', request_id: 'private' })
  });
  const input = recording();
  input.set('unrelated', 'private');
  const res = await transcribe(input);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { transcript: 'माया की चैट खोलो।' });
  assert.equal(calls.length, 1);
  const call = calls[0];
  assert.equal(call.url, 'https://api.sarvam.ai/speech-to-text');
  assert.equal(call.method, 'POST');
  assert.equal(call.redirect, 'error');
  assert.deepEqual(call.headers, { 'api-subscription-key': testKey });
  const form = call.body;
  assert.deepEqual([...form.keys()].sort(), ['file', 'language_code', 'mode', 'model']);
  assert.equal(form.get('file').name, 'speech.wav');
  assert.equal(form.get('file').type, 'audio/wav');
  assert.deepEqual(Buffer.from(await form.get('file').arrayBuffer()), wav());
  assert.equal(form.get('language_code'), 'hi-IN');
  assert.equal(form.get('model'), 'saaras:v4');
  assert.equal(form.get('mode'), 'transcribe');
});

test('text-to-speech maps the Android language field for Bulbul and returns playable WAV data', async t => {
  const audio = wav().toString('base64');
  const { synthesize, calls } = await bridge(t, {
    upstream: () => Response.json({ audios: [audio], request_id: 'private' })
  });
  const res = await synthesize({ ...textRequest, unrelated: 'private' });
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { audios: [audio] });
  assert.equal(calls.length, 1);
  const call = calls[0];
  assert.equal(call.url, 'https://api.sarvam.ai/text-to-speech');
  assert.equal(call.method, 'POST');
  assert.equal(call.redirect, 'error');
  assert.deepEqual(call.headers, { ...jsonHeaders, 'api-subscription-key': testKey });
  assert.deepEqual(JSON.parse(call.body), {
    text: textRequest.text, model: 'bulbul:v3', language_code: 'bn-IN',
    speaker: 'priya', pace: 1, output_audio_codec: 'wav'
  });
});

test('rejects malformed, empty and unsupported recordings before forwarding', async t => {
  const { transcribe, calls } = await bridge(t);
  const badModel = recording();
  badModel.set('model', 'other');
  const missing = recording();
  missing.delete('file');
  const inconsistent = wav();
  inconsistent.writeUInt32LE(8000, 24);
  for (const form of [recording(Buffer.alloc(0)), recording(Buffer.alloc(128)), badModel, missing,
    recording(inconsistent), recording(wav(3))]) {
    assert.equal((await transcribe(form)).status, 400);
  }
  assert.equal((await transcribe('not a recording')).status, 415);
  assert.equal(calls.length, 0);
});

test('accepts a full 30-second recording and rejects even one extra sample', async t => {
  const { transcribe, calls } = await bridge(t, {
    upstream: () => Response.json({ transcript: 'hello' })
  });
  const maxSize = 30 * 16000 * 2;
  assert.equal((await transcribe(recording(wav(maxSize)))).status, 200);
  assert.equal((await transcribe(recording(wav(maxSize + 2)))).status, 400);
  assert.equal(calls.length, 1);
});

test('rejects malformed, empty and unsupported synthesis input before forwarding', async t => {
  const { synthesize, request, headers, calls } = await bridge(t);
  for (const input of [{ text: ' ' }, { text: 'x'.repeat(2501) }, { pace: 4 },
    { model: 'other' }, { output_audio_codec: 'mp3' }, { target_language_code: 'invalid' }]) {
    assert.equal((await synthesize({ ...textRequest, ...input })).status, 400);
  }
  assert.equal((await request('/text-to-speech', {
    method: 'POST', headers: { ...jsonHeaders, ...headers }, body: '{'
  })).status, 400);
  assert.equal(calls.length, 0);
});

test('malformed route returns 404', async t => {
  const { request } = await bridge(t);
  assert.equal((await request('/unknown')).status, 404);
});

test('oversized payload returns 413 even for chunked uploads', async t => {
  const { request, calls } = await bridge(t);
  const huge = Buffer.alloc(1024 * 1024 + 1);
  for (const body of [huge, Readable.from([huge])]) {
    const res = await request('/speech-to-text', {
      method: 'POST', headers: { 'X-API-Key': testKey }, body, duplex: 'half'
    });
    assert.equal(res.status, 413);
    assert.equal((await res.json()).error.code, 'PAYLOAD_TOO_LARGE');
  }
  assert.equal(calls.length, 0);
});

test('preserves quota and access errors without disclosing upstream details', async t => {
  for (const [status, expected] of [[402, 402], [403, 403], [429, 429], [500, 502], [504, 504]]) {
    const { synthesize } = await bridge(t, {
      upstream: () => Response.json({ error: { message: 'private upstream diagnostic' } }, { status })
    });
    const res = await synthesize();
    assert.equal(res.status, expected);
    assert.doesNotMatch(await res.text(), /private upstream diagnostic/);
  }
});

test('malformed or failed upstream replies never become commands or audio', async t => {
  const replies = [
    () => Response.json({ transcript: 'make a call', error: 'unavailable' }),
    () => Response.json({ transcript: 123 }),
    () => new Response('not-json'),
    () => { throw new Error('private detail'); },
    () => Response.json({ audios: ['not audio'] })
  ];
  const { transcribe, synthesize } = await bridge(t, { upstream: () => replies.shift()() });
  for (const send of [transcribe, transcribe, transcribe, transcribe, synthesize]) {
    const res = await send();
    assert.equal(res.status, 502);
    assert.doesNotMatch(await res.text(), /make a call|private detail|not audio/);
  }
});

test('aborts slow upstream work and returns a single timeout', async t => {
  const { synthesize, calls } = await bridge(t, {
    timeoutMs: 25, upstream: ({ signal }) => new Promise((resolve, reject) => {
      signal.addEventListener('abort', () => reject(signal.reason), { once: true });
    })
  });
  const res = await synthesize();
  assert.equal(res.status, 504);
  assert.equal((await res.json()).error.code, 'SPEECH_TIMEOUT');
  assert.ok(calls[0].signal.aborted);
});

test('disconnecting during synthesis cancels the upstream request', { timeout: 3000 }, async t => {
  const started = Promise.withResolvers();
  const { request, headers } = await bridge(t, {
    upstream: async ({ signal }) => {
      started.resolve(signal);
      await once(signal, 'abort');
      throw signal.reason;
    }
  });
  const client = new AbortController();
  const pending = request('/text-to-speech', {
    method: 'POST', headers: { ...jsonHeaders, ...headers },
    body: JSON.stringify(textRequest), signal: client.signal
  });
  const signal = await started.promise;
  const cancelled = once(signal, 'abort');
  client.abort();
  await assert.rejects(pending, { name: 'AbortError' });
  await cancelled;
});

test('rate limiting protects both endpoints and prevents additional upstream requests', async t => {
  const { transcribe, synthesize, calls } = await bridge(t, {
    upstream: () => Response.json({ transcript: 'hello' })
  });
  for (let i = 0; i < 10; i++) assert.equal((await transcribe()).status, 200);
  assert.equal((await synthesize()).status, 429);
  assert.equal(calls.length, 10);
});

test('pairing cannot be read from a browser origin', async t => {
  const { request } = await bridge(t);
  const res = await request('/pairing-credential', { headers: { Origin: 'https://example.org' } });
  assert.equal(res.status, 403);
  assert.equal((await res.json()).credential, undefined);
});
