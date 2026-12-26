// The connection with the bank through Enable Banking, a licensed reader of bank accounts
// (https://enablebanking.com/docs/api/reference). It lives here and not in the app because every call is signed
// with a private key, which must never be on a phone or in the repo.
import { createPrivateKey } from 'node:crypto';
import { SignJWT } from 'jose';
import { BadRequest } from './tasks.mjs';

/** By the name that T has for the account. */
const BANKS = { CAIXA: 'Caixa Geral de Depósitos', TRADE_REPUBLIC: 'Trade Republic' };
/** The app, to hand the answer of the bank back to. Debug builds add `.debug`. */
const APP = 'io.github.tomasmendes94.everything';
const ASPSPS = '/aspsps?country=PT&psu_type=personal';

/** What the app can do something about. Everything else is a 502. */
const PROBLEMS = {
  EXPIRED_SESSION: [409, 'consent-gone'],
  REVOKED_SESSION: [409, 'consent-gone'],
  CLOSED_SESSION: [409, 'consent-gone'],
  WRONG_SESSION_STATUS: [409, 'consent-gone'],
  SESSION_DOES_NOT_EXIST: [409, 'consent-gone'],
  ACCOUNT_DOES_NOT_EXIST: [409, 'consent-gone'],
  EXPIRED_AUTHORIZATION_CODE: [410, 'code-refused'],
  WRONG_AUTHORIZATION_CODE: [410, 'code-refused'],
  ALREADY_AUTHORIZED: [410, 'code-refused'],
  ASPSP_RATE_LIMIT_EXCEEDED: [429, 'bank-limit'],
};

/** Has no words from the bank in it, so it can be logged. */
export class BankError extends Error {
  constructor(status, code, detail) {
    super(detail ? `${code} ${detail}` : code);
    this.name = 'BankError';
    this.status = status;
    this.code = code;
  }
}

