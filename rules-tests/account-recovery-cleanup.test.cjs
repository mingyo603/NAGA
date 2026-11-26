const { test } = require('node:test');
const assert = require('node:assert/strict');
const { isCleanupCandidate, cleanupRecoveryAccounts } = require('../functions/accountRecoveryCleanup');
const now = Date.parse('2026-01-01T00:30:00Z');
const old = '2026-01-01T00:00:00Z';
const recent = '2026-01-01T00:29:00Z';
const account = (uid, overrides = {}) => ({ uid, phoneNumber: '+821012345678', providerData: [{ providerId: 'phone' }], metadata: { creationTime: old, lastSignInTime: old }, ...overrides });
test('only inactive phone-only accounts qualify', () => {
  assert.equal(isCleanupCandidate(account('a'), now), true);
  for (const u of [account('a', {email:'a@example.com'}), account('a', {providerData:[{providerId:'phone'},{providerId:'password'}]}), account('a',{metadata:{creationTime:recent,lastSignInTime:old}}), account('a',{metadata:{creationTime:old,lastSignInTime:recent}}), account('a',{metadata:{creationTime:old,lastSignInTime:old,lastRefreshTime:recent}}), account('a',{metadata:{}}), account('a',{disabled:true}), account('a',{customClaims:{admin:true}}), account('a',{phoneNumber:null}), account('a',{providerData:[]})]) assert.equal(isCleanupCandidate(u,now),false);
});
test('checks documents and refreshed auth, paginates and isolates failures', async () => {
  const users = ['orphan','member','private','linked','recent','race','error','gone','second'].map(uid=>account(uid));
  const deleted=[]; let calls=0; const reads=new Map();
  const auth={listUsers:async (_,token)=>token?{users:[users[8]]}:{users:users.slice(0,8),pageToken:'next'},getUser:async uid=>{if(uid==='gone')throw Object.assign(new Error(),{code:'auth/user-not-found'});return account(uid,uid==='linked'?{email:'a@example.com'}:uid==='recent'?{metadata:{creationTime:old,lastSignInTime:recent}}:{});},deleteUser:async uid=>{if(uid==='error')throw new Error('network');deleted.push(uid);}};
  const db={doc:path=>path,getAll:async (...refs)=>{calls++;const uid=refs[0].split('/')[1];const count=(reads.get(uid)||0)+1;reads.set(uid,count);return [{exists:uid==='member'||(uid==='race'&&count===2)},{exists:uid==='private'}];}};
  assert.deepEqual(await cleanupRecoveryAccounts(auth,db,now),{deleted:2,failed:1});
  assert.deepEqual(deleted,['orphan','second']);assert.ok(calls>0);
});
test('document lookup error never deletes account', async()=>{
  const auth={listUsers:async()=>({users:[account('a')]}),deleteUser:async()=>assert.fail('must not delete')};
  const db={doc:x=>x,getAll:async()=>{throw new Error('unavailable');}};
  assert.deepEqual(await cleanupRecoveryAccounts(auth,db,now),{deleted:0,failed:1});
});
