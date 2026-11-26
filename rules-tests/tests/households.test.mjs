import { describe, it, before, after, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  getDocs,
  query,
  where,
  writeBatch,
  serverTimestamp,
  arrayUnion,
  arrayRemove,
  Bytes,
} from 'firebase/firestore';
import {
  createTestEnv,
  verifiedDb,
  registerProfile,
  createHousehold,
  joinHousehold,
  joinWithHid,
  regenerateCode,
  leaveHousehold,
  setupHouseholdWithMember,
} from './helpers.mjs';

const HID = 'h1';
const CODE = 'ABCD2345';
const NEW_CODE = 'NEWC0DE9';

describe('households, invites and membership', () => {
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

  it('flow 2: owner creates household with member doc, invite and profile update in one batch', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await assertSucceeds(createHousehold(db, 'alice', HID, CODE));
    const household = await assertSucceeds(getDoc(doc(db, 'households', HID)));
    assert.equal(household.data().ownerId, 'alice');
    const profile = await getDoc(doc(db, 'users', 'alice'));
    assert.deepEqual(profile.data().householdIds, [HID]);
  });

  it('household create is denied when ownerId is someone else', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    const batch = writeBatch(db);
    batch.set(doc(db, 'households', HID), {
      name: 'Home', ownerId: 'bob', inviteCode: CODE, monthlyBudget: 0, recycleBinDays: 30, created: serverTimestamp(),
    });
    batch.set(doc(db, 'households', HID, 'members', 'alice'), {
      displayName: 'A', joinedAt: serverTimestamp(), inviteCode: CODE,
    });
    batch.set(doc(db, 'invites', CODE), { householdId: HID });
    await assertFails(batch.commit());
  });

  it('household create is denied without the invite doc', async () => {
    const db = verifiedDb(testEnv, 'alice');
    const batch = writeBatch(db);
    batch.set(doc(db, 'households', HID), {
      name: 'Home', ownerId: 'alice', inviteCode: CODE, monthlyBudget: 0, recycleBinDays: 30, created: serverTimestamp(),
    });
    batch.set(doc(db, 'households', HID, 'members', 'alice'), {
      displayName: 'A', joinedAt: serverTimestamp(), inviteCode: CODE,
    });
    await assertFails(batch.commit());
  });

  it('invite get by exact id is allowed for verified users but listing is denied', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'eve');
    const invite = await assertSucceeds(getDoc(doc(db, 'invites', CODE)));
    assert.equal(invite.data().householdId, HID);
    await assertFails(getDocs(collection(db, 'invites')));
    await assertFails(getDocs(query(collection(db, 'invites'), where('householdId', '==', HID))));
    await assertFails(getDocs(collection(verifiedDb(testEnv, 'alice'), 'invites')));
  });

  it('non-owner cannot create, update or delete invites', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const bobDb = verifiedDb(testEnv, 'bob');
    await assertFails(setDoc(doc(bobDb, 'invites', 'ZZZZ9999'), { householdId: HID }));
    await assertFails(setDoc(doc(bobDb, 'invites', CODE), { householdId: HID }));
    await assertFails(deleteDoc(doc(bobDb, 'invites', CODE)));
    const eveDb = verifiedDb(testEnv, 'eve');
    await assertFails(setDoc(doc(eveDb, 'invites', 'ZZZZ9999'), { householdId: HID }));
    await assertFails(deleteDoc(doc(eveDb, 'invites', CODE)));
  });

  it('owner cannot create a stray invite that does not match the household code', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(setDoc(doc(db, 'invites', 'ZZZZ9999'), { householdId: HID }));
  });

  it('flow 3: join with the right code succeeds', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await registerProfile(db, 'bob');
    const hid = await assertSucceeds(joinHousehold(db, 'bob', CODE));
    assert.equal(hid, HID);
    await assertSucceeds(getDoc(doc(db, 'households', HID)));
    await assertSucceeds(getDocs(collection(db, 'households', HID, 'members')));
  });

  it('join with the wrong code is denied', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await registerProfile(db, 'bob');
    await assertFails(joinWithHid(db, 'bob', HID, 'WRONG123'));
    await assertFails(
      setDoc(doc(db, 'households', HID, 'members', 'bob'), {
        displayName: 'B', joinedAt: serverTimestamp(), inviteCode: 'WRONG123',
      }),
    );
  });

  it('join with an old code after regeneration is denied', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    await regenerateCode(verifiedDb(testEnv, 'alice'), HID, CODE, NEW_CODE);
    const db = verifiedDb(testEnv, 'bob');
    await registerProfile(db, 'bob');
    const oldInvite = await getDoc(doc(db, 'invites', CODE));
    assert.equal(oldInvite.exists(), false);
    await assertFails(joinWithHid(db, 'bob', HID, CODE));
    await assertSucceeds(joinHousehold(db, 'bob', NEW_CODE));
  });

  it('third account that has not joined cannot read household, members or items', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await setDoc(doc(verifiedDb(testEnv, 'alice'), 'households', HID, 'items', 'i1'), { name: 'Rice' });
    const db = verifiedDb(testEnv, 'eve');
    await registerProfile(db, 'eve');
    await assertFails(getDoc(doc(db, 'households', HID)));
    await assertFails(getDoc(doc(db, 'households', HID, 'members', 'alice')));
    await assertFails(getDocs(collection(db, 'households', HID, 'members')));
    await assertFails(getDoc(doc(db, 'households', HID, 'items', 'i1')));
    await assertFails(getDocs(collection(db, 'households', HID, 'items')));
    await assertFails(setDoc(doc(db, 'households', HID, 'items', 'i2'), { name: 'x' }));
    await assertFails(setDoc(doc(db, 'households', HID, 'categories', 'c1'), { name: 'x' }));
  });

  it('member cannot create a member doc for someone else', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const bobDb = verifiedDb(testEnv, 'bob');
    await assertFails(
      setDoc(doc(bobDb, 'households', HID, 'members', 'eve'), {
        displayName: 'E', joinedAt: serverTimestamp(), inviteCode: CODE,
      }),
    );
    const aliceDb = verifiedDb(testEnv, 'alice');
    await assertFails(
      setDoc(doc(aliceDb, 'households', HID, 'members', 'eve'), {
        displayName: 'E', joinedAt: serverTimestamp(), inviteCode: CODE,
      }),
    );
  });

  it('member can rename only own member doc', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const bobDb = verifiedDb(testEnv, 'bob');
    await assertSucceeds(updateDoc(doc(bobDb, 'households', HID, 'members', 'bob'), { displayName: 'Bobby' }));
    await assertFails(updateDoc(doc(bobDb, 'households', HID, 'members', 'alice'), { displayName: 'X' }));
    await assertFails(updateDoc(doc(bobDb, 'households', HID, 'members', 'bob'), { inviteCode: 'X' }));
  });

  it('non-owner cannot update or delete the household', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertFails(updateDoc(doc(db, 'households', HID), { monthlyBudget: 5000 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { recycleBinDays: 10 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { billImageMonths: 3 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { name: 'Mine' }));
    await assertFails(updateDoc(doc(db, 'households', HID), { ownerId: 'bob' }));
    await assertFails(updateDoc(doc(db, 'households', HID), { inviteCode: 'BOBC0DE1' }));
    await assertFails(deleteDoc(doc(db, 'households', HID)));
  });

  it('owner can update budget, recycle bin days and name', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertSucceeds(updateDoc(doc(db, 'households', HID), { monthlyBudget: 5000 }));
    await assertSucceeds(updateDoc(doc(db, 'households', HID), { recycleBinDays: 10 }));
    await assertSucceeds(updateDoc(doc(db, 'households', HID), { name: 'Our Home' }));
    await assertFails(updateDoc(doc(db, 'households', HID), { recycleBinDays: 0 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { monthlyBudget: -1 }));
    await assertSucceeds(updateDoc(doc(db, 'households', HID), { billImageMonths: 6 }));
    await assertSucceeds(updateDoc(doc(db, 'households', HID), { billImageMonths: 0 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { billImageMonths: -1 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { billImageMonths: 121 }));
    await assertFails(updateDoc(doc(db, 'households', HID), { billImageMonths: 'six' }));
  });

  it('flow 4: owner regenerates the invite code', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertSucceeds(regenerateCode(db, HID, CODE, NEW_CODE));
    const household = await getDoc(doc(db, 'households', HID));
    assert.equal(household.data().inviteCode, NEW_CODE);
    const oldInvite = await getDoc(doc(db, 'invites', CODE));
    assert.equal(oldInvite.exists(), false);
  });

  it('non-owner cannot regenerate the invite code', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await assertFails(regenerateCode(verifiedDb(testEnv, 'bob'), HID, CODE, NEW_CODE));
  });

  it('flow 5: owner hands over ownership to an existing member', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const aliceDb = verifiedDb(testEnv, 'alice');
    await assertSucceeds(updateDoc(doc(aliceDb, 'households', HID), { ownerId: 'bob' }));
    await assertFails(updateDoc(doc(aliceDb, 'households', HID), { monthlyBudget: 1 }));
    await assertSucceeds(updateDoc(doc(verifiedDb(testEnv, 'bob'), 'households', HID), { monthlyBudget: 1 }));
  });

  it('ownerId may only be set to an existing member', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(updateDoc(doc(db, 'households', HID), { ownerId: 'eve' }));
  });

  it('flow 6: member leaves the household', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertSucceeds(leaveHousehold(db, 'bob', HID));
    const profile = await getDoc(doc(db, 'users', 'bob'));
    assert.deepEqual(profile.data().householdIds, []);
    await assertFails(getDoc(doc(db, 'households', HID)));
  });

  it('member can rejoin after leaving with the current code', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await leaveHousehold(db, 'bob', HID);
    await assertSucceeds(joinHousehold(db, 'bob', CODE));
  });

  it('flow 7: owner removes a member and the member loses access immediately', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const aliceDb = verifiedDb(testEnv, 'alice');
    await setDoc(doc(aliceDb, 'households', HID, 'items', 'i1'), { name: 'Rice' });
    const bobDb = verifiedDb(testEnv, 'bob');
    await assertSucceeds(getDoc(doc(bobDb, 'households', HID, 'items', 'i1')));
    await assertSucceeds(deleteDoc(doc(aliceDb, 'households', HID, 'members', 'bob')));
    await assertFails(getDoc(doc(bobDb, 'households', HID)));
    await assertFails(getDocs(collection(bobDb, 'households', HID, 'members')));
    await assertFails(getDoc(doc(bobDb, 'households', HID, 'items', 'i1')));
    await assertFails(setDoc(doc(bobDb, 'households', HID, 'items', 'i2'), { name: 'x' }));
    await assertSucceeds(updateDoc(doc(bobDb, 'users', 'bob'), { householdIds: [] }));
    await assertFails(updateDoc(doc(bobDb, 'users', 'bob'), { householdIds: arrayUnion(HID), joinHid: HID }));
  });

  it('member who left cannot read member profiles of that household any more', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const bobDb = verifiedDb(testEnv, 'bob');
    await leaveHousehold(bobDb, 'bob', HID);
    await assertFails(getDoc(doc(bobDb, 'users', 'alice')));
    await assertFails(getDoc(doc(verifiedDb(testEnv, 'alice'), 'users', 'bob')));
  });

  it('removed member cannot read member profiles of the household any more', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const aliceDb = verifiedDb(testEnv, 'alice');
    await deleteDoc(doc(aliceDb, 'households', HID, 'members', 'bob'));
    await assertFails(getDoc(doc(verifiedDb(testEnv, 'bob'), 'users', 'alice')));
    await assertFails(getDoc(doc(aliceDb, 'users', 'bob')));
  });

  it('owner cannot leave without handing over ownership', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(deleteDoc(doc(db, 'households', HID, 'members', 'alice')));
    await assertFails(leaveHousehold(db, 'alice', HID));
  });

  it('owner cannot leave by handing over to a non-member in the same batch', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    const batch = writeBatch(db);
    batch.update(doc(db, 'households', HID), { ownerId: 'eve' });
    batch.delete(doc(db, 'households', HID, 'members', 'alice'));
    await assertFails(batch.commit());
  });

  it('owner leaves with handover, own member doc delete and activity entry in one batch', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    const batch = writeBatch(db);
    batch.update(doc(db, 'households', HID), { ownerId: 'bob' });
    batch.delete(doc(db, 'households', HID, 'members', 'alice'));
    batch.set(doc(db, 'households', HID, 'activity', 'a-leave'), {
      by: 'alice', at: serverTimestamp(), action: 'leave', target: 'alice',
    });
    batch.update(doc(db, 'users', 'alice'), { householdIds: arrayRemove(HID) });
    await assertSucceeds(batch.commit());
    await assertFails(getDoc(doc(db, 'households', HID)));
    const household = await getDoc(doc(verifiedDb(testEnv, 'bob'), 'households', HID));
    assert.equal(household.data().ownerId, 'bob');
  });

  it('owner removes another member but cannot use the remove path on own member doc', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await assertFails(deleteDoc(doc(db, 'households', HID, 'members', 'alice')));
    await assertSucceeds(deleteDoc(doc(db, 'households', HID, 'members', 'bob')));
  });

  it('flow 8 in two steps: data batch then final batch with invite, household and own member doc', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await createHousehold(db, 'alice', HID, CODE);
    await setDoc(doc(db, 'households', HID, 'items', 'i1'), { name: 'Rice', deletedAt: null });
    await setDoc(doc(db, 'households', HID, 'shops', 's1'), { name: 'Shop' });

    const dataBatch = writeBatch(db);
    dataBatch.delete(doc(db, 'households', HID, 'items', 'i1'));
    dataBatch.delete(doc(db, 'households', HID, 'shops', 's1'));
    await assertSucceeds(dataBatch.commit());

    const finalBatch = writeBatch(db);
    finalBatch.delete(doc(db, 'invites', CODE));
    finalBatch.delete(doc(db, 'households', HID));
    finalBatch.delete(doc(db, 'households', HID, 'members', 'alice'));
    finalBatch.update(doc(db, 'users', 'alice'), { householdIds: arrayRemove(HID) });
    await assertSucceeds(finalBatch.commit());
  });

  it('non-owner cannot remove another member', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const carolDb = verifiedDb(testEnv, 'carol');
    await registerProfile(carolDb, 'carol');
    await joinHousehold(carolDb, 'carol', CODE);
    await assertFails(deleteDoc(doc(verifiedDb(testEnv, 'bob'), 'households', HID, 'members', 'carol')));
    await assertFails(deleteDoc(doc(verifiedDb(testEnv, 'bob'), 'households', HID, 'members', 'alice')));
  });

  it('flow 8: owner as last member deletes the household and all its data', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await createHousehold(db, 'alice', HID, CODE);
    await setDoc(doc(db, 'households', HID, 'items', 'i1'), { name: 'Rice', deletedAt: null });
    await setDoc(doc(db, 'households', HID, 'items', 'i1', 'history', 'hs1'), { by: 'alice', what: 'created' });
    await setDoc(doc(db, 'households', HID, 'items', 'i1', 'comments', 'cm1'), { by: 'alice', text: 'hi' });
    await setDoc(doc(db, 'households', HID, 'categories', 'c1'), { name: 'Food' });
    await setDoc(doc(db, 'households', HID, 'activity', 'a1'), { by: 'alice', at: serverTimestamp() });
    await setDoc(doc(db, 'households', HID, 'thumbs', 'i1'), { data: Bytes.fromUint8Array(new Uint8Array(10)) });

    const batch = writeBatch(db);
    batch.delete(doc(db, 'households', HID, 'items', 'i1', 'history', 'hs1'));
    batch.delete(doc(db, 'households', HID, 'items', 'i1', 'comments', 'cm1'));
    batch.delete(doc(db, 'households', HID, 'items', 'i1'));
    batch.delete(doc(db, 'households', HID, 'categories', 'c1'));
    batch.delete(doc(db, 'households', HID, 'activity', 'a1'));
    batch.delete(doc(db, 'households', HID, 'thumbs', 'i1'));
    batch.delete(doc(db, 'invites', CODE));
    batch.delete(doc(db, 'households', HID, 'members', 'alice'));
    batch.delete(doc(db, 'households', HID));
    batch.update(doc(db, 'users', 'alice'), { householdIds: [] });
    await assertSucceeds(batch.commit());

    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const adminDb = ctx.firestore();
      assert.equal((await getDoc(doc(adminDb, 'households', HID))).exists(), false);
      assert.equal((await getDoc(doc(adminDb, 'invites', CODE))).exists(), false);
    });
  });

  it('non-owner cannot delete the household or its invite', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    const batch = writeBatch(db);
    batch.delete(doc(db, 'invites', CODE));
    batch.delete(doc(db, 'households', HID));
    await assertFails(batch.commit());
  });
});
