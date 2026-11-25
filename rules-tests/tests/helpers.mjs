import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { initializeTestEnvironment } from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  setDoc,
  writeBatch,
  serverTimestamp,
  arrayUnion,
  arrayRemove,
  setLogLevel,
} from 'firebase/firestore';

setLogLevel('silent');

export const PROJECT_ID = 'demo-pathayam';

const rulesPath = fileURLToPath(new URL('../../firestore.rules', import.meta.url));

export async function createTestEnv() {
  const host = process.env.FIRESTORE_EMULATOR_HOST ?? '127.0.0.1:8080';
  const [hostName, port] = host.split(':');
  return initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules: readFileSync(rulesPath, 'utf8'),
      host: hostName,
      port: Number(port),
    },
  });
}

export function emailFor(uid) {
  return `${uid}@example.com`;
}

export function verifiedDb(testEnv, uid) {
  return testEnv
    .authenticatedContext(uid, { email: emailFor(uid), email_verified: true })
    .firestore();
}

export function unverifiedDb(testEnv, uid) {
  return testEnv
    .authenticatedContext(uid, { email: emailFor(uid), email_verified: false })
    .firestore();
}

export function profileData(uid, overrides = {}) {
  return {
    name: `Name ${uid}`,
    mobile: '+919876543210',
    email: emailFor(uid),
    photo: null,
    householdIds: [],
    created: serverTimestamp(),
    ...overrides,
  };
}

export async function registerProfile(db, uid, overrides = {}) {
  await setDoc(doc(db, 'users', uid), profileData(uid, overrides));
}

export async function createHousehold(db, uid, hid, code, name = 'Home') {
  const batch = writeBatch(db);
  batch.set(doc(db, 'households', hid), {
    name,
    ownerId: uid,
    inviteCode: code,
    monthlyBudget: 0,
    recycleBinDays: 30,
    created: serverTimestamp(),
  });
  batch.set(doc(db, 'households', hid, 'members', uid), {
    displayName: `Display ${uid}`,
    joinedAt: serverTimestamp(),
    inviteCode: code,
  });
  batch.set(doc(db, 'invites', code), { householdId: hid });
  batch.update(doc(db, 'users', uid), { householdIds: arrayUnion(hid), joinHid: hid });
  await batch.commit();
}

export async function joinHousehold(db, uid, code) {
  const invite = await getDoc(doc(db, 'invites', code));
  const hid = invite.data().householdId;
  return joinWithHid(db, uid, hid, code);
}

export async function joinWithHid(db, uid, hid, code) {
  const batch = writeBatch(db);
  batch.set(doc(db, 'households', hid, 'members', uid), {
    displayName: `Display ${uid}`,
    joinedAt: serverTimestamp(),
    inviteCode: code,
  });
  batch.update(doc(db, 'users', uid), { householdIds: arrayUnion(hid), joinHid: hid });
  await batch.commit();
  return hid;
}

export async function regenerateCode(db, hid, oldCode, newCode) {
  const batch = writeBatch(db);
  batch.delete(doc(db, 'invites', oldCode));
  batch.set(doc(db, 'invites', newCode), { householdId: hid });
  batch.update(doc(db, 'households', hid), { inviteCode: newCode });
  await batch.commit();
}

export async function leaveHousehold(db, uid, hid) {
  const batch = writeBatch(db);
  batch.delete(doc(db, 'households', hid, 'members', uid));
  batch.update(doc(db, 'users', uid), { householdIds: arrayRemove(hid) });
  await batch.commit();
}

export async function setupHouseholdWithMember(testEnv, { owner, member, hid, code }) {
  const ownerDb = verifiedDb(testEnv, owner);
  await registerProfile(ownerDb, owner);
  await createHousehold(ownerDb, owner, hid, code);
  if (member) {
    const memberDb = verifiedDb(testEnv, member);
    await registerProfile(memberDb, member);
    await joinHousehold(memberDb, member, code);
  }
}
