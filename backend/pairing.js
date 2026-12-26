const crypto = require('node:crypto');

const CODE_LIFETIME = 5 * 60_000;
const SESSION_LIFETIME = 60 * 60_000;

// One explicit, short-lived invitation per terminal prompt. Each redemption has
// its own revocable credential. Neither the code nor the credential is persisted.
function pairing(clock = Date.now) {
  let invite;
  const sessions = new Map();

  function revoke(token) {
    const session = sessions.get(token);
    if (!session) return;
    sessions.delete(token);
    clearTimeout(session.timer);
    session.controller.abort();
  }

  function lookup(token) {
    const session = sessions.get(token);
    if (!session) return null;
    if (clock() >= session.expires) {
      revoke(token);
      return null;
    }
    return session.controller.signal;
  }

  function issue() {
    const code = crypto.randomInt(100_000_000).toString().padStart(8, '0');
    invite = { code, expires: clock() + CODE_LIFETIME, tries: 5 };
    return code;
  }

  function redeem(code) {
    if (!invite || clock() >= invite.expires || invite.tries <= 0) return null;
    invite.tries--;
    if (typeof code !== 'string' || !/^\d{8}$/.test(code) ||
        !crypto.timingSafeEqual(Buffer.from(code), Buffer.from(invite.code))) return null;
    invite = undefined;
    // This desktop bridge serves one attached phone. Re-pair invalidates old access.
    for (const token of sessions.keys()) revoke(token);
    const token = crypto.randomBytes(32).toString('hex');
    const controller = new AbortController();
    const timer = setTimeout(() => revoke(token), SESSION_LIFETIME).unref();
    sessions.set(token, { expires: clock() + SESSION_LIFETIME, controller, timer });
    return token;
  }

  function close() {
    invite = undefined;
    for (const token of sessions.keys()) revoke(token);
  }

  return { issue, redeem, lookup, revoke, close };
}

module.exports = { pairing, SESSION_LIFETIME, CODE_LIFETIME };
