const { test } = require('node:test');
const assert = require('node:assert/strict');
const { once } = require('node:events');
const { Readable } = require('node:stream');
const { createApp } = require('../server');
const { pairing, CODE_LIFETIME, SESSION_LIFETIME } = require('../pairing');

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
  for (let i = 44; i + 1 < data.length; i += 2) data.writeInt16LE(i % 64 < 32 ? 2048 : -2048, i);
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

async function bridge(t, { key = testKey, upstream, timeoutMs, clock = Date.now } = {}) {
  const calls = [];
  const sessions = pairing(clock);
  const app = createApp({
    apiKey: key, timeoutMs, sessions, clock,
    fetchImpl: async (url, options) => {
      calls.push({ url, ...options });
      if (!upstream) throw new Error('Unexpected upstream request');
      return upstream(options);
    }
  });
  const server = app.listen(0, '127.0.0.1');
  await once(server, 'listening');
  t.after(() => new Promise(resolve => {
    sessions.close();
    server.close(resolve);
    server.closeAllConnections();
  }));
  const base = 'http://127.0.0.1:' + server.address().port;
  const request = (path, options) => fetch(base + path, options);
  const pair = await request('/pairing-credential', {
    method: 'POST', headers: { 'X-Pairing-Code': sessions.issue() }
  });
  assert.equal(pair.status, 200);
  assert.equal(pair.headers.get('cache-control'), 'no-store');
  assert.equal(pair.headers.get('connection'), 'close');
  const { credential } = await pair.json();
  assert.ok(credential);
  const headers = { 'X-Pairing-Credential': credential };
  const transcribe = (body = recording()) =>
    request('/speech-to-text', { method: 'POST', headers, body });
  const synthesize = (input = textRequest) => request('/text-to-speech', {
    method: 'POST', headers: { ...headers, ...jsonHeaders }, body: JSON.stringify(input)
  });
  return { calls, headers, request, transcribe, synthesize, sessions };
}

