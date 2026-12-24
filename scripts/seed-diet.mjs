// Puts two weeks of made-up meals, weights and activity in the Firestore emulator, for tests and to look at the
// screens. Never touches the real database: "owner" is only a valid token on an emulator.
const base = 'http://127.0.0.1:8080/v1/projects/demo-t/databases/(default)/documents/modules/diet';
const value = (v) =>
  typeof v === 'string' ? { stringValue: v }
  : typeof v === 'boolean' ? { booleanValue: v }
  : Number.isInteger(v) ? { integerValue: String(v) }
  : typeof v === 'number' ? { doubleValue: v }
  : Array.isArray(v) ? { arrayValue: { values: v.map(value) } }
  : { mapValue: { fields: fields(v) } };
const fields = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, value(v)]));
async function put(path, data) {
  const mask = Object.keys(data).map((k) => `updateMask.fieldPaths=${k}`).join('&');
  const response = await fetch(`${base}${path}?${mask}`, {
    method: 'PATCH', headers: { authorization: 'Bearer owner', 'content-type': 'application/json' }, body: JSON.stringify({ fields: fields(data) }),
  });
  if (!response.ok) throw new Error(await response.text());
}

const day = (back) => {
  const d = new Date();
  d.setDate(d.getDate() - back);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
};
const breakfasts = [['Porridge with banana', 380], ['Toast with cheese', 340], ['Yogurt with granola', 310]];
const lunches = [['Lentil soup and bread', 520], ['Chicken with rice', 690], ['Tuna salad', 480], ['Pasta bolognese', 760]];
const dinners = [['Grilled hake with potatoes', 560], ['Omelette and salad', 450], ['Beef stew', 720]];
const jobs = [put('', { heightCm: 178, birthYear: 1985, male: true })];
for (let back = 21; back >= 1; back--) {
  const date = day(back);
  const meal = (slot, [name, kcal], n) => put(`/meals/${date}-seed000${n}`, { date, slot, name, kcal, added: n });
  jobs.push(meal('BREAKFAST', breakfasts[back % 3], 1), meal('LUNCH', lunches[back % 4], 2), meal('DINNER', dinners[back % 3], 3));
  if (back % 2) jobs.push(meal('SNACK', ['Apple and nuts', 210], 4));
  jobs.push(put(`/days/${date}`, { date, steps: 4000 + ((back * 1373) % 7000), ...(back % 4 ? {} : { exerciseMinutes: 35, plan: 'Run 5 km' }) }));
  if (back % 7 === 0 || back % 7 === 4) jobs.push(put(`/weights/${date}`, { date, kg: Math.round((80 + back * 0.07 + (back % 3) * 0.15) * 10) / 10 }));
}
await Promise.all(jobs);
console.log(`${jobs.length} documents written`);
