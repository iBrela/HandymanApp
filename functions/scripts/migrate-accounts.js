/**
 * Moves logins from plain-text passwords in the Realtime Database to Firebase Auth.
 *
 * For every User, Handyman and admin record with a stored password it:
 *   1. creates (or finds) the Firebase Auth login and gives it that password,
 *   2. links the login to the record (accounts/{uid} and authUid, or admin/{uid}),
 *   3. deletes the stored password.
 * It then adds memberAuthUids to existing chats, which the new Firestore rules need.
 *
 * Dry run by default: prints what would happen and changes nothing.
 *   node scripts/migrate-accounts.js --project <id>
 *   node scripts/migrate-accounts.js --project <id> --apply
 *
 * Needs admin credentials, e.g. `gcloud auth application-default login`.
 * Safe to run again: finished records are skipped. Records that need a person to
 * decide are listed and left alone, including their stored password.
 */
const {parseArgs} = require("node:util");
const admin = require("firebase-admin");

const {values: args} = parseArgs({
  options: {
    "project": {type: "string"},
    "database-url": {type: "string"},
    "apply": {type: "boolean", default: false},
  },
});
if (!args.project) {
  console.error("Usage: node scripts/migrate-accounts.js --project <id> [--apply]");
  process.exit(1);
}

admin.initializeApp({
  projectId: args.project,
  databaseURL: args["database-url"] ||
    `https://${args.project}-default-rtdb.firebaseio.com`,
});
const db = admin.database();
const auth = admin.auth();

const TABLES = [
  {table: "admin"},
  {table: "User", link: "customerId"},
  {table: "Handyman", link: "handymanId"},
];
const E164 = /^\+[1-9]\d{6,14}$/;

const orNull = (promise) => promise.catch((error) => {
  if (error.code === "auth/user-not-found") return null;
  throw error;
});

/** Groups records by email and separates the ones that can't be matched safely. */
function plan(data) {
  const byEmail = new Map();
  const manual = [];
  for (const {table, link} of TABLES) {
    for (const [id, record] of Object.entries(data[table] || {})) {
      if (!record || typeof record !== "object" || (table === "admin" && id === "test")) continue;
      if (record.password === undefined) {
        const done = table === "admin" ? data.uids.has(id) : Boolean(record.authUid);
        if (!done) manual.push([`${table}/${id}`, "no stored password and no linked login"]);
        continue;
      }
      const item = {path: `${table}/${id}`, table, link, id, record};
      const email = String(record.email || "").trim().toLowerCase();
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
        manual.push([item.path, "missing or invalid email"]);
      } else if (typeof record.password !== "string" || record.password.length < 6) {
        manual.push([item.path, "password shorter than Firebase Auth's minimum of 6"]);
      } else {
        byEmail.set(email, [...(byEmail.get(email) || []), item]);
      }
    }
  }

  const ready = [];
  for (const [email, items] of byEmail) {
    // An admin login is never shared with an app account that merely has the same email.
    const admins = items.filter((i) => i.table === "admin");
    const group = admins.length ? admins : items;
    if (admins.length) {
      items.filter((i) => i.table !== "admin")
          .forEach((i) => manual.push([i.path, "same email as an admin"]));
    }
    const tables = new Set(group.map((i) => i.table));
    if (tables.size !== group.length) {
      group.forEach((i) => manual.push([i.path, `several ${i.table} records share this email`]));
    } else if (new Set(group.map((i) => i.record.password)).size > 1) {
      // Emails were never verified, so differing passwords may mean different people.
      group.forEach((i) => manual.push([i.path, "customer and handyman passwords differ"]));
    } else {
      ready.push({email, items: group});
    }
  }
  return {ready, manual};
}

/** The login to use, preferring one with this email, then the sign-up phone login. */
async function findLogin(email, items) {
  const phones = [...new Set(items.map((i) => i.record.phoneNumber).filter((p) => E164.test(p)))];
  const byEmail = await orNull(auth.getUserByEmail(email));
  if (byEmail) {
    if (byEmail.phoneNumber && !phones.includes(byEmail.phoneNumber)) {
      return {problem: "a login with this email has a different phone number"};
    }
    return {user: byEmail};
  }
  for (const phone of phones) {
    const byPhone = await orNull(auth.getUserByPhoneNumber(phone));
    if (byPhone && !byPhone.email) return {user: byPhone};
  }
  return {user: null};
}