test('server starts and health check works without sending anything to Sarvam', async t => {
  const { request, calls } = await bridge(t);
  const res = await request('/health');
  assert.equal(res.status, 200);
  const body = await res.json();
  assert.equal(body.status, 'ok');
  assert.equal(body.protocol, 2);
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
  const { request, calls, headers } = await bridge(t);
  const huge = Buffer.alloc(1024 * 1024 + 1);
  for (const body of [huge, Readable.from([huge])]) {
    const res = await request('/speech-to-text', {
      method: 'POST', headers, body, duplex: 'half'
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

for (const [scenario, response] of [
  ['partial HTTP response', () => Response.json({ transcript: 'yes' }, { status: 206 })],
  ['conflicting keys', () => new Response('{"transcript":"no","transcr\\u0069pt":"yes"}')],
  ['error field', () => Response.json({ transcript: 'yes', error: false })],
  ['invalid UTF-8', () => new Response(Buffer.concat([
    Buffer.from('{"transcript":"yes","meta":"'), Buffer.of(0xff), Buffer.from('"}')
  ]))]
]) {
  test('refuses a transcript from a provider reply with ' + scenario, async t => {
    const { transcribe, calls } = await bridge(t, { upstream: response });
    const res = await transcribe();
    assert.equal(res.status, 502);
    assert.equal((await res.json()).error.code, 'INVALID_SPEECH_RESPONSE');
    assert.equal(calls.length, 1);
  });
}

test('metadata and quoted text cannot be confused with duplicate fields', async t => {
  const reply = { words: [{ transcript: 'yes' }], transcript: 'say "transcript": {no}' };
  const { transcribe } = await bridge(t, { upstream: () => Response.json(reply) });
  assert.deepEqual(await (await transcribe()).json(), { transcript: reply.transcript });
});

test('a single prompt must have exactly one audio response', async t => {
  const audio = wav().toString('base64');
  const { synthesize } = await bridge(t, { upstream: () => Response.json({ audios: [audio, audio] }) });
  assert.equal((await synthesize()).status, 502);
});

test('silence is not a successful spoken prompt', async t => {
  const silent = wav();
  silent.fill(0, 44);
  const { synthesize } = await bridge(t, { upstream: () => Response.json({ audios: [silent.toString('base64')] }) });
  assert.equal((await synthesize()).status, 502);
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

test('one-time invitation cannot be retrieved or replayed, copied API keys never grant local access', async t => {
  const { request, headers, sessions, calls } = await bridge(t);
  const pair = code => request('/pairing-credential', { method: 'POST', headers: { 'X-Pairing-Code': code } });
  assert.equal((await request('/pairing-credential')).status, 404);
  const code = sessions.issue();
  const response = await pair(code);
  assert.equal(response.status, 200);
  const next = { 'X-Pairing-Credential': (await response.json()).credential };
  assert.equal((await pair(code)).status, 401);
  assert.equal((await request('/session', { headers })).status, 401);
  assert.equal((await request('/session', { headers: next })).status, 200);
  assert.equal((await request('/session', { method: 'DELETE', headers: next })).status, 204);
  assert.equal((await request('/session', { headers: next })).status, 401);
  assert.equal((await request('/text-to-speech', { method: 'POST', headers: { 'X-API-Key': testKey } })).status, 401);
  assert.equal(calls.length, 0);
});

test('session and invitation expiry, attempt budget, and quota reset use a controlled clock', async t => {
  let now = 60000;
  const { sessions, headers, transcribe, calls } = await bridge(t, {
    clock: () => now, upstream: () => Response.json({ transcript: 'hello' })
  });
  let code = sessions.issue();
  for (let i = 0; i < 5; i++) assert.equal(sessions.redeem('invalid'), null);
  assert.equal(sessions.redeem(code), null);
  code = sessions.issue();
  now += CODE_LIFETIME;
  assert.equal(sessions.redeem(code), null);
  for (let i = 0; i < 10; i++) assert.equal((await transcribe()).status, 200);
  assert.equal((await (await transcribe()).json()).error.code, 'LOCAL_RATE_LIMITED');
  now += 60_000;
  assert.equal((await transcribe()).status, 200);
  now += SESSION_LIFETIME;
  assert.equal(sessions.lookup(headers['X-Pairing-Credential']), null);
  assert.equal((await transcribe()).status, 401);
  assert.equal(calls.length, 11);
});

test('revocation aborts pending work and refuses new requests', { timeout: 3000 }, async t => {
  const started = Promise.withResolvers();
  const { synthesize, request, headers, calls } = await bridge(t, {
    upstream: async ({ signal }) => {
      started.resolve();
      await once(signal, 'abort');
      throw signal.reason;
    }
  });
  const pending = synthesize();
  await started.promise;
  assert.equal((await request('/session', { method: 'DELETE', headers })).status, 204);
  assert.equal((await pending).status, 401);
  assert.equal((await synthesize()).status, 401);
  assert.equal(calls.length, 1);
});

test('ambiguous fields, unsupported rates and conflicting language codes fail before forwarding', async t => {
  const { transcribe, synthesize, calls } = await bridge(t);
  const duplicate = recording();
  duplicate.append('language_code', 'bn-IN');
  assert.equal((await transcribe(duplicate)).status, 400);
  const invalid = wav();
  invalid.writeUInt32LE(22050, 24);
  invalid.writeUInt32LE(44100, 28);
  assert.equal((await transcribe(recording(invalid))).status, 400);
  assert.equal((await synthesize({ ...textRequest, language_code: 'hi-IN' })).status, 400);
  assert.equal(calls.length, 0);
});

test('bounds chunked and declared replies, and rejects corrupted WAV containers', async t => {
  const corrupt = wav();
  corrupt.writeUInt32LE(0, 40);
  const replies = [
    () => new Response(Readable.from([Buffer.alloc(65536), Buffer.alloc(1)])),
    () => new Response('{}', { headers: { 'content-length': String(12 * 1024 * 1024 + 1) } }),
    () => Response.json({ audios: [corrupt.toString('base64')] }),
    () => Response.json({ transcript: '  ' })
  ];
  const { transcribe, synthesize } = await bridge(t, { upstream: () => replies.shift()() });
  for (const send of [transcribe, synthesize, synthesize]) {
    const res = await send();
    assert.equal(res.status, 502);
    assert.equal((await res.json()).error.code, 'INVALID_SPEECH_RESPONSE');
  }
  assert.equal((await (await transcribe()).json()).error.code, 'NO_SPEECH');
});

test('private configuration uses one line, accepts private files and rejects unsafe sources', () => {
  const fs = require('node:fs');
  const path = require('node:path');
  const os = require('node:os');
  const { readKey } = require('../bridge');
  const root = fs.mkdtempSync(path.join(os.tmpdir(), 'saath-key-fixture-'));
  const config = path.join(root, 'test.txt');
  try {
    assert.equal(readKey(config, {}), '');
    fs.writeFileSync(config, testKey + '\n', { mode: 0o600 });
    assert.equal(readKey(config, {}), testKey);
    fs.symlinkSync(config, config + '.link');
    assert.throws(() => readKey(config + '.link', {}));
    fs.writeFileSync(config, testKey + '\nextra');
    assert.throws(() => readKey(config, {}));
    fs.writeFileSync(config, testKey);
    fs.chmodSync(config, 0o644);
    assert.throws(() => readKey(config, {}));
  } finally {
    fs.rmSync(root, { recursive: true });
  }
});
