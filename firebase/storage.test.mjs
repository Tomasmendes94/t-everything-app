import { after, before, test } from 'node:test';
import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment } from '@firebase/rules-unit-testing';
import { deleteObject, getBytes, getMetadata, listAll, ref, uploadString } from 'firebase/storage';

let env;
before(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-t',
    storage: { rules: readFileSync('storage.rules', 'utf8') },
  });
  await env.withSecurityRulesDisabled(async (c) => {
    await uploadString(ref(c.storage(), 'books/one'), 'a book');
    await uploadString(ref(c.storage(), 'other/x'), 'not a book');
  });
});
after(() => env.cleanup());

const google = { email_verified: true, firebase: { sign_in_provider: 'google.com' } };
const as = (id, claims) => env.authenticatedContext(id, claims).storage();
const owner = () => as('owner', { ...google, email: 'owner@example.com' });

async function assertNoAccess(storage, folder = 'books', name = 'one') {
  await assertFails(getMetadata(ref(storage, `${folder}/${name}`)));
  await assertFails(getBytes(ref(storage, `${folder}/${name}`)));
  await assertFails(listAll(ref(storage, folder)));
  await assertFails(uploadString(ref(storage, `${folder}/${name}`), 'changed'));
  await assertFails(uploadString(ref(storage, `${folder}/new`), 'new'));
  await assertFails(deleteObject(ref(storage, `${folder}/${name}`)));
}

test('the owner reads, adds and deletes books', async () => {
  const storage = owner();
  await assertSucceeds(getBytes(ref(storage, 'books/one')));
  await assertSucceeds(listAll(ref(storage, 'books')));
  await assertSucceeds(uploadString(ref(storage, 'books/two'), 'another book'));
  await assertSucceeds(uploadString(ref(storage, 'books/two.jpg'), 'its cover'));
  await assertSucceeds(deleteObject(ref(storage, 'books/two')));
});

test('the owner has nothing outside books', () => assertNoAccess(owner(), 'other', 'x'));

test('a signed-out caller is refused', () => assertNoAccess(env.unauthenticatedContext().storage()));

test('another Google account is refused', () => assertNoAccess(as('eve', { ...google, email: 'eve@example.com' })));

test("the owner's address without Google's word for it is refused", async () => {
  const email = 'owner@example.com';
  await assertNoAccess(as('eve', { ...google, email, email_verified: false }));
  await assertNoAccess(as('eve', { email, email_verified: true, firebase: { sign_in_provider: 'password' } }));
  await assertNoAccess(as('eve', { email, email_verified: true, firebase: { sign_in_provider: 'custom' } }));
});
