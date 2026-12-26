const { test } = require('node:test');
const assert = require('node:assert');
const http = require('node:http');
const { URL } = require('node:url');
const BASE = 'http://127.0.0.1:4319';
function request(path, options = {}) {
  return new Promise((resolve, reject) => {
    const url = new URL(path, BASE);
    const req = http.request({
      hostname: url.hostname,
      port: url.port,
      path: url.pathname + url.search,
      method: options.method || 'GET',
      headers: options.headers
    }, (res) => {
      let data = '';
      res.on('data', chunk => data += chunk);
      res.on('end', () => resolve({ status: res.statusCode, body: data }));
    });
    req.on('error', reject);
    if (options.body) {
      req.write(JSON.stringify(options.body));
      req.end();
    } else {
      req.end();
    }
  });
}
let serverProcess = null;
test('server starts and health check works', async () => {
  const res = await request('/health');
  assert.strictEqual(res.status, 200);
  const body = JSON.parse(res.body);
  assert.ok(body.status === 'ok');
});
test('invalid authentication on speech-to-text returns 401', async () => {
  const res = await request('/speech-to-text', {
    method: 'POST',
    headers: { 'X-API-Key': 'wrong' }
  });
  assert.strictEqual(res.status, 401);
  const body = JSON.parse(res.body);
  assert.strictEqual(body.error.code, 'UNAUTHORIZED');
});
test('missing authentication on speech-to-text returns 401', async () => {
  const res = await request('/speech-to-text', {
    method: 'POST'
  });
  assert.strictEqual(res.status, 401);
  const body = JSON.parse(res.body);
  assert.strictEqual(body.error.code, 'UNAUTHORIZED');
});
test('speech-to-text returns unavailable', async () => {
  const res = await request('/speech-to-text', {
    method: 'POST',
    headers: { 'X-API-Key': process.env.SARVAM_API_KEY || 'testkey' },
    body: { audio: 'base64data' }
  });
  assert.strictEqual(res.status, 501);
  const body = JSON.parse(res.body);
  assert.strictEqual(body.error.code, 'NOT_IMPLEMENTED');
  assert.ok(body.error.details.status === 'unavailable');
});
test('text-to-speech returns unavailable', async () => {
  const res = await request('/text-to-speech', {
    method: 'POST',
    headers: { 'X-API-Key': process.env.SARVAM_API_KEY || 'testkey' },
    body: { text: 'hello' }
  });
  assert.strictEqual(res.status, 501);
  const body = JSON.parse(res.body);
  assert.strictEqual(body.error.code, 'NOT_IMPLEMENTED');
});
test('malformed route returns 404', async () => {
  const res = await request('/unknown');
  assert.strictEqual(res.status, 404);
});
test('oversized payload returns 413', async () => {
  const huge = 'x'.repeat(1024 * 1024 + 1);
  const res = await request('/speech-to-text', {
    method: 'POST',
    headers: {
      'X-API-Key': process.env.SARVAM_API_KEY || 'testkey',
      'Content-Length': String(huge.length)
    },
    body: huge
  });
  assert.strictEqual(res.status, 413);
});
