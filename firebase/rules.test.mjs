import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { collection, deleteDoc, doc, getDoc, getDocs, runTransaction, setDoc, updateDoc } from 'firebase/firestore';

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

// After "Take out other devices" the passwords are only for sign-ins made since.
const owner = (auth_time) => as('owner', { ...google, email: 'owner@example.com', auth_time });
const keys = 'modules/passwords';
const version = `${keys}/versions/v1`;
const withKeys = (fields) => env.withSecurityRulesDisabled(async (c) => {
  await setDoc(doc(c.firestore(), version), { data: 'x' });
  await (fields ? setDoc(doc(c.firestore(), keys), fields) : deleteDoc(doc(c.firestore(), keys)));
});

async function assertNoPasswords(db) {
  await assertFails(getDoc(doc(db, keys)));
  await assertFails(getDoc(doc(db, version)));
  await assertFails(getDocs(collection(db, `${keys}/versions`)));
  await assertFails(getDocs(collection(db, `${keys}/devices`)));
  await assertFails(setDoc(doc(db, `${keys}/versions/v2`), { data: 'y' }));
  await assertFails(deleteDoc(doc(db, version)));
  await assertFails(setDoc(doc(db, keys), { signInsAfter: 0 }));
  await assertFails(updateDoc(doc(db, keys), { signInsAfter: 0 }));
  await assertFails(deleteDoc(doc(db, keys)));
}

async function assertPasswords(db) {
  await assertSucceeds(getDoc(doc(db, keys)));
  await assertSucceeds(getDocs(collection(db, `${keys}/versions`)));
  await assertSucceeds(setDoc(doc(db, `${keys}/versions/last`), { change: 'y' }));
  await assertSucceeds(setDoc(doc(db, `${keys}/devices/d1`), { data: 'y' }));
  await assertSucceeds(deleteDoc(doc(db, `${keys}/versions/v2`)));
}

test('the owner gets to the passwords, with and without a key document', async () => {
  for (const fields of [null, { keyId: 1 }, { keyId: 1, signInsAfter: 0 }, { signInsAfter: 1000 }]) {
    await withKeys(fields);
    await assertPasswords(owner(1000));
  }
});

test('a sign-in from before the others were taken out gets nothing, and cannot undo it', async () => {
  await withKeys({ signInsAfter: 1001 });
  await assertNoPasswords(owner(1000));
  await assertPasswords(owner(1001));
  // The rest of T goes on.
  await assertSucceeds(getDocs(collection(owner(1000), 'modules/birthdays/contacts')));
  // Not in one step with something else either.
  const old = owner(1000);
  await assertFails(runTransaction(old, async (t) => { t.set(doc(old, keys), { signInsAfter: 0 }).set(doc(old, version), { data: 'z' }); }));
});

test('a login has to be under the key that the cloud has after the same write', async () => {
  const db = owner(1000);
  const v2 = doc(db, `${keys}/versions/v2`);
  await withKeys(null);
  await assertFails(setDoc(v2, { keyId: 1 }));
  await withKeys({ keyId: 2 });
  await assertSucceeds(setDoc(v2, { keyId: 2 }));
  await assertFails(setDoc(v2, { keyId: 1 }));
  await assertFails(setDoc(v2, { data: 'none' }));
  // "Take out the other devices" replaces all of it at once.
  await assertSucceeds(runTransaction(db, async (t) => { t.set(doc(db, keys), { keyId: 3 }).set(v2, { keyId: 3 }).set(doc(db, `${keys}/versions/last`), { change: 'z' }); }));
  await assertFails(runTransaction(db, async (t) => { t.set(doc(db, `${keys}/versions/last`), { change: 'late' }).set(v2, { keyId: 2 }); }));
  await assertSucceeds(deleteDoc(v2));
});

test('nobody else gets to the passwords', async () => {
  for (const fields of [null, { signInsAfter: 0 }]) {
    await withKeys(fields);
    await assertNoPasswords(env.unauthenticatedContext().firestore());
    await assertNoPasswords(as('eve', { ...google, email: 'eve@example.com', auth_time: 9999 }));
    await assertNoPasswords(as('eve', { ...google, email: 'owner@example.com', email_verified: false, auth_time: 9999 }));
  }
});
