import { describe, it, before, after, beforeEach } from 'node:test';
import { assertFails, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc,
  setDoc,
  updateDoc,
  deleteDoc,
  writeBatch,
  arrayUnion,
  arrayRemove,
} from 'firebase/firestore';
import {
  createTestEnv,
  verifiedDb,
  profileData,
  registerProfile,
  createHousehold,
  leaveHousehold,
  setupHouseholdWithMember,
} from './helpers.mjs';

const HID = 'h1';
const CODE = 'ABCD2345';

describe('profile protection and membership repair', () => {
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

  it('registration cannot overwrite a profile that lists households', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertFails(setDoc(doc(db, 'users', 'bob'), profileData('bob')));
  });

  it('registration cannot overwrite an existing profile without households', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await assertFails(setDoc(doc(db, 'users', 'alice'), profileData('alice', { name: 'Other' })));
  });

  it('a member cannot drop a household id while still a member', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertFails(updateDoc(doc(db, 'users', 'bob'), { householdIds: arrayRemove(HID) }));
    await assertFails(updateDoc(doc(db, 'users', 'bob'), { householdIds: [] }));
  });

  it('a profile cannot drop two household ids at once', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    await createHousehold(db, 'alice', 'h2', 'WXYZ6789');
    await assertFails(updateDoc(doc(db, 'users', 'alice'), { householdIds: [] }));
  });

  it('leave removes the household id after the member doc is gone', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertSucceeds(leaveHousehold(db, 'bob', HID));
  });

  it('leave in two steps: member doc delete then profile update', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'bob');
    await assertSucceeds(deleteDoc(doc(db, 'households', HID, 'members', 'bob')));
    await assertSucceeds(updateDoc(doc(db, 'users', 'bob'), { householdIds: arrayRemove(HID) }));
  });

  it('removed member prunes the stale household id', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await deleteDoc(doc(verifiedDb(testEnv, 'alice'), 'households', HID, 'members', 'bob'));
    const db = verifiedDb(testEnv, 'bob');
    await assertSucceeds(updateDoc(doc(db, 'users', 'bob'), { householdIds: arrayRemove(HID) }));
  });

  it('profile update after household deletion removes the id', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    const db = verifiedDb(testEnv, 'alice');
    const batch = writeBatch(db);
    batch.delete(doc(db, 'invites', CODE));
    batch.delete(doc(db, 'households', HID));
    batch.delete(doc(db, 'households', HID, 'members', 'alice'));
    await batch.commit();
    await assertSucceeds(updateDoc(doc(db, 'users', 'alice'), { householdIds: arrayRemove(HID) }));
  });

  it('existing member repairs a profile that lost the household id', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', member: 'bob', hid: HID, code: CODE });
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await updateDoc(doc(ctx.firestore(), 'users', 'bob'), { householdIds: [] });
    });
    const db = verifiedDb(testEnv, 'bob');
    await assertSucceeds(updateDoc(doc(db, 'users', 'bob'), { householdIds: arrayUnion(HID), joinHid: HID }));
  });

  it('created timestamp cannot be changed', async () => {
    const db = verifiedDb(testEnv, 'alice');
    await registerProfile(db, 'alice');
    await assertFails(updateDoc(doc(db, 'users', 'alice'), { created: new Date(0) }));
  });

  it('regenerate succeeds when the old invite doc is already missing', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await deleteDoc(doc(ctx.firestore(), 'invites', CODE));
    });
    const db = verifiedDb(testEnv, 'alice');
    const batch = writeBatch(db);
    batch.delete(doc(db, 'invites', CODE));
    batch.set(doc(db, 'invites', 'NEWC2345'), { householdId: HID });
    batch.update(doc(db, 'households', HID), { inviteCode: 'NEWC2345' });
    await assertSucceeds(batch.commit());
  });

  it('stranger still cannot delete an existing invite', async () => {
    await setupHouseholdWithMember(testEnv, { owner: 'alice', hid: HID, code: CODE });
    await assertFails(deleteDoc(doc(verifiedDb(testEnv, 'eve'), 'invites', CODE)));
  });
});
