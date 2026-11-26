import { describe, it, before, after, beforeEach } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  serverTimestamp,
  increment,
  Timestamp,
  Bytes,
} from 'firebase/firestore';
import { createTestEnv, verifiedDb, setupHouseholdWithMember } from './helpers.mjs';

const HID = 'h1';
const CODE = 'ABCD2345';
const DAY_MS = 24 * 60 * 60 * 1000;

describe('household data: items, history, comments, activity, thumbs', () => {
  let testEnv;
  let aliceDb;
  let bobDb;
  let eveDb;

  before(async () => {
    testEnv = await createTestEnv();
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    aliceDb = verifiedDb(testEnv, 'alice');
    bobDb = verifiedDb(testEnv, 'bob');
    eveDb = verifiedDb(testEnv, 'eve');
  });

  function itemRef(db, id = 'i1') {
    return doc(db, 'households', HID, 'items', id);
  }

  async function seedItem(id = 'i1', extra = {}) {
    await setDoc(itemRef(aliceDb, id), {
      name: 'Rice', quantity: 1, unit: 'kg', addedBy: 'alice', deletedAt: null, created: serverTimestamp(), ...extra,
    });
  }

  it('member creates and updates items including increment', async () => {
    await assertSucceeds(setDoc(itemRef(bobDb), { name: 'Rice', quantity: 1, unit: 'kg', deletedAt: null }));
    await assertSucceeds(updateDoc(itemRef(aliceDb), { quantity: increment(2) }));
    await assertSucceeds(getDocs(collection(bobDb, 'households', HID, 'items')));
  });

  it('member soft deletes an item by setting deletedAt', async () => {
    await seedItem();
    await assertSucceeds(updateDoc(itemRef(bobDb), { deletedAt: serverTimestamp() }));
  });

  it('member cannot hard delete an item that is not soft deleted', async () => {
    await seedItem();
    await assertFails(deleteDoc(itemRef(bobDb)));
  });

  it('member cannot hard delete an item without deletedAt field', async () => {
    await setDoc(itemRef(aliceDb, 'i3'), { name: 'Salt' });
    await assertFails(deleteDoc(itemRef(bobDb, 'i3')));
  });

  it('member can hard delete an item once deletedAt is set', async () => {
    await seedItem('i1', { deletedAt: Timestamp.now() });
    await assertSucceeds(deleteDoc(itemRef(bobDb)));
  });

  it('owner can hard delete any item', async () => {
    await seedItem();
    await assertSucceeds(deleteDoc(itemRef(aliceDb)));
  });

  it('non-member cannot touch items', async () => {
    await seedItem();
    await assertFails(getDoc(itemRef(eveDb)));
    await assertFails(updateDoc(itemRef(eveDb), { quantity: 5 }));
    await assertFails(deleteDoc(itemRef(eveDb)));
  });

  it('history is create-only with by equal to the writer', async () => {
    await seedItem();
    const historyRef = (db, id) => doc(db, 'households', HID, 'items', 'i1', 'history', id);
    await assertSucceeds(setDoc(historyRef(bobDb, 'hs1'), { by: 'bob', what: 'qty', at: serverTimestamp() }));
    await assertFails(setDoc(historyRef(bobDb, 'hs2'), { by: 'alice', what: 'qty', at: serverTimestamp() }));
    await assertFails(setDoc(historyRef(bobDb, 'hs3'), { what: 'qty' }));
    await assertFails(updateDoc(historyRef(bobDb, 'hs1'), { what: 'changed' }));
    await assertFails(deleteDoc(historyRef(bobDb, 'hs1')));
    await assertFails(updateDoc(historyRef(aliceDb, 'hs1'), { what: 'changed' }));
    await assertSucceeds(getDoc(historyRef(aliceDb, 'hs1')));
    await assertFails(getDoc(historyRef(eveDb, 'hs1')));
    await assertFails(setDoc(historyRef(eveDb, 'hs4'), { by: 'eve', what: 'qty' }));
  });

  it('owner may delete history entries for household deletion', async () => {
    await seedItem();
    const ref = doc(bobDb, 'households', HID, 'items', 'i1', 'history', 'hs1');
    await setDoc(ref, { by: 'bob', what: 'qty' });
    await assertSucceeds(deleteDoc(doc(aliceDb, 'households', HID, 'items', 'i1', 'history', 'hs1')));
  });

  it('comment author rules: create as self, edit and delete own, owner deletes any', async () => {
    await seedItem();
    const commentRef = (db, id) => doc(db, 'households', HID, 'items', 'i1', 'comments', id);
    await assertSucceeds(setDoc(commentRef(bobDb, 'c1'), { by: 'bob', text: 'Buy brown rice', at: serverTimestamp() }));
    await assertFails(setDoc(commentRef(bobDb, 'c2'), { by: 'alice', text: 'Forged' }));
    await assertFails(setDoc(commentRef(bobDb, 'c3'), { by: 'bob', text: '' }));
    await assertFails(setDoc(commentRef(bobDb, 'c4'), { by: 'bob', text: 'x'.repeat(2001) }));
    await assertSucceeds(updateDoc(commentRef(bobDb, 'c1'), { text: 'Buy red rice' }));
    await assertFails(updateDoc(commentRef(bobDb, 'c1'), { by: 'alice' }));
    await assertFails(updateDoc(commentRef(aliceDb, 'c1'), { text: 'Owner edit' }));

    await setDoc(commentRef(aliceDb, 'c5'), { by: 'alice', text: 'Owner note' });
    await assertFails(updateDoc(commentRef(bobDb, 'c5'), { text: 'Changed' }));
    await assertFails(deleteDoc(commentRef(bobDb, 'c5')));

    await assertSucceeds(deleteDoc(commentRef(bobDb, 'c1')));
    await setDoc(commentRef(bobDb, 'c6'), { by: 'bob', text: 'Another' });
    await assertSucceeds(deleteDoc(commentRef(aliceDb, 'c6')));
    await assertFails(setDoc(commentRef(eveDb, 'c7'), { by: 'eve', text: 'Stranger' }));
  });

  it('any member may delete others comments only on a soft deleted item', async () => {
    await seedItem();
    const commentRef = (db, id) => doc(db, 'households', HID, 'items', 'i1', 'comments', id);
    await setDoc(commentRef(aliceDb, 'c1'), { by: 'alice', text: 'Owner note' });
    await assertFails(deleteDoc(commentRef(bobDb, 'c1')));
    await updateDoc(itemRef(aliceDb), { deletedAt: Timestamp.now() });
    await assertSucceeds(deleteDoc(commentRef(bobDb, 'c1')));
    await setDoc(commentRef(aliceDb, 'c2'), { by: 'alice', text: 'Another' });
    await assertFails(deleteDoc(commentRef(eveDb, 'c2')));
  });

  it('activity create requires by equal to the writer and cannot be updated', async () => {
    const actRef = (db, id) => doc(db, 'households', HID, 'activity', id);
    await assertSucceeds(setDoc(actRef(bobDb, 'a1'), { by: 'bob', at: serverTimestamp(), action: 'add', target: 'i1' }));
    await assertFails(setDoc(actRef(bobDb, 'a2'), { by: 'alice', at: serverTimestamp(), action: 'add' }));
    await assertFails(updateDoc(actRef(bobDb, 'a1'), { action: 'edit' }));
    await assertFails(updateDoc(actRef(aliceDb, 'a1'), { action: 'edit' }));
    await assertFails(setDoc(actRef(eveDb, 'a3'), { by: 'eve', at: serverTimestamp() }));
  });

  it('activity delete allowed only when older than 90 days or by owner', async () => {
    const actRef = (db, id) => doc(db, 'households', HID, 'activity', id);
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore();
      await setDoc(actRef(adminDb, 'old'), { by: 'alice', at: Timestamp.fromMillis(Date.now() - 91 * DAY_MS) });
      await setDoc(actRef(adminDb, 'recent'), { by: 'bob', at: Timestamp.fromMillis(Date.now() - 89 * DAY_MS) });
      await setDoc(actRef(adminDb, 'recent2'), { by: 'bob', at: Timestamp.now() });
    });
    await assertFails(deleteDoc(actRef(bobDb, 'recent')));
    await assertFails(deleteDoc(actRef(eveDb, 'old')));
    await assertSucceeds(deleteDoc(actRef(bobDb, 'old')));
    await assertSucceeds(deleteDoc(actRef(aliceDb, 'recent2')));
  });

  it('thumb must be bytes no larger than 40000', async () => {
    const thumbRef = (db, id) => doc(db, 'households', HID, 'thumbs', id);
    await assertSucceeds(setDoc(thumbRef(bobDb, 'i1'), { data: Bytes.fromUint8Array(new Uint8Array(40000)) }));
    await assertFails(setDoc(thumbRef(bobDb, 'i2'), { data: Bytes.fromUint8Array(new Uint8Array(40001)) }));
    await assertFails(setDoc(thumbRef(bobDb, 'i3'), { data: 'base64text' }));
    await assertFails(updateDoc(thumbRef(bobDb, 'i1'), { data: Bytes.fromUint8Array(new Uint8Array(40001)) }));
    await assertSucceeds(getDoc(thumbRef(aliceDb, 'i1')));
    await assertFails(getDoc(thumbRef(eveDb, 'i1')));
    await assertFails(setDoc(thumbRef(eveDb, 'i4'), { data: Bytes.fromUint8Array(new Uint8Array(10)) }));
    await assertSucceeds(deleteDoc(thumbRef(bobDb, 'i1')));
  });

  it('bill images: members add pages up to 110000 bytes as themselves, no edits, strangers denied', async () => {
    const pageRef = (db, id) => doc(db, 'households', HID, 'billImages', id);
    const page = (by, n, size, purchaseId = 'p1') => ({ purchaseId, page: n, data: Bytes.fromUint8Array(new Uint8Array(size)), by, at: serverTimestamp() });
    await assertSucceeds(setDoc(pageRef(bobDb, 'p1_0'), page('bob', 0, 110000)));
    await assertFails(setDoc(pageRef(bobDb, 'p1_1'), page('bob', 1, 110001)));
    await assertFails(setDoc(pageRef(bobDb, 'p1_2'), page('alice', 2, 100)));
    await assertFails(setDoc(pageRef(bobDb, 'p1_9'), page('bob', 3, 100)));
    await assertFails(setDoc(pageRef(bobDb, 'p1_8'), page('bob', 8, 100)));
    await assertFails(setDoc(pageRef(bobDb, 'p1_3'), { ...page('bob', 3, 100), extra: 1 }));
    await assertFails(setDoc(pageRef(bobDb, 'p1_4'), { purchaseId: 'p1', page: 4, data: 'text', by: 'bob' }));
    await assertFails(updateDoc(pageRef(bobDb, 'p1_0'), { page: 0 }));
    await assertSucceeds(getDoc(pageRef(aliceDb, 'p1_0')));
    await assertFails(getDoc(pageRef(eveDb, 'p1_0')));
    await assertFails(setDoc(pageRef(eveDb, 'p2_0'), page('eve', 0, 100, 'p2')));
    await assertFails(deleteDoc(pageRef(eveDb, 'p1_0')));
    await assertSucceeds(deleteDoc(pageRef(aliceDb, 'p1_0')));
  });

  it('members read and write shared collections, strangers cannot', async () => {
    for (const name of ['categories', 'shops', 'templates', 'dishes', 'purchases', 'prices', 'billMatches', 'refills', 'appliances', 'loans']) {
      await assertSucceeds(setDoc(doc(bobDb, 'households', HID, name, 'x1'), { name: 'n' }));
      await assertSucceeds(getDoc(doc(aliceDb, 'households', HID, name, 'x1')));
      await assertFails(getDoc(doc(eveDb, 'households', HID, name, 'x1')));
      await assertFails(setDoc(doc(eveDb, 'households', HID, name, 'x2'), { name: 'n' }));
    }
  });

  it('unknown household subcollection is denied', async () => {
    await assertFails(setDoc(doc(aliceDb, 'households', HID, 'secrets', 'x'), { a: 1 }));
  });
});
