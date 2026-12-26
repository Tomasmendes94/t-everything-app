// For debug builds of T and the tests on emulators: `npm run dev`. Listens on this PC only, accepts the
// unsigned tokens of the Firebase Auth emulator, and answers without an AI. With T_PROJECT and T_ACCESS_TOKEN
// (gcloud auth print-access-token) it asks the real one. The bank is always made up.
import { generateKeyPairSync } from 'node:crypto';
import { decodeJwt } from 'jose';
import { enableBanking } from './bank.mjs';
import { aiServer } from './server.mjs';
import { vertex } from './vertex.mjs';

const { T_PROJECT: project, T_ACCESS_TOKEN: token } = process.env;

const madeUp = {
  tip: { tip: 'You ate the most on days without a walk. Plan a 30-minute walk on two of them this week.' },
  foods: {
    name: 'Grilled chicken with rice',
    foods: [
      { name: 'Grilled chicken', grams: 150, kcal: 250, low: 210, high: 300 },
      { name: 'White rice', grams: 180, kcal: 234, low: 190, high: 290 },
      { name: 'Olive oil', grams: 10, kcal: 88, low: 40, high: 130 },
    ],
  },
};

/** Made-up books for the files that were sent: one per folder, or per file name up to its first number. */
function madeUpBooks(files) {
  const books = new Map();
  for (const { id, path } of [...files].sort((a, b) => a.path.localeCompare(b.path, 'en', { numeric: true }))) {
    const folders = path.split('/');
    const name = folders.pop().replace(/\.\w+$/, '');
    const title = folders.at(-1) ?? (name.split(/\d/)[0].replace(/[\s_.(-]+$/, '') || name);
    const key = folders.join('/') || title;
    if (!books.has(key)) books.set(key, { author: folders.at(-2) ?? null, title, files: [] });
    books.get(key).files.push(id);
  }
  return { books: [...books.values()] };
}

/**
 * A made-up Enable Banking, so that the whole connection can be tried on an emulator. There is no page of a
 * bank: the permission page is the return page itself, as the emulator sees this PC.
 */
async function madeUpBank(url, { body } = {}) {
  const { pathname, searchParams } = new URL(url);
  const day = (back) => new Date(Date.now() - back * 86_400_000).toISOString().slice(0, 10);
  if (pathname === '/aspsps') {
    return Response.json({ aspsps: [{ name: 'Caixa Geral de Depósitos', maximum_consent_validity: 180 * 86_400, required_psu_headers: ['Psu-Ip-Address'] },
      { name: 'Trade Republic', maximum_consent_validity: 90 * 86_400 }] });
  }
  if (pathname === '/auth') {
    const { redirect_url: redirect, state, aspsp } = JSON.parse(body);
    return Response.json({ url: `${redirect}?${new URLSearchParams({ code: aspsp.name, state })}` });
  }
  if (pathname === '/sessions') {
    if (JSON.parse(body).code === 'Trade Republic') {
      return Response.json({
        session_id: 'made-up-tr', access: { valid_until: `${day(-90)}T12:00:00Z` },
        accounts: [{ uid: 'tr', currency: 'EUR', cash_account_type: 'CACC', product: 'CHECKING_ACCOUNT' }],
      });
    }
    return Response.json({
      session_id: 'made-up-session',
      access: { valid_until: `${day(-180)}T12:00:00Z` },
      accounts: ['one', 'two'].map((uid) => ({ uid, currency: 'EUR', cash_account_type: 'CACC', product: `Made-up account ${uid}` })),
    });
  }
  const [, , account, what] = pathname.split('/');
  if (what === 'balances' && account === 'tr') {
    return Response.json({ balances: [{ balance_type: 'OTHR', reference_date: day(0), balance_amount: { currency: 'EUR', amount: '812.40' } }] });
  }
  if (what === 'balances') {
    const amount = account === 'one' ? '1432.18' : '250.00';
    return Response.json({ balances: [{ balance_type: 'CLBD', reference_date: day(0), balance_amount: { currency: 'EUR', amount } }] });
  }
  if (what !== 'transactions') return Response.json({}); // the permission was taken back
  // The second account only gets a little, so that the two add up.
  const lines = account === 'two' ? [[12, '100.00', 'CRDT', 'TRF MB WAY DE AMIGO INVENTADO']] : [
    [1, '42.75', 'DBIT', 'COMPRA 0000 CONTINENTE LOJA'], [2, '1.10', 'DBIT', 'COMPRA 0000 CAFE DA ESQUINA'],
    [2, '1.10', 'DBIT', 'COMPRA 0000 CAFE DA ESQUINA'], [4, '18.30', 'DBIT', 'COMPRA 0000 PINGO DOCE'],
    [9, '27.94', 'DBIT', 'COMPRA 0000 LIDL'], [16, '54.20', 'DBIT', 'COMPRA 0000 CONTINENTE LOJA'],
    ...[0, 30, 60].flatMap((back) => [
      [back + 5, '1850.00', 'CRDT', 'TRF ORDENADO EMPRESA INVENTADA'],
      [back + 6, '300.00', 'DBIT', 'TRF PARA TRADE REPUBLIC'],
      [back + 7, '39.99', 'DBIT', 'DD OPERADORA INVENTADA'],
    ]),
  ];
  const from = searchParams.get('date_from') ?? '';
  return Response.json({
    transactions: lines.filter(([back]) => day(back) >= from).map(([back, amount, sign, text]) => ({
      status: 'BOOK',
      booking_date: day(back),
      transaction_amount: { currency: 'EUR', amount },
      credit_debit_indicator: sign,
      remittance_information: [text],
    })),
  });
}

const { privateKey } = generateKeyPairSync('rsa', {
  modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' },
});

aiServer({
  bank: enableBanking({ appId: 'made-up', key: privateKey, redirect: 'http://10.0.2.2:8787/bank/return', fetch: madeUpBank }),
  isOwner: async (jwt) => decodeJwt(jwt).email === 'owner@example.com',
  providers: {
    vertex: project && token
      ? vertex({ project, accessToken: async () => token })
      : async ({ schema, files }) => ({
          answer: files ? madeUpBooks(files) : Object.entries(madeUp).find(([field]) => field in schema.properties)[1],
        }),
  },
}).listen(8787, '127.0.0.1', () => console.log(`http://localhost:8787, ${project && token ? 'with the real AI' : 'with made-up answers'}`));
