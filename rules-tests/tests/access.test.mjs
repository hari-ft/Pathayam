import { describe, it, before, after, beforeEach } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc, updateDoc, deleteDoc, collection, getDocs } from 'firebase/firestore';
import {
  createTestEnv,
  verifiedDb,
  unverifiedDb,
  profileData,
  setupHouseholdWithMember,
} from './helpers.mjs';

const HID = 'h1';
const CODE = 'ABCD2345';

describe('unauthenticated and unverified access', () => {
  let testEnv;

  before(async () => {
    testEnv = await createTestEnv();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      await setDoc(doc(db, 'appConfig', 'version'), { latest: 2, minimum: 1, note: 'x' });
      await setDoc(doc(db, 'households', HID, 'items', 'i1'), { name: 'Rice' });
      await setDoc(doc(db, 'households', HID, 'categories', 'c1'), { name: 'Food' });
    });
  });

  it('unauthenticated user is denied everything', async () => {
    const db = testEnv.unauthenticatedContext().firestore();
    await assertFails(getDoc(doc(db, 'users', 'alice')));
    await assertFails(setDoc(doc(db, 'users', 'anon'), profileData('anon')));
    await assertFails(getDoc(doc(db, 'households', HID)));
    await assertFails(getDoc(doc(db, 'households', HID, 'members', 'alice')));
    await assertFails(getDoc(doc(db, 'households', HID, 'items', 'i1')));
    await assertFails(setDoc(doc(db, 'households', HID, 'items', 'i2'), { name: 'x' }));
    await assertFails(getDoc(doc(db, 'invites', CODE)));
    await assertFails(getDocs(collection(db, 'invites')));
    await assertFails(getDoc(doc(db, 'appConfig', 'version')));
    await assertFails(setDoc(doc(db, 'appConfig', 'version'), { latest: 9 }));
  });

  it('unverified account cannot read or write profile, households, invites or items', async () => {
    const db = unverifiedDb(testEnv, 'alice');
    await assertFails(getDoc(doc(db, 'users', 'alice')));
    await assertFails(updateDoc(doc(db, 'users', 'alice'), { name: 'New' }));
    await assertFails(deleteDoc(doc(db, 'users', 'alice')));
    await assertFails(getDoc(doc(db, 'households', HID)));
    await assertFails(updateDoc(doc(db, 'households', HID), { monthlyBudget: 100 }));
    await assertFails(getDoc(doc(db, 'households', HID, 'members', 'alice')));
    await assertFails(getDoc(doc(db, 'households', HID, 'items', 'i1')));
    await assertFails(setDoc(doc(db, 'households', HID, 'items', 'i2'), { name: 'x' }));
    await assertFails(getDoc(doc(db, 'households', HID, 'categories', 'c1')));
    await assertFails(getDoc(doc(db, 'invites', CODE)));
  });

  it('unverified new account cannot register a profile', async () => {
    const db = unverifiedDb(testEnv, 'carol');
    await assertFails(setDoc(doc(db, 'users', 'carol'), profileData('carol')));
  });

  it('unverified account can read appConfig version', async () => {
    const db = unverifiedDb(testEnv, 'carol');
    await assertSucceeds(getDoc(doc(db, 'appConfig', 'version')));
  });

  it('verified account can read appConfig version but never write it', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertSucceeds(getDoc(doc(db, 'appConfig', 'version')));
    await assertFails(setDoc(doc(db, 'appConfig', 'version'), { latest: 9 }));
    await assertFails(updateDoc(doc(db, 'appConfig', 'version'), { latest: 9 }));
    await assertFails(deleteDoc(doc(db, 'appConfig', 'version')));
    await assertFails(setDoc(doc(db, 'appConfig', 'other'), { latest: 9 }));
  });

  it('unknown top level collections are denied', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(setDoc(doc(db, 'random', 'x'), { a: 1 }));
    await assertFails(getDoc(doc(db, 'random', 'x')));
  });
});
