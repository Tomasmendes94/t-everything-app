import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, doc, getDoc, getDocs, setDoc } from 'firebase/firestore';

let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-t',
    firestore: { rules: readFileSync('firestore.rules', 'utf8') },
  });
  await env.withSecurityRulesDisabled((c) => setDoc(doc(c.firestore(), 'modules/birthdays/contacts/g-1'), { name: 'Ana' }));
});
after(() => env.cleanup());

const google = { email_verified: true, firebase: { sign_in_provider: 'google.com' } };
const as = (id, claims) => env.authenticatedContext(id, claims).firestore();

async function assertNoAccess(db) {
  await assertFails(getDoc(doc(db, 'modules/birthdays')));
  await assertFails(getDoc(doc(db, 'modules/birthdays/contacts/g-1')));
  await assertFails(getDocs(collection(db, 'modules/birthdays/contacts')));
  await assertFails(setDoc(doc(db, 'modules/birthdays/contacts/g-1'), { name: 'Eve' }));
  await assertFails(setDoc(doc(db, 'modules/birthdays/contacts/new'), { name: 'Eve' }));
  await assertFails(deleteDoc(doc(db, 'modules/birthdays/contacts/g-1')));
}

test('the owner reads and writes', async () => {
  const db = as('owner', { ...google, email: 'owner@example.com' });
  await assertSucceeds(getDocs(collection(db, 'modules/birthdays/contacts')));
  await assertSucceeds(setDoc(doc(db, 'modules/birthdays'), { advanceDays: 3 }));
  await assertSucceeds(setDoc(doc(db, 'modules/birthdays/contacts/g-2'), { name: 'Rui' }));
});

test('the owner has nothing outside modules', async () => {
  const db = as('owner', { ...google, email: 'owner@example.com' });
  await assertFails(setDoc(doc(db, 'other/x'), { a: 1 }));
});

test('a signed-out caller is refused', () => assertNoAccess(env.unauthenticatedContext().firestore()));

test('another Google account is refused', () => assertNoAccess(as('eve', { ...google, email: 'eve@example.com' })));

test("the owner's address without Google's word for it is refused", async () => {
  const email = 'owner@example.com';
  await assertNoAccess(as('eve', { ...google, email, email_verified: false }));
  await assertNoAccess(as('eve', { email, email_verified: true, firebase: { sign_in_provider: 'password' } }));
  await assertNoAccess(as('eve', { email, email_verified: true, firebase: { sign_in_provider: 'custom' } }));
});
