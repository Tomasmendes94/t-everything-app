import { z } from 'zod';
import { BadRequest } from './errors.mjs';

/**
 * What an agent can read of T's data. Only what is listed here: a new module or collection is one more entry.
 * `dated` collections have a field `date` and are read by period. `hidden` fields of the settings are never given.
 * The app's Synced.kt files say exactly how each document is written.
 */
export const catalogue = {
  diet: {
    about: 'Health: meals, weight and activity. Calories are kcal.',
    settings: 'weightDays (1 = Monday) and weightMinute (after midnight) of the weight reminder; heightCm, birthYear, male.',
    collections: {
      meals: { dated: true, about: 'Meals eaten: slot, name, and kcal or foods with grams and kcal each (low and high: range of an estimate).' },
      planned: { dated: true, about: 'Meals planned, written like meals.' },
      saved: { about: 'Meals kept to use again.' },
      weights: { dated: true, about: 'Weight in kg, one document per day.' },
      days: { dated: true, about: 'Per day: plan (planned activity), steps, exerciseMinutes, activeKcal, totalKcal.' },
      tips: { dated: true, about: 'The tip of the week.' },
    },
  },
  money: {
    about: 'Bank accounts and investments. All amounts are whole euro cents; money that leaves an account is negative.',
    settings: 'budget: limit (spending per month) and keep, in cents. rules: category per shop, by a hash of its name.',
    hidden: ['bank', 'dismissed'],
    collections: {
      movements: {
        dated: true,
        about: 'Lines of the accounts CAIXA and TRADE_REPUBLIC: cents, text of the bank, hint (category from the bank), chosen (category from the owner). '
          + 'Transfers between the two accounts are in here too and are not spending.',
      },
      investments: { dated: true, about: 'Purchases, sales, dividends: like movements, with trade (isin, name, shares).' },
      bills: { about: 'What comes back: name, cents (positive), every (MONTH, QUARTER or YEAR), anchor (one day on which it is due).' },
      balances: { about: 'Per account the last known balance: cents on date. until: the last day T has data for.' },
    },
  },
  birthdays: {
    about: 'Birthdays. Most are in Google contacts and not here: T only keeps what was set in T itself.',
    settings: 'notifyMinute (after midnight), advanceDays, defaultTemplate, countryCode.',
    collections: { contacts: { about: 'Per contact: name, birthday (if not in Google), hidden, template, scheduledMessage, wishes per year.' } },
  },
  books: {
    about: 'E-books and PDFs.',
    collections: { books: { about: 'title, author, format, size in bytes, added (milliseconds), and places: how far each device has read.' } },
  },
  alerts: {
    about: 'What send_alert sent.',
    collections: { alerts: { dated: true, about: 'title, text, priority, source, link, at (milliseconds) and seen (the owner opened it).' } },
  },
};

const day = z.iso.date();

export const readInput = z.object({
  module: z.enum(Object.keys(catalogue)),
  collection: z.string().optional().describe('From list_data. Leave out for the settings of the module.'),
  from: day.optional().describe('First day, such as 2027-01-04. Only for dated collections.'),
  to: day.optional().describe('Last day, included. Only for dated collections.'),
  limit: z.int().min(1).max(500).default(100),
  cursor: z.string().max(500).optional().describe('The next of the previous answer, for what comes after it.'),
});

export const listData = () => ({
  modules: Object.entries(catalogue).map(([module, { about, settings, collections }]) => ({
    module,
    about,
    settings,
    collections: Object.entries(collections).map(([collection, entry]) => ({ collection, dated: Boolean(entry.dated), about: entry.about })),
  })),
});

export function dataReader({ database }) {
  return async ({ module, collection, from, to, limit, cursor }) => {
    const { hidden = [], collections } = catalogue[module];
    if (collection === undefined) {
      const fields = (await database.get(`modules/${module}`))?.fields ?? {};
      return { module, settings: Object.fromEntries(Object.entries(fields).filter(([name]) => !hidden.includes(name))) };
    }
    if (!Object.hasOwn(collections, collection)) {
      throw new BadRequest(`${module} has no collection "${collection}". It has: ${Object.keys(collections).join(', ')}`);
    }
    const dated = Boolean(collections[collection].dated);
    if ((from || to) && !dated) throw new BadRequest(`${collection} is not dated: leave out from and to`);

    // One more than asked, to know whether there is more.
    const found = await database.list(`modules/${module}/${collection}`, { dated, from, to, limit: limit + 1, after: cursor && readCursor(cursor, dated) });
    const documents = found.slice(0, limit);
    const last = documents.at(-1);
    return {
      module,
      collection,
      documents: documents.map(({ id, fields }) => ({ id, ...fields })),
      ...(found.length > limit ? { next: Buffer.from(JSON.stringify({ id: last.id, date: last.fields.date })).toString('base64url') } : {}),
    };
  };
}

function readCursor(cursor, dated) {
  try {
    const { id, date } = JSON.parse(Buffer.from(cursor, 'base64url').toString('utf8'));
    if (typeof id === 'string' && !id.includes('/') && (!dated || typeof date === 'string')) return { id, date };
  } catch {
    // the same as one that is not complete
  }
  throw new BadRequest('cursor is not the next of an earlier answer');
}
