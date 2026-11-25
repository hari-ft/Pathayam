import { describe, it, before, after, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  collection,
  getDocs,
  query,
  where,
  arrayUnion,
  Bytes,
} from 'firebase/firestore';
import {
  createTestEnv,
  verifiedDb,
  profileData,
  registerProfile,
  setupHouseholdWithMember,
} from './helpers.mjs';

const HID = 'h1';
const CODE = 'ABCD2345';

describe('user profiles', () => {
  let testEnv;

  before(async () => {
    testEnv = await createTestEnv();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
  });

  it('verified user registers own profile with null photo', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertSucceeds(setDoc(doc(db, 'users', 'alice'), profileData('alice')));
    await assertSucceeds(getDoc(doc(db, 'users', 'alice')));
  });

  it('verified user registers own profile with small photo bytes', async () => {
    const db = verifiedDb(testEnv, 'alice');
    const photo = Bytes.fromUint8Array(new Uint8Array(30000));
    await assertSucceeds(setDoc(doc(db, 'users', 'alice'), profileData('alice', { photo })));
  });

  it('profile photo larger than 40000 bytes is denied', async () => {
    const db = verifiedDb(testEnv, 'alice');
    const photo = Bytes.fromUint8Array(new Uint8Array(40001));
    await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { photo })));
  });

  it('user cannot write someone else profile', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(setDoc(doc(db, 'users', 'bob'), profileData('bob')));
    await assertFails(setDoc(doc(db, 'users', 'bob'), profileData('alice')));
    await registerProfile(verifiedDb(testEnv, 'bob'), 'bob');
    await assertFails(updateDoc(doc(db, 'users', 'bob'), { name: 'Hacked' }));
  });

  it('profile email must equal the token email', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(
      setDoc(doc(db, 'users', 'alice'), profileData('alice', { email: 'other@example.com' })),
    );
    await registerProfile(db, 'alice');
    await assertFails(updateDoc(doc(db, 'users', 'alice'), { email: 'other@example.com' }));
  });

  it('mobile number format is enforced', async () => {
    const db = verifiedDb(testEnv, 'alice');
    for (const mobile of ['9876543210', '+9198765', '+91987654321012','+91 9876543210', '+91abcdefghij', '', 919876543210]) {
      await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { mobile })));
    }
    await assertSucceeds(setDoc(doc(db, 'users', 'alice'), profileData('alice', { mobile: '+19876543210' })));
  });

  it('name is required and extra fields are rejected', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { name: '' })));
    await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { isAdmin: true })));
  });

  it('new profile cannot start with household ids', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { householdIds: ['h9'] })));
  });

  it('listing users is denied', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(getDocs(collection(db, 'users')));
    await assertFails(getDocs(query(collection(db, 'users'), where('householdIds', 'array-contains', HID))));
  });

  it('member cannot read another member profile even when sharing a household', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await assertFails(getDoc(doc(verifiedDb(testEnv, 'alice'), 'users', 'bob')));
    await assertFails(getDoc(doc(verifiedDb(testEnv, 'bob'), 'users', 'alice')));
    await assertSucceeds(getDoc(doc(verifiedDb(testEnv, 'bob'), 'users', 'bob')));
  });

  it('member reads other members names from member docs', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const snap = await assertSucceeds(getDoc(doc(verifiedDb(testEnv, 'bob'), 'households', HID, 'members', 'alice')));
    assert.equal(snap.data().displayName, 'Display alice');
  });

  it('stranger cannot read a profile', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const strangerDb = verifiedDb(testEnv, 'eve');
    await assertFails(getDoc(doc(strangerDb, 'users', 'alice')));
    await registerProfile(strangerDb, 'eve');
    await assertFails(getDoc(doc(strangerDb, 'users', 'alice')));
    await assertFails(getDoc(doc(verifiedDb(testEnv, 'alice'), 'users', 'eve')));
  });

  it('user cannot add a household id without an existing member doc', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'eve');
    await registerProfile(db, 'eve');
    await assertFails(updateDoc(doc(db, 'users', 'eve'), { householdIds: arrayUnion(HID), joinHid: HID }));
    await assertFails(updateDoc(doc(db, 'users', 'eve'), { householdIds: arrayUnion(HID) }));
    await assertFails(updateDoc(doc(db, 'users', 'eve'), { householdIds: arrayUnion(HID), joinHid: 'other' }));
    await assertFails(getDoc(doc(db, 'users', 'alice')));
  });

  it('forged joinHid cannot smuggle a second household id', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await setupHouseholdWithMember(testEnv, { owner: 'carol', hid: 'h2', code: 'WXYZ6789' });
    const db = verifiedDb(testEnv, 'bob');
    await assertFails(
      updateDoc(doc(db, 'users', 'bob'), { householdIds: ['h1', 'h2', 'h3'], joinHid: 'h1' }),
    );
    await assertFails(updateDoc(doc(db, 'users', 'bob'), { householdIds: arrayUnion('h2'), joinHid: 'h2' }));
  });

  it('user can edit own name and mobile', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await assertSucceeds(updateDoc(doc(db, 'users', 'alice'), { name: 'Alice B', mobile: '+919999999999' }));
  });
});
