const express = require('express');
const crypto = require('node:crypto');
const { SpeechError, transcription, synthesis, requestSpeech } = require('./sarvam');

const PORT = 4319;
const HOST = '127.0.0.1';
const MAX_BODY_SIZE = 1024 * 1024;
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_REQUESTS = 10;

function fail(res, status, code, message, details = null) {
  res.status(status).json({ error: { code, message, details } });
}

function createApp({ apiKey, fetchImpl = fetch, timeoutMs = 12_000 } = {}) {
  const app = express();
  const key = apiKey?.trim();
  const pairingCredential = crypto.randomBytes(32).toString('hex');
  let windowStart = 0;
  let requestCount = 0;
  app.disable('x-powered-by');
  app.disable('etag');
  app.use((req, res, next) => {
    res.set('Cache-Control', 'no-store');
    // This local Android bridge has no browser clients.
    if (req.headers.origin || ![HOST, 'localhost'].includes(req.hostname)) {
      return fail(res, 403, 'FORBIDDEN', 'Local clients only.');
    }
    next();
  });

  app.get('/health', (req, res) => {
    res.json({ status: 'ok', speechAvailable: Boolean(key),
      timestamp: new Date().toISOString(), version: require('./package.json').version });
  });

  app.get('/pairing-credential', (req, res) => {
    res.json({ credential: pairingCredential });
  });

  function authenticate(req, res, next) {
    const pairing = req.get('x-pairing-credential');
    const api = req.get('x-api-key') || req.get('authorization')?.replace(/^Bearer /i, '');
    if (pairing !== pairingCredential && !(key && api === key)) {
      return fail(res, 401, 'UNAUTHORIZED', 'Invalid or missing credentials.');
    }
    if (!key) {
      return fail(res, 503, 'SPEECH_NOT_CONFIGURED', 'Configure the Sarvam API key on the computer.');
    }
    // All requests originate on loopback. Keep a single bounded window for this process.
    const now = Date.now();
    if (now - windowStart >= RATE_LIMIT_WINDOW_MS) {
      requestCount = 0;
      windowStart = now;
    }
    if (++requestCount > RATE_LIMIT_MAX_REQUESTS) {
      return fail(res, 429, 'RATE_LIMITED', 'Too many requests.',
        { limit: RATE_LIMIT_MAX_REQUESTS, windowMs: RATE_LIMIT_WINDOW_MS });
    }
    next();
  }

  // Enforce the limit on the actual bytes read, including chunked uploads.
  const readBody = express.raw({ type: () => true, limit: MAX_BODY_SIZE, inflate: false });

  function speechRoute(path, prepare) {
    app.post(path, authenticate, readBody, async (req, res, next) => {
      const controller = new AbortController();
      const cancel = () => controller.abort();
      const timer = setTimeout(cancel, timeoutMs);
      res.once('close', cancel);
      try {
        const payload = await prepare(req);
        const result = await requestSpeech(path, payload, key, controller.signal, fetchImpl);
        if (!res.destroyed) res.json(result);
      } catch (err) {
        if (res.destroyed) return;
        if (controller.signal.aborted) {
          return fail(res, 504, 'SPEECH_TIMEOUT', 'Sarvam did not respond in time.');
        }
        if (err instanceof SpeechError) return next(err);
        // Network errors and upstream response bodies may contain private data.
        fail(res, 502, 'SPEECH_UNAVAILABLE', 'Could not complete the Sarvam request.');
      } finally {
        clearTimeout(timer);
        res.off('close', cancel);
      }
    });
  }

  speechRoute('/speech-to-text', req => {
    if (!req.is('multipart/form-data')) {
      throw new SpeechError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Expected multipart/form-data.');
    }
    return transcription(req.body, req.get('content-type'));
  });
  speechRoute('/text-to-speech', req => {
    if (!req.is('application/json')) {
      throw new SpeechError(415, 'UNSUPPORTED_MEDIA_TYPE', 'Expected application/json.');
    }
    let input;
    try {
      input = JSON.parse(req.body.toString('utf8'));
    } catch {
      throw new SpeechError(400, 'INVALID_REQUEST', 'Expected valid JSON.');
    }
    return synthesis(input);
  });

  app.use((req, res) => fail(res, 404, 'NOT_FOUND', 'Route not found.'));
  app.use((err, req, res, next) => {
    if (res.headersSent) return next(err);
    if (err instanceof SpeechError) return fail(res, err.status, err.code, err.message);
    if (err.status === 413) {
      return fail(res, 413, 'PAYLOAD_TOO_LARGE', 'Request body exceeds maximum size.', { maxBytes: MAX_BODY_SIZE });
    }
    if (err.status === 415) return fail(res, 415, 'UNSUPPORTED_MEDIA_TYPE', 'Unsupported encoding.');
    if (err.status === 400) return fail(res, 400, 'INVALID_REQUEST', 'Invalid request body.');
    fail(res, 500, 'INTERNAL_ERROR', 'Internal server error.');
  });
  return app;
}

if (require.main === module) {
  const app = createApp({ apiKey: process.env.SARVAM_API_KEY });
  const server = app.listen(PORT, HOST, () => {
    console.log(`Saath speech bridge listening on http://${HOST}:${PORT}`);
    if (!process.env.SARVAM_API_KEY?.trim()) console.warn('Sarvam is not configured. Android speech remains available.');
  });
  server.on('error', err => {
    console.error(err.code === 'EADDRINUSE'
      ? 'Port 4319 is in use. Stop the previous Saath bridge before starting this one.'
      : 'Could not start the Saath speech bridge.');
    process.exitCode = 1;
  });
  const shutdown = () => server.close();
  process.once('SIGTERM', shutdown);
  process.once('SIGINT', shutdown);
}

module.exports = { createApp };
