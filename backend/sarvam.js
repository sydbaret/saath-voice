const API = 'https://api.sarvam.ai';
const LANGUAGES = new Set(['hi-IN', 'bn-IN', 'en-IN']);

class SpeechError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

function requireInput(valid, message) {
  if (!valid) throw new SpeechError(400, 'INVALID_REQUEST', message);
}

function isWav(bytes) {
  return bytes.length > 44 && bytes.toString('latin1', 0, 4) === 'RIFF' &&
    bytes.toString('latin1', 8, 12) === 'WAVE';
}

// AudioRecorder writes a 44-byte header followed by mono 16-bit PCM.
function isRecording(wav) {
  if (!isWav(wav)) return false;
  const sampleRate = wav.readUInt32LE(24);
  const dataSize = wav.length - 44;
  return sampleRate === 16_000 && wav.readUInt32LE(4) === wav.length - 8 &&
    wav.toString('latin1', 12, 16) === 'fmt ' && wav.readUInt32LE(16) === 16 &&
    wav.readUInt16LE(20) === 1 && wav.readUInt16LE(22) === 1 &&
    wav.readUInt32LE(28) === sampleRate * 2 && wav.readUInt16LE(32) === 2 &&
    wav.readUInt16LE(34) === 16 && wav.toString('latin1', 36, 40) === 'data' &&
    wav.readUInt32LE(40) === dataSize && dataSize % 2 === 0 && dataSize <= 30 * sampleRate * 2;
}

async function transcription(body, contentType) {
  let form;
  try {
    form = await new Response(body, { headers: { 'content-type': contentType } }).formData();
  } catch {
    throw new SpeechError(400, 'INVALID_REQUEST', 'Expected a multipart WAV upload.');
  }
  for (const field of ['file', 'language_code', 'model', 'mode']) {
    requireInput(form.getAll(field).length <= 1, 'Duplicate multipart field.');
  }
  const file = form.get('file');
  const language = form.get('language_code');
  requireInput(form.getAll('file').length === 1 && file instanceof Blob && file.size > 0,
    'Provide one WAV file.');
  requireInput(LANGUAGES.has(language), 'Unsupported speech language.');
  requireInput((form.get('model') ?? 'saaras:v4') === 'saaras:v4' &&
    (form.get('mode') ?? 'transcribe') === 'transcribe', 'Unsupported transcription options.');

  const wav = Buffer.from(await file.arrayBuffer());
  requireInput(isRecording(wav), 'Expected a mono PCM WAV recording of up to 30 seconds.');

  // Rebuild the request so no local headers, device filenames or extra fields leave the bridge.
  const data = new FormData();
  data.set('file', new Blob([wav], { type: 'audio/wav' }), 'speech.wav');
  data.set('language_code', language);
  data.set('model', 'saaras:v4');
  data.set('mode', 'transcribe');
  return { body: data };
}

function synthesis(input) {
  const { text, target_language_code, language_code, model = 'bulbul:v3',
    speaker = 'priya', pace = 1, output_audio_codec = 'wav' } = input ?? {};
  const language = target_language_code ?? language_code;
  requireInput(typeof text === 'string' && text.trim() && Array.from(text).length <= 2500,
    'Provide between 1 and 2500 characters of text.');
  requireInput(LANGUAGES.has(language) && (language_code == null || language_code === language),
    'Unsupported speech language.');
  requireInput(model === 'bulbul:v3' && output_audio_codec === 'wav' &&
    typeof speaker === 'string' && /^[a-z]{1,32}$/.test(speaker) &&
    Number.isFinite(pace) && pace >= 0.5 && pace <= 2, 'Unsupported synthesis options.');

  return {
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ text, language_code: language, model, speaker, pace, output_audio_codec })
  };
}

function upstreamError(status) {
  switch (status) {
    case 400: case 413: case 415: case 422:
      return new SpeechError(status, 'SPEECH_INPUT_REJECTED', 'Sarvam rejected the speech input.');
    case 401: case 403:
      return new SpeechError(403, 'SPEECH_ACCESS_DENIED', 'Check the Sarvam subscription and model access.');
    case 402:
      return new SpeechError(402, 'INSUFFICIENT_CREDITS', 'Sarvam credits are exhausted.');
    case 429:
      return new SpeechError(429, 'RATE_LIMITED', 'Sarvam is rate limiting requests.');
    case 408: case 504:
      return new SpeechError(504, 'SPEECH_TIMEOUT', 'Sarvam did not respond in time.');
    default:
      return new SpeechError(502, 'SPEECH_UNAVAILABLE', 'The Sarvam service is unavailable.');
  }
}

