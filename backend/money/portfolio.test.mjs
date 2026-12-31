import assert from 'node:assert/strict';
import { test } from 'node:test';
import { cash, portfolio, report } from './portfolio.mjs';

const line = (date, cents, shares, isin = 'A') => ({ date, cents, account: 'TRADE_REPUBLIC', text: 'x', trade: { isin, name: `Fund ${isin}`, shares: String(shares) } });

test('a sale takes its part of the average cost, and what is sold out is gone', () => {
  const { holdings, realised } = portfolio([line('2026-02-01', 9000, -1), line('2026-01-01', -10000, 2), line('2026-01-02', -20000, 2), line('2025-01-01', -100, 1, 'B'), line('2025-01-01', 150, -1, 'B')]);
  assert.deepEqual(holdings, [{ isin: 'A', name: 'Fund A', shares: 3, cost: 22500 }]);
  assert.deepEqual(realised, { 2025: 50, 2026: 1500 });
});

test('a split changes the shares and not the cost', () => {
  assert.deepEqual(portfolio([line('2026-01-01', -10000, 2), line('2026-01-02', 0, 6)]).holdings[0], { isin: 'A', name: 'Fund A', shares: 8, cost: 10000 });
});

test('a move of custody, out and in again on one day, keeps the cost', () => {
  const { holdings, realised } = portfolio([line('2026-01-01', -10000, 2), line('2026-01-02', 0, -2), line('2026-01-02', 0, 2)]);
  assert.deepEqual(holdings, [{ isin: 'A', name: 'Fund A', shares: 2, cost: 10000 }]);
  assert.deepEqual(realised, {});
});

test('cash is the balance and what came after it, of this account only', () => {
  const lines = [line('2026-01-01', -100, 1), line('2026-01-02', -30, 1), line('2026-01-03', -7, 1), { ...line('2026-01-03', -1000, 1), account: 'CAIXA' }];
  assert.equal(cash({ date: '2026-01-02', cents: 500 }, lines), 493);
  assert.equal(cash({ date: '2026-01-02', cents: 500, dayCents: -20 }, lines), 483);
  assert.equal(cash({ until: '2026-01-02' }, lines), null);
});

test('the report says until when, and warns about missing purchases', () => {
  const text = report({ investments: [line('2026-01-02', 100, -1)], movements: [], balance: { until: '2026-01-05' }, since: '2026-01-01' });
  assert.match(text, /up to 2026-01-05/);
  assert.match(text, /purchases are missing/);
});