/** The routes under /bank, for the settings of one Enable Banking application. */
export function enableBanking({ appId, key, redirect, base = 'https://api.enablebanking.com', fetch = globalThis.fetch, now = () => new Date() }) {
  let signingKey;
  const headersAsked = {};

  async function call(method, path, { body, headers, signal }) {
    // Read on the first use, so that a broken key stops the bank and not the AI.
    signingKey ??= createPrivateKey(key);
    const issued = Math.floor(now().getTime() / 1000);
    const jwt = await new SignJWT({})
      .setProtectedHeader({ typ: 'JWT', alg: 'RS256', kid: appId })
      .setIssuer('enablebanking.com').setAudience('api.enablebanking.com')
      .setIssuedAt(issued).setExpirationTime(issued + 3600)
      .sign(signingKey);
    const response = await fetch(base + path, {
      method,
      headers: { ...headers, authorization: `Bearer ${jwt}`, accept: headers?.accept ?? 'application/json', ...(body && { 'content-type': 'application/json' }) },
      body: body && JSON.stringify(body),
      signal,
    });
    const answer = await response.json().catch(() => null);
    if (!response.ok) {
      const error = /^[A-Z_]+$/.test(answer?.error) ? answer.error : '';
      const [status, code] = PROBLEMS[error] ?? [502, 'bank-failed'];
      throw new BankError(status, code, `${response.status} ${error}`);
    }
    if (!answer) throw new BankError(502, 'bank-failed', 'not JSON');
    return answer;
  }

  async function bank(name, signal) {
    const { aspsps } = await call('GET', ASPSPS, { signal });
    const found = aspsps?.find((it) => it.name === name);
    if (!found) throw new BankError(502, 'bank-failed', 'the bank is not listed');
    return found;
  }

  /**
   * The headers that tell the bank that the owner is there, which lifts its limit of 4 fetches a day.
   * It wants all of the ones it asks for, or none.
   */
  async function ownerHeaders(name, request, signal) {
    headersAsked[name] ??= (await bank(name, signal)).required_psu_headers ?? ['Psu-Ip-Address', 'Psu-User-Agent'];
    const headers = {};
    for (const header of headersAsked[name]) {
      const lower = header.toLowerCase();
      // Cloud Run adds the address it saw at the end; what is before it is whatever the caller claimed.
      const value = lower === 'psu-ip-address'
        ? request.headers['x-forwarded-for']?.split(',').at(-1).trim() || request.socket.remoteAddress
        : request.headers[lower.replace(/^psu-/, '')];
      if (!value) return {};
      headers[header] = value;
    }
    return headers;
  }

  const today = () => now().toLocaleDateString('sv', { timeZone: 'Europe/Lisbon' });

  return {
    async start(input, request, signal) {
      const state = text(input?.state, /^[\w.~-]{1,200}$/, 'state');
      const name = bankName(input);
      const seconds = (await bank(name, signal)).maximum_consent_validity;
      // A minute less than the longest, because the bank counts from when the request arrives there.
      const until = new Date(now().getTime() + (seconds - 60) * 1000).toISOString();
      const { url } = await call('POST', '/auth', {
        signal,
        body: { access: { valid_until: until }, aspsp: { name, country: 'PT' }, state, redirect_url: redirect, psu_type: 'personal' },
      });
      return { url };
    },

    async session(input, request, signal) {
      const code = text(input?.code, /^.{1,2000}$/, 'code');
      const answer = await call('POST', '/sessions', { signal, body: { code } });
      const accounts = (answer.accounts ?? [])
        .filter((it) => it.uid && it.currency === 'EUR' && it.cash_account_type === 'CACC')
        .map((it) => ({ uid: it.uid, name: it.product || it.details || 'Current account' }));
      return { session: answer.session_id, until: answer.access.valid_until.slice(0, 10), accounts };
    },

    async movements(input, request, signal) {
      const account = text(input?.account, /^[\w-]{1,100}$/, 'account');
      const from = text(input?.from, /^\d{4}-\d{2}-\d{2}$/, 'from');
      const headers = input.present === true ? await ownerHeaders(BANKS.CAIXA, request, signal) : {};
      const to = today();

      // All the history is only given just after permission. A date would cut it short, so none is sent.
      const query = new URLSearchParams(input.all === true ? { strategy: 'longest' } : { date_from: from });
      query.set('transaction_status', 'BOOK');
      const transactions = [];
      let more;
      do {
        if (more) query.set('continuation_key', more);
        const page = await call('GET', `/accounts/${account}/transactions?${query}`, { headers, signal });
        transactions.push(...(page.transactions ?? []));
        more = page.continuation_key; // an empty page with a key is not the end
      } while (more);

      const { balances } = await call('GET', `/accounts/${account}/balances`, { headers, signal });
      return { movements: movements(transactions), balance: balance(balances ?? [], to), to };
    },

    /** Only the balance, for a bank whose movements say nothing but a day and an amount. */
    async balance(input, request, signal) {
      const account = text(input?.account, /^[\w-]{1,100}$/, 'account');
      const headers = input.present === true ? await ownerHeaders(bankName(input), request, signal) : {};
      const { balances } = await call('GET', `/accounts/${account}/balances`, { headers, signal });
      // Trade Republic calls the money that is available "OTHR".
      return { balance: balance(balances ?? [], today(), ['OTHR']) };
    },

    async disconnect(input, request, signal) {
      const session = text(input?.session, /^[\w-]{1,100}$/, 'session');
      try {
        await call('DELETE', `/sessions/${session}`, { signal });
      } catch (e) {
        if (e.code !== 'consent-gone') throw e; // already gone is what was asked
      }
      return {};
    },
  };
}

/** Versions of T before 0.17 only know Caixa and do not say which bank. */
function bankName(input) {
  const bank = input?.bank ?? 'CAIXA';
  if (!Object.hasOwn(BANKS, bank)) throw new BadRequest('bad bank');
  return BANKS[bank];
}

function text(value, pattern, name) {
  if (typeof value !== 'string' || !pattern.test(value)) throw new BadRequest(`bad ${name}`);
  return value;
}

