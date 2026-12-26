const express = require('express');
const { pairing } = require('./pairing');
const { SpeechError, transcription, synthesis, requestSpeech } = require('./sarvam');

const HOST = '127.0.0.1';
const MAX_BODY_SIZE = 1024 * 1024;
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_REQUESTS = 10;

function fail(res, status, code, message, details = null) {
  res.status(status).json({ error: { code, message, details } });
}

function createApp({ apiKey, fetchImpl = fetch, timeoutMs = 12_000, sessions = pairing(), clock = Date.now } = {}) {
  const app = express();
  const key = apiKey?.trim();
  let windowStart = 0;
  let requestCount = 0;
  app.disable('x-powered-by');
  app.disable('etag');
  app.use((req, res, next) => {
    res.set('Cache-Control', 'no-store');
    // ADB reverse can leave a pooled socket apparently usable after Node's
    // idle timeout. Close each local exchange explicitly so the next turn
    // uses a fresh TLS connection without ever retrying a paid request.
    res.set('Connection', 'close');
    // This local Android bridge has no browser clients.
    if (req.headers.origin || ![HOST, 'localhost'].includes(req.hostname)) {
      return fail(res, 403, 'FORBIDDEN', 'Local clients only.');
    }
    next();
  });

  app.get('/health', (req, res) => {
    res.json({ status: 'ok', protocol: 2, speechAvailable: Boolean(key),
      timestamp: new Date().toISOString(), version: require('./package.json').version });
  });

  app.post('/pairing-credential', (req, res) => {
    const credential = sessions.redeem(req.get('x-pairing-code'));
    if (!credential) return fail(res, 401, 'PAIRING_REJECTED', 'New pairing code required.');
    res.json({ credential });
  });

  function authenticate(req, res, next) {
    req.sessionSignal = sessions.lookup(req.get('x-pairing-credential'));
    if (!req.sessionSignal) return fail(res, 401, 'UNAUTHORIZED', 'Invalid or expired session.');
    next();
  }

  app.get('/session', authenticate, (req, res) => res.json({ active: true }));
  app.delete('/session', authenticate, (req, res) => {
    sessions.revoke(req.get('x-pairing-credential'));
    res.sendStatus(204);
  });

  function limitSpeech(req, res, next) {
    if (!key) {
      return fail(res, 503, 'SPEECH_NOT_CONFIGURED', 'Configure the Sarvam API key on the computer.');
    }
    // All requests originate on loopback. Keep a single bounded window for this process.
    const now = clock();
    if (now - windowStart >= RATE_LIMIT_WINDOW_MS) {
      requestCount = 0;
      windowStart = now;
    }
    if (++requestCount > RATE_LIMIT_MAX_REQUESTS) {
      return fail(res, 429, 'LOCAL_RATE_LIMITED', 'Too many requests.',
        { limit: RATE_LIMIT_MAX_REQUESTS, windowMs: RATE_LIMIT_WINDOW_MS });
    }
    next();
  }

  // Enforce the limit on the actual bytes read, including chunked uploads.
  const readBody = express.raw({ type: () => true, limit: MAX_BODY_SIZE, inflate: false });

  function speechRoute(path, prepare) {
    app.post(path, authenticate, limitSpeech, readBody, async (req, res, next) => {
      if (req.sessionSignal.aborted) return fail(res, 401, 'UNAUTHORIZED', 'Session ended.');
      const controller = new AbortController();
      const cancel = () => controller.abort();
      const timer = setTimeout(cancel, timeoutMs);
      res.once('close', cancel);
      req.sessionSignal.addEventListener('abort', cancel, { once: true });
      try {
        const payload = await prepare(req);
        controller.signal.throwIfAborted();
        const result = await requestSpeech(path, payload, key, controller.signal, fetchImpl);
        controller.signal.throwIfAborted();
        if (!res.destroyed) res.json(result);
      } catch (err) {
        if (res.destroyed) return;
        if (req.sessionSignal.aborted) return fail(res, 401, 'UNAUTHORIZED', 'Session ended.');
        if (controller.signal.aborted) {
          return fail(res, 504, 'SPEECH_TIMEOUT', 'Sarvam did not respond in time.');
        }
        if (err instanceof SpeechError) return next(err);
        // Network errors and upstream response bodies may contain private data.
        fail(res, 502, 'SPEECH_UNAVAILABLE', 'Could not complete the Sarvam request.');
      } finally {
        clearTimeout(timer);
        res.off('close', cancel);
        req.sessionSignal.removeEventListener('abort', cancel);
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
  require('./bridge').start(createApp).catch(error => {
    // Only startup errors with fixed messages reach the terminal.
    console.error(error.code ? 'Bridge startup failed. Check local configuration.' : error.message);
    process.exitCode = 1;
  });
}

module.exports = { createApp };
