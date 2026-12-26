const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const https = require('node:https');
const net = require('node:net');
const readline = require('node:readline');
const { generateKeyPairSync } = require('node:crypto');
const { spawnSync } = require('node:child_process');
const { pairing } = require('./pairing');

const HOST = '127.0.0.1';
const PORT = 4319;
const directory = path.join(os.homedir(), '.config', 'saath');
const publicCertificate = path.join(directory, 'Saath-bridge.txt');

function readKey(file = path.join(directory, 'sarvam-api-key.txt'), env = process.env) {
  const configured = env.SARVAM_API_KEY?.trim();
  if (configured) return validate(configured);
  let fd;
  try {
    fd = fs.openSync(file, fs.constants.O_RDONLY | fs.constants.O_NOFOLLOW | fs.constants.O_NONBLOCK);
    const stat = fs.fstatSync(fd);
    if (!stat.isFile() || (stat.mode & 0o077) || stat.uid !== process.getuid() ||
        stat.nlink !== 1 || stat.size > 4096) throw new Error();
    return validate(fs.readFileSync(fd, 'utf8').trim());
  } catch (e) {
    if (e.code === 'ENOENT') return '';
    throw new Error('Use an owner-only (0600) regular file containing a single API key line.');
  } finally {
    if (fd !== undefined) fs.closeSync(fd);
  }
}

function validate(value) {
  if (!/^[\x21-\x7e]{1,4096}$/.test(value) || /^['"]|['"]$|^SARVAM_API_KEY=/.test(value)) {
    throw new Error('Supply only the API key on one line.');
  }
  return value;
}

// The private key never leaves memory. Only the public certificate is copied
// over the operator-authorized USB connection. No private CA or global trust.
function identity() {
  const { privateKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const key = privateKey.export({ type: 'pkcs8', format: 'pem' });
  const result = spawnSync('openssl', [
    'req', '-new', '-x509', '-key', '/dev/stdin', '-days', '7', '-subj', '/CN=Saath Bridge',
    '-addext', 'subjectAltName=IP:127.0.0.1', '-addext', 'extendedKeyUsage=serverAuth'
  ], { input: key, env: { PATH: process.env.PATH }, timeout: 10_000 });
  if (result.status !== 0) throw new Error('OpenSSL 3 or later is required to start the secure bridge.');
  return { key, cert: result.stdout, minVersion: 'TLSv1.2' };
}

function writeCertificate(cert) {
  fs.mkdirSync(directory, { recursive: true, mode: 0o700 });
  // A fresh file and atomic rename prevent accidentally following a link.
  const tmp = publicCertificate + '.' + process.pid;
  fs.writeFileSync(tmp, cert, { flag: 'wx', mode: 0o600 });
  fs.renameSync(tmp, publicCertificate);
}

function attachDevice() {
  const env = { PATH: process.env.PATH, HOME: os.homedir(), ANDROID_SERIAL: process.env.ANDROID_SERIAL };
  const adb = (...args) => spawnSync('adb', args, { env, timeout: 10_000, stdio: 'ignore' }).status === 0;
  if (!adb('get-state')) throw new Error('Select one authorized device with ANDROID_SERIAL or connect one USB device.');
  if (!adb('reverse', 'tcp:4319', 'tcp:4319')) throw new Error('ADB reverse failed for port 4319.');
  if (!adb('push', publicCertificate, '/sdcard/Download/Saath-bridge.txt')) {
    throw new Error('Could not transfer the public bridge certificate.');
  }
}

function checkPort() {
  return new Promise((resolve, reject) => {
    const probe = net.createServer();
    probe.once('error', () => reject(new Error('Port 4319 is occupied. Stop the previous bridge before starting.')));
    probe.listen(PORT, HOST, () => probe.close(resolve));
  });
}

async function start(createApp, args = process.argv.slice(2)) {
  try {
    await checkPort();
  } catch (failure) {
    if (!args.includes('--check')) throw failure;
    try {
      const status = await new Promise((resolve, reject) => {
        const check = https.get({
          host: HOST, port: PORT, path: '/health', ca: fs.readFileSync(publicCertificate),
          agent: false, timeout: 3000
        }, res => {
          let data = '';
          res.on('data', chunk => {
            data += chunk;
            if (data.length > 4096) res.destroy(new Error());
          });
          res.on('error', reject);
          res.on('end', () => {
            try { resolve(JSON.parse(data)); } catch { reject(new Error()); }
          });
        });
        check.once('timeout', () => check.destroy(new Error()));
        check.on('error', reject);
      });
      if (status.protocol !== 2 || status.status !== 'ok') throw new Error();
      console.log('Verified running HTTPS bridge, protocol 2. Speech configured:', status.speechAvailable === true);
      if (!status.speechAvailable) process.exitCode = 2;
      return;
    } catch {
      throw new Error('Port 4319 is occupied by an incompatible or unverified service.');
    }
  }
  const apiKey = readKey();
  if (args.includes('--check')) {
    console.log(apiKey ? 'Configuration present. Subscription unverified.' : 'No key configured.');
    console.log('Bridge protocol 2. Local port available.');
    if (!apiKey) process.exitCode = 2;
    return;
  }
  const tls = identity();
  const sessions = pairing();
  const server = https.createServer(tls, createApp({ apiKey, sessions }));
  server.requestTimeout = 15_000;
  server.headersTimeout = 10_000;
  let terminal;
  server.on('error', () => { console.error('Cannot start the HTTPS bridge on port 4319.'); process.exitCode = 1; });
  const close = () => {
    sessions.close();
    server.close();
    server.closeAllConnections();
    terminal?.close();
    process.stdin.pause();
  };
  server.listen(PORT, HOST, () => {
    try {
      writeCertificate(tls.cert);
      if (args.includes('--device')) attachDevice();
    } catch {
      console.error('Check the private configuration directory, ADB authorization and device selection.');
      close();
      process.exitCode = 1;
      return;
    }
    console.log('Saath HTTPS bridge listening on 127.0.0.1:4319 (protocol 2).');
    if (!apiKey) console.warn('Speech unavailable. Configure the private API key file and restart.');
    else if (process.stdin.isTTY && process.stdout.isTTY) {
      const invite = () => process.stdout.write('One-time pairing code (5 minutes)  ' + sessions.issue() + '\n');
      console.log('Connect one authorized phone and type usb to send the public certificate and show a pairing code.');
      console.log('Press Enter for a new code, type revoke to end access or press Ctrl+C to stop.');
      if (args.includes('--device')) invite();
      terminal = readline.createInterface({ input: process.stdin, output: process.stdout, historySize: 0 });
      terminal.on('line', line => {
        switch (line.trim()) {
          case 'usb':
            try {
              attachDevice();
              console.log('Choose Saath-bridge.txt in Downloads on the phone.');
              invite();
            } catch {
              console.error('Select one authorized device and check ADB reverse and Downloads access.');
            }
            break;
          case 'revoke':
            sessions.close();
            console.log('All sessions and pairing codes revoked.');
            break;
          case '': invite(); break;
          default: console.log('Type usb or revoke, or press Enter for a code.');
        }
      });
      terminal.once('SIGINT', close);
      terminal.once('close', () => { if (server.listening) close(); });
    } else {
      console.warn('Run in an interactive terminal to authorize a phone. No pairing code issued.');
    }
    process.once('SIGINT', close);
    process.once('SIGTERM', close);
  });
}

module.exports = { identity, readKey, start };