/** "12.3" as 1230, without floating point. */
export function cents(amount) {
  const [, minus, euros, decimals = ''] = /^(-?)(\d{1,12})(?:\.(\d*?)0*)?$/.exec(amount) ?? [];
  if (euros === undefined || decimals.length > 2) throw new BankError(502, 'bank-failed', 'an amount that is not cents');
  const value = Number(euros) * 100 + Number(decimals.padEnd(2, '0'));
  return minus && value ? -value : value;
}

function movements(transactions) {
  const booked = transactions.filter((it) => it.status === 'BOOK');
  const seen = new Map();
  for (const { entry_reference: id } of booked) seen.set(id, (seen.get(id) ?? 0) + 1);
  return booked.map((it) => {
    const sign = { CRDT: 1, DBIT: -1 }[it.credit_debit_indicator];
    const date = it.booking_date ?? it.value_date ?? it.transaction_date;
    if (!sign || !date) throw new BankError(502, 'bank-failed', 'a movement without a sign or a date');
    const other = sign < 0 ? it.creditor : it.debtor;
    const movement = {
      date,
      cents: sign * Math.abs(cents(it.transaction_amount?.amount)),
      text: words(it.remittance_information, other?.name) || it.bank_transaction_code?.description || it.note || '',
    };
    const id = it.entry_reference;
    // Numbers such as "9__15" are the place in the list, which changes from one fetch to the next.
    if (id && seen.get(id) === 1 && !/^\d+__\d+$/.test(id)) movement.id = id;
    return movement;
  });
}

/** What the payment says, and who it was with unless that is in there already. What it says comes first: it can begin with "COMPRA". */
function words(remittance, name) {
  const said = remittance?.filter(Boolean).join(' ').trim() ?? '';
  return !name || said.toLowerCase().includes(name.toLowerCase()) ? said : `${said} ${name}`.trim();
}

/** Booked balances first. The ones of the day before (OPBD, PRCD) are left out. */
function balance(balances, today, others = []) {
  const usable = balances
    .filter((it) => it.balance_amount?.currency === 'EUR')
    .map((it) => ({ type: it.balance_type, date: it.reference_date ?? today, cents: cents(it.balance_amount.amount) }));
  const available = usable.some((it) => ['ITAV', 'CLAV'].includes(it.type) && it.cents !== 0);
  for (const type of ['CLBD', 'ITBD', 'ITAV', 'CLAV', 'XPCD', ...others]) {
    // This group of banks is known to give a booked balance of zero for an account that has money.
    const found = usable.find((it) => it.type === type && !(type === 'CLBD' && it.cents === 0 && available));
    if (found) return { date: found.date, cents: found.cents };
  }
  return null;
}

/** The page where the bank sends the browser. It only hands the answer on to the app. */
export function returnPage(query) {
  const state = query.get('state') ?? '';
  const scheme = state.startsWith(`${APP}.debug~`) ? `${APP}.debug` : APP;
  const passed = new URLSearchParams(['code', 'state', 'error'].filter((name) => query.has(name)).map((name) => [name, query.get(name)]));
  const link = escape(`${scheme}://bank?${passed}`);
  return `<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="refresh" content="0;url=${link}">
<title>Back to T</title>
<style>
  body { font-family: sans-serif; text-align: center; padding: 3em 1em }
  a { display: inline-block; padding: .8em 2em; border-radius: 2em; background: #1a73e8; color: #fff; text-decoration: none }
</style>
<p>${query.has('error') ? 'The bank did not give permission.' : 'The bank is done.'}</p>
<p><a href="${link}">Back to T</a></p>
</html>
`;
}

const escape = (value) => value.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

export const returnHeaders = {
  'content-type': 'text/html; charset=utf-8',
  'cache-control': 'no-store',
  'referrer-policy': 'no-referrer',
  'content-security-policy': "default-src 'none'; style-src 'unsafe-inline'",
};
