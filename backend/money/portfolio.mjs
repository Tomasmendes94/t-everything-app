// Prints what T knows about the investments at Trade Republic, for an agent on the owner's own computer:
//   node backend/money/portfolio.mjs [--since 2026-12-01]
// It only reads, with the gcloud login of ../local.mjs, so reading through ../agent can stay off. T has no prices: they are not synced.
// --since is the first day of the lines that are listed one by one; without it, the last 45 days.
import { pathToFileURL } from 'node:url';

const DUST = 1e-6;

/** Average cost, with fees. A line without money changes only the number of shares: a split, or a move of custody. */
export function portfolio(lines) {
  const all = new Map();
  const realised = {};
  // Buying first never sells what is not there yet: T has the day of a line, not the time.
  const order = (line) => (line.cents < 0 ? 0 : line.cents === 0 ? 1 : 2);
  const trades = lines.filter((line) => line.trade).sort((a, b) => a.date.localeCompare(b.date) || order(a) - order(b));
  for (const { date, cents, trade } of trades) {
    const own = all.get(trade.isin) ?? { isin: trade.isin, name: '', shares: 0, cost: 0 };
    all.set(trade.isin, own);
    own.name = trade.name || own.name;
    const shares = Number(trade.shares);
    if (shares < 0 && cents > 0) {
      const cost = own.shares > DUST ? own.cost * Math.min(1, -shares / own.shares) : 0;
      own.cost -= cost;
      const year = date.slice(0, 4);
      realised[year] = (realised[year] ?? 0) + cents - cost;
    } else {
      own.cost -= cents;
    }
    own.shares += shares;
    // A move of custody takes everything out and brings it back on the same day, so only a sale ends what it cost.
    if (Math.abs(own.shares) <= DUST) Object.assign(own, { shares: 0, cost: cents > 0 ? 0 : own.cost });
  }
  const left = [...all.values()].filter((own) => own.shares !== 0);
  return { holdings: left.sort((a, b) => b.cost - a.cost), realised };
}

/** As KnownBalance.on in the app: the known balance and every line after its day. */
export function cash(balance, lines) {
  if (balance?.cents === undefined) return null;
  const own = lines.filter((line) => line.account === 'TRADE_REPUBLIC');
  const sum = (some) => some.reduce((total, line) => total + line.cents, 0);
  const sameDay = balance.dayCents === undefined ? 0 : sum(own.filter((line) => line.date === balance.date)) - balance.dayCents;
  return balance.cents + sameDay + sum(own.filter((line) => line.date > balance.date));
}

export function report({ investments, movements, balance, since }) {
  const euro = (cents) => (cents / 100).toFixed(2);
  const { holdings, realised } = portfolio(investments);
  const money = cash(balance, [...investments, ...movements]);
  const recent = investments.filter((line) => line.date >= since).sort((a, b) => a.date.localeCompare(b.date));
  return [
    `T has Trade Republic's lines up to ${balance?.until ?? 'an unknown day'}.`,
    money === null ? 'Cash: not known.' : `Cash: EUR ${euro(money)} (balance of ${balance.date}, and the lines after it).`,
    '',
    '| Holding | ISIN | Shares | Cost EUR |',
    '|---|---|---:|---:|',
    ...holdings.map((own) => `| ${own.name} | ${own.isin} | ${own.shares.toFixed(6)} | ${euro(own.cost)} |`),
    `| Total | | | ${euro(holdings.reduce((total, own) => total + own.cost, 0))} |`,
    ...(holdings.some((own) => own.shares < 0) ? ['', 'WARNING: more was sold than bought, so purchases are missing in T.'] : []),
    '',
    `Realised per year, EUR, average cost with fees: ${Object.entries(realised).map(([year, cents]) => `${year} ${euro(cents)}`).join(', ') || 'none'}`,
    '',
    `Lines since ${since} (EUR, minus is paid):`,
    ...recent.map(({ date, cents, trade, text }) => (trade
      ? `${date} ${cents > 0 ? 'SOLD' : cents < 0 ? 'BOUGHT' : 'SHARES CHANGED'} ${trade.name || trade.isin} ${Number(trade.shares)} for ${euro(cents)}`
      : `${date} RECEIVED OR PAID ${text} ${euro(cents)}`)),
  ].join('\n');
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  const { ownerToken, project } = await import('../local.mjs');
  const { firestore } = await import('../lisbon/firestore.mjs');
  const at = process.argv.indexOf('--since');
  const since = at > 0 ? process.argv[at + 1] : new Date(Date.now() - 45 * 86_400_000).toISOString().slice(0, 10);
  if (!/^\d{4}-\d\d-\d\d$/.test(since ?? '')) throw new Error('--since needs a day, such as 2026-12-01');
  const database = firestore({ project, accessToken: ownerToken() });
  const balance = (await database.get('modules/money/balances/TRADE_REPUBLIC'))?.fields;
  const [investments, movements] = await Promise.all([
    database.since('modules/money/investments', '2000-01-01'),
    balance?.date ? database.since('modules/money/movements', balance.date) : [],
  ]);
  // The query stops at this number without saying so, and half of the lines would give a wrong portfolio.
  if (investments.length >= 2000) throw new Error('T has more investment lines than one query gives: read them in parts');
  console.log(report({ investments, movements, balance, since }));
}