// Inspect RIFF chunks, including optional metadata, before returning any audio.
function validPrompt(bytes) {
  if (!isWav(bytes) || bytes.length > 8 * 1024 * 1024 || bytes.readUInt32LE(4) !== bytes.length - 8) return false;
  let rate = 0;
  let data = false;
  let offset = 12;
  while (offset + 8 <= bytes.length) {
    const type = bytes.toString('latin1', offset, offset + 4);
    const size = bytes.readUInt32LE(offset + 4);
    offset += 8;
    if (size > bytes.length - offset) return false;
    if (type === 'fmt ') {
      if (rate || size < 16 || bytes.readUInt16LE(offset) !== 1 || bytes.readUInt16LE(offset + 2) !== 1 ||
          bytes.readUInt16LE(offset + 12) !== 2 || bytes.readUInt16LE(offset + 14) !== 16) return false;
      rate = bytes.readUInt32LE(offset + 4);
      if (rate < 8000 || rate > 48000 || bytes.readUInt32LE(offset + 8) !== rate * 2) return false;
    } else if (type === 'data') {
      if (data || !rate || !size || size % 2 || size > 90 * rate * 2) return false;
      // Reject digital silence in the PCM chunk, regardless of header or metadata bytes.
      data = bytes.subarray(offset, offset + size).some(byte => byte !== 0);
      if (!data) return false;
    }
    offset += size + (size % 2);
  }
  return data && offset === bytes.length;
}

function invalidResponse() {
  return new SpeechError(502, 'INVALID_SPEECH_RESPONSE', 'Sarvam returned an invalid speech response.');
}

// JSON.parse validates syntax but silently keeps the last of repeated keys.
// Only the top-level fields are consumed. Skip quoted values and nested metadata.
function providerObject(text) {
  const result = JSON.parse(text);
  if (!result || typeof result !== 'object' || Array.isArray(result) || 'error' in result) {
    throw invalidResponse();
  }
  const keys = new Set();
  let depth = 0;
  for (let i = 0; i < text.length; i++) {
    if (text[i] === '{' || text[i] === '[') depth++;
    else if (text[i] === '}' || text[i] === ']') depth--;
    else if (text[i] === '"') {
      const start = i;
      while (text[++i] !== '"') {
        if (text[i] === '\\') i++;
      }
      if (depth !== 1) continue;
      let next = i + 1;
      while (/\s/.test(text[next])) next++;
      if (text[next] !== ':') continue;
      const key = JSON.parse(text.slice(start, i + 1));
      if (keys.has(key)) throw invalidResponse();
      keys.add(key);
    }
  }
  return result;
}

async function boundedJson(response, limit) {
  const tooLarge = new SpeechError(502, 'INVALID_SPEECH_RESPONSE', 'Speech response is too large.');
  if (Number(response.headers.get('content-length')) > limit) {
    await response.body?.cancel();
    throw tooLarge;
  }
  const chunks = [];
  let total = 0;
  for await (const bytes of response.body) {
    total += bytes.length;
    if (total > limit) throw tooLarge;
    chunks.push(bytes);
  }
  try {
    return providerObject(new TextDecoder('utf-8', { fatal: true }).decode(Buffer.concat(chunks, total)));
  } catch {
    throw invalidResponse();
  }
}

async function requestSpeech(path, payload, apiKey, signal, fetchImpl) {
  const response = await fetchImpl(API + path, {
    method: 'POST',
    headers: { ...payload.headers, 'api-subscription-key': apiKey },
    body: payload.body,
    redirect: 'error',
    signal
  });
  if (response.status !== 200) {
    await response.body?.cancel();
    if (response.ok) throw invalidResponse();
    throw upstreamError(response.status);
  }

  const result = await boundedJson(response, path === '/text-to-speech' ? 12 * 1024 * 1024 : 64 * 1024);
  if (path === '/speech-to-text' && typeof result.transcript === 'string') {
    const transcript = result.transcript.trim();
    if (!transcript) throw new SpeechError(422, 'NO_SPEECH', 'No speech was recognized.');
    return { transcript };
  }
  if (path === '/text-to-speech' && Array.isArray(result.audios) && result.audios.length === 1) {
    const audio = result.audios[0];
    if (typeof audio === 'string') {
      const bytes = Buffer.from(audio, 'base64');
      if (validPrompt(bytes) && bytes.toString('base64') === audio) return { audios: [audio] };
    }
  }
  throw invalidResponse();
}

module.exports = { SpeechError, transcription, synthesis, requestSpeech };
