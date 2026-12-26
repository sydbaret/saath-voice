// Usage after installing both -PbridgeContract APKs on a disposable emulator:
// node tests/verify-android.js emulator-NNNN
const https = require('node:https');
const { promisify } = require('node:util');
const { execFile } = require('node:child_process');
const { once } = require('node:events');
const assert = require('node:assert/strict');
const { createApp } = require('../server');
const { pairing } = require('../pairing');
const { identity } = require('../bridge');

class ContractFailure extends Error {}

async function test() {
  const serial = process.argv[2];
  assert.match(serial, /^emulator-\d+$/);
  // Allow the same isolated, local ADB server used for installation and instrumentation.
  const adbPort = process.env.ANDROID_ADB_SERVER_PORT || '5037';
  assert.match(adbPort, /^\d{1,5}$/);
  const adb = (...args) => promisify(execFile)('adb', ['-P', adbPort, '-s', serial, ...args], {
    timeout: 60000, env: { PATH: process.env.PATH, HOME: process.env.HOME }
  });
  const sessions = pairing();
  const tls = identity();
  let recording;
  let count = 0;
  const apiKey = 'synthetic-transport';
  const fixture = createApp({ apiKey, sessions, fetchImpl: async (url, options) => {
    count++;
    const request = new Request(url, options);
    assert.equal(request.headers.get('api-subscription-key'), apiKey);
    assert.equal(request.headers.has('x-pairing-credential'), false);
    if (url === 'https://api.sarvam.ai/speech-to-text') {
      const form = await request.formData();
      assert.equal(form.get('language_code'), 'bn-IN');
      assert.equal(form.get('model'), 'saaras:v4');
      assert.equal(form.get('mode'), 'transcribe');
      recording = Buffer.from(await form.get('file').arrayBuffer());
      assert.equal(recording.length, 960044);
      return Response.json({ transcript: 'সুপ্রভাত' });
    }
    assert.equal(url, 'https://api.sarvam.ai/text-to-speech');
    const body = await request.json();
    assert.equal(body.language_code, 'bn-IN');
    assert.equal(body.text, 'সুপ্রভাত');
    assert.equal(body.model, 'bulbul:v3');
    assert.equal(body.speaker, 'priya');
    assert.equal(body.output_audio_codec, 'wav');
    return Response.json({ audios: [recording.toString('base64')] });
  } });
  let checkedSession = false;
  let revoked = false;
  const server = https.createServer(tls, (req, res) => {
    if (req.method === 'GET' && req.url === '/session') {
      res.on('finish', () => { checkedSession = res.statusCode === 200; });
    }
    if (req.method === 'DELETE' && req.url === '/session') {
      res.on('finish', () => { revoked = res.statusCode === 204; });
    }
    fixture(req, res);
  });
  server.keepAliveTimeout = 5000;
  server.listen(0, '127.0.0.1');
  await once(server, 'listening');
  const port = 'tcp:44319';
  let mapped = false;
  try {
    await adb('reverse', '--no-rebind', port, 'tcp:' + server.address().port);
    mapped = true;
    const result = await adb('shell', 'am', 'instrument', '-w',
      '-e', 'class', 'in.saath.voice.backend.BridgeContractTest#roundTripAndRevoke',
      '-e', 'fixtureCertificate', tls.cert.toString('base64'),
      '-e', 'fixtureCode', sessions.issue(),
      'in.saath.voice.test/androidx.test.runner.AndroidJUnitRunner');
    if (!result.stdout.includes('OK (1 test)')) {
      console.error(result.stdout.split('\n').filter(line =>
        /Error:|Exception:|BridgeContractTest.java:|Tests run:/.test(line)).slice(0, 6).join('\n'));
      throw new ContractFailure('Device assertion failed');
    }
    if (count !== 2) throw new ContractFailure('Unexpected speech request count');
    if (!checkedSession) throw new ContractFailure('Missing foreground session check after idle');
    if (!revoked) throw new ContractFailure('Missing session revocation on the bridge');
    const restart = await adb('shell', 'am', 'instrument', '-w',
      '-e', 'class', 'in.saath.voice.backend.BridgeContractTest#providerAfterUnpairAndRestart',
      'in.saath.voice.test/androidx.test.runner.AndroidJUnitRunner');
    if (!restart.stdout.includes('OK (1 test)')) throw new ContractFailure('Provider check after restart failed');
    console.log('Android HTTPS pairing, idle session, full 30-second WAV, Bengali round trip, revocation and restart passed.');
  } finally {
    sessions.close();
    server.close();
    server.closeAllConnections();
    if (mapped) await adb('reverse', '--remove', port);
  }
}

test().catch(error => {
  // An ADB error can contain the entire command, including the invitation.
  console.error('Bridge contract failed.', error instanceof ContractFailure
    ? error.message : 'Check the disposable emulator and test APK.');
  process.exitCode = 1;
});
