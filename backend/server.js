const express = require('express');
const crypto = require('crypto');

const app = express();
const PORT = 4319;
const HOST = '127.0.0.1';
const MAX_BODY_SIZE = 1024 * 1024; // 1 MB
const RATE_LIMIT_WINDOW_MS = 60 * 1000;
const RATE_LIMIT_MAX_REQUESTS = 10;
const REQUEST_TIMEOUT_MS = 5000;

// In-memory store for rate limiting
const clientRequests = new Map();

// Temporary pairing credential
const pairingCredential = crypto.randomBytes(32).toString('hex');

// Auth middleware
function authenticate(req, res, next) {
  const pairing = req.headers['x-pairing-credential'];
  const api = req.headers['x-api-key'] || req.headers['authorization']?.replace('Bearer ', '');
  if (!pairing && !api) {
    return res.status(401).json({
      error: {
        code: 'UNAUTHORIZED',
        message: 'Invalid or missing credentials',
        details: { requiredHeaders: ['X-Pairing-Credential', 'X-API-Key'] }
      }
    });
  }
  if (pairing && pairing === pairingCredential) {
    next();
    return;
  }
  if (api && api === process.env.SARVAM_API_KEY) {
    next();
    return;
  }
  res.status(401).json({
    error: {
      code: 'UNAUTHORIZED',
      message: 'Invalid or missing credentials',
      details: { requiredHeaders: ['X-Pairing-Credential', 'X-API-Key'] }
    }
  });
}

// Rate limiting middleware
function rateLimit(req, res, next) {
  const now = Date.now();
  const clientId = req.ip || 'unknown';
  const windowStart = Math.floor(now / RATE_LIMIT_WINDOW_MS) * RATE_LIMIT_WINDOW_MS;
  const key = clientId + ':' + windowStart;

  const record = clientRequests.get(key) || { count: 0, first: now };
  clientRequests.set(key, {
    count: record.count + 1,
    first: record.first
  });

  if (record.count >= RATE_LIMIT_MAX_REQUESTS) {
    return res.status(429).json({
      error: {
        code: 'RATE_LIMITED',
        message: 'Too many requests',
        details: { limit: RATE_LIMIT_MAX_REQUESTS, windowMs: RATE_LIMIT_WINDOW_MS }
      }
    });
  }
  next();
}

// Body size limit middleware
function bodySizeLimit(req, res, next) {
  if (req.headers['content-length'] && parseInt(req.headers['content-length'], 10) > MAX_BODY_SIZE) {
    return res.status(413).json({
      error: {
        code: 'PAYLOAD_TOO_LARGE',
        message: 'Request body exceeds maximum size',
        details: { maxBytes: MAX_BODY_SIZE }
      }
    });
  }
  next();
}

// Request timeout middleware
function requestTimeout(req, res, next) {
  const timeoutId = setTimeout(() => {
    res.status(408).json({
      error: {
        code: 'REQUEST_TIMEOUT',
        message: 'Request timed out',
        details: { timeoutMs: REQUEST_TIMEOUT_MS }
      }
    });
  }, REQUEST_TIMEOUT_MS);
  req._timeoutId = timeoutId;
  req.once('close', () => clearTimeout(timeoutId));
  next();
}

// Error handling middleware
function errorHandler(err, req, res, next) {
  console.error(`Error ${err.status || 500}: ${err.message}`);
  res.status(err.status || 500).json({
    error: {
      code: err.code || 'INTERNAL_ERROR',
      message: err.message || 'Internal server error',
      details: err.details || null
    }
  });
}

// Routes
app.get('/health', (req, res) => {
  res.json({
    status: 'ok',
    timestamp: new Date().toISOString(),
    version: '1.0.0'
  });
});

app.get('/pairing-credential', (req, res) => {
  res.json({
    credential: pairingCredential
  });
});

app.post('/speech-to-text', authenticate, rateLimit, bodySizeLimit, requestTimeout, (req, res) => {
  // Model integration not implemented yet
  res.status(501).json({
    error: {
      code: 'NOT_IMPLEMENTED',
      message: 'Speech-to-text model integration is not yet implemented',
      details: { endpoint: '/speech-to-text', status: 'unavailable' }
    }
  });
});

app.post('/text-to-speech', authenticate, rateLimit, bodySizeLimit, requestTimeout, (req, res) => {
  // Model integration not implemented yet
  res.status(501).json({
    error: {
      code: 'NOT_IMPLEMENTED',
      message: 'Text-to-speech model integration is not yet implemented',
      details: { endpoint: '/text-to-speech', status: 'unavailable' }
    }
  });
});

// Catch-all for undefined routes
app.use((req, res) => {
  res.status(404).json({
    error: {
      code: 'NOT_FOUND',
      message: `Route ${req.method} ${req.originalUrl} not found`,
      details: null
    }
  });
});

// Global error handler
app.use(errorHandler);

// Start server
app.listen(PORT, HOST, () => {
  console.log(`SAATH Sarvam backend running on http://${HOST}:${PORT}`);
  console.log(`Pairing credential: ${pairingCredential}`);
  console.log(`API key configured: ${!!process.env.SARVAM_API_KEY}`);
});

// Graceful shutdown
process.on('SIGTERM', () => {
  console.log('Shutting down server...');
  process.exit(0);
});
process.on('SIGINT', () => {
  console.log('Shutting down server...');
  process.exit(0);
});
