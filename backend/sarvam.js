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
  return wav.readUInt32LE(4) === wav.length - 8 &&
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

async function requestSpeech(path, payload, apiKey, signal, fetchImpl) {
  const response = await fetchImpl(API + path, {
    method: 'POST',
    headers: { ...payload.headers, 'api-subscription-key': apiKey },
    body: payload.body,
    redirect: 'error',
    signal
  });
  if (!response.ok) {
    await response.body?.cancel();
    throw upstreamError(response.status);
  }

  const result = await response.json();
  if (!result?.error && path === '/speech-to-text' && typeof result?.transcript === 'string') {
    const transcript = result.transcript.trim();
    if (!transcript) throw new SpeechError(422, 'NO_SPEECH', 'No speech was recognized.');
    return { transcript };
  }
  if (!result?.error && path === '/text-to-speech' && Array.isArray(result?.audios)) {
    const audio = result.audios[0];
    if (typeof audio === 'string') {
      const bytes = Buffer.from(audio, 'base64');
      if (isWav(bytes) && bytes.toString('base64') === audio) return { audios: [audio] };
    }
  }
  throw new SpeechError(502, 'INVALID_SPEECH_RESPONSE', 'Sarvam returned an invalid speech response.');
}

module.exports = { SpeechError, transcription, synthesis, requestSpeech };