async function migrate({email, items}) {
  const {user, problem} = await findLogin(email, items);
  if (problem) return problem;

  if (user) {
    // Never reset the password of a login that is already in use. Otherwise a second
    // run could hand it to a record that only happens to have the same email.
    const [links, adminRecord] = await Promise.all([
      db.ref(`accounts/${user.uid}`).get(),
      db.ref(`admin/${user.uid}`).get(),
    ]);
    const isOwnRecord = items.some((i) => i.table === "admin" && i.id === user.uid);
    if (links.exists() || (adminRecord.exists() && !isOwnRecord)) {
      return "a login that is already linked uses this email or phone";
    }
  }
  if (!args.apply) return null;

  // The stored password is what the app checked until now. Setting it also locks out
  // anyone who registered this email in Firebase Auth without owning the account.
  const password = items[0].record.password;
  const login = user ?
    await auth.updateUser(user.uid, {email, password}) :
    await auth.createUser({email, password});
  if (user) await auth.revokeRefreshTokens(user.uid);

  const updates = {};
  for (const {table, link, id, record, path} of items) {
    if (table === "admin") {
      const {password: _removed, ...profile} = record;
      if (id !== login.uid) updates[path] = null;
      updates[`admin/${login.uid}`] = profile;
    } else {
      updates[`accounts/${login.uid}/${link}`] = id;
      updates[`${path}/authUid`] = login.uid;
      updates[`${path}/password`] = null;
    }
  }
  await db.ref().update(updates);
  return null;
}

async function migrateChats() {
  const [users, handymen, chats] = await Promise.all([
    db.ref("User").get(), db.ref("Handyman").get(),
    admin.firestore().collection("chats").get(),
  ]);
  const uidOf = (id) => users.child(`${id}/authUid`).val() || handymen.child(`${id}/authUid`).val();
  let updated = 0;
  let skipped = 0;
  for (const chat of chats.docs) {
    if (chat.get("memberAuthUids")) continue;
    const ids = (chat.get("memberInfos") || []).map((m) => m && m.uid).filter(Boolean);
    const uids = ids.map(uidOf);
    if (uids.length !== 2 || uids.some((uid) => !uid)) {
      skipped++;
      continue;
    }
    if (args.apply) await chat.ref.update({memberAuthUids: uids});
    updated++;
  }
  return {updated, skipped};
}

async function allUids() {
  const uids = new Set();
  let pageToken;
  do {
    const page = await auth.listUsers(1000, pageToken);
    page.users.forEach((u) => uids.add(u.uid));
    pageToken = page.pageToken;
  } while (pageToken);
  return uids;
}

async function main() {
  const data = {uids: await allUids()};
  for (const {table} of TABLES) data[table] = (await db.ref(table).get()).val();

  const {ready, manual} = plan(data);
  let migrated = 0;
  for (const group of ready) {
    let problem;
    try {
      problem = await migrate(group);
    } catch (error) {
      problem = `failed: ${error.code || error.message}`;
    }
    if (problem) group.items.forEach((i) => manual.push([i.path, problem]));
    else migrated += group.items.length;
  }
  const chats = await migrateChats();

  const verb = args.apply ? "Migrated" : "Would migrate";
  console.log(`${verb} ${migrated} record(s).`);
  if (args.apply) {
    console.log(`Updated ${chats.updated} chat(s); ${chats.skipped} have a member without a login.`);
  } else {
    console.log("Chats are linked after accounts, so they are only counted with --apply.");
  }
  if (manual.length) {
    console.log(`\n${manual.length} record(s) need a decision and were left as they are:`);
    manual.forEach(([path, reason]) => console.log(`  ${path}: ${reason}`));
  }
  if (!args.apply) console.log("\nDry run: nothing was changed. Add --apply to write.");
}

main().then(() => process.exit(0), (error) => {
  console.error(error);
  process.exit(1);
});
