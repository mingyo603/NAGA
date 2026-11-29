const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const { initializeTestEnvironment, assertFails } = require('@firebase/rules-unit-testing');
const { doc, setDoc, getDoc, getDocs, collection, updateDoc } = require('firebase/firestore');
const { ref, getBytes, uploadBytes } = require('firebase/storage');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const projectId = 'demo-naga';
const childId = 'storage_test_child';
const objectPath = `child_photos/${childId}/representative`;
const png = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aX1sAAAAASUVORK5CYII=';
let env;
const users = {};
async function account(name, role, kg_id) {
  const r = await fetch('http://127.0.0.1:9099/identitytoolkit.googleapis.com/v1/accounts:signUp?key=fake-api-key', {
    method: 'POST', headers: {'Content-Type':'application/json'},
    body: JSON.stringify({email:`photo_${name}_${Date.now()}@example.com`,password:'TestPassword123!',returnSecureToken:true})
  });
  const a = await r.json(); assert.equal(r.status, 200);
  users[name] = {uid:a.localId,token:a.idToken};
  await env.withSecurityRulesDisabled(c => setDoc(doc(c.firestore(), 'users', a.localId), {role,kg_id,name}));
}
async function call(name, actor, data = {}) {
  const headers = {'Content-Type':'application/json'};
  if (actor) headers.Authorization = `Bearer ${users[actor].token}`;
  const r = await fetch(`http://127.0.0.1:5001/${projectId}/asia-northeast3/${name}`, {method:'POST',headers,body:JSON.stringify({data:{childId,...data}})});
  return {status:r.status, body:await r.json()};
}
async function ok(name, actor, data) {
  const r = await call(name,actor,data); assert.equal(r.status,200,JSON.stringify(r.body)); return r.body.result;
}
async function denied(name, actor, data, status=403) {
  const r=await call(name,actor,data); assert.equal(r.status,status,JSON.stringify(r.body));
}
before(async()=>{
  env = await initializeTestEnvironment({projectId,firestore:{host:'127.0.0.1',port:8080,rules:readFileSync(join(__dirname,'../firestore.rules'),'utf8')},storage:{host:'127.0.0.1',port:9199,rules:readFileSync(join(__dirname,'../storage.rules'),'utf8')}});
  await account('parent','PARENT','photo_kg'); await account('other','PARENT','photo_kg');
  await account('teacher','TEACHER','photo_kg'); await account('otherTeacher','TEACHER','photo_kg');
  await env.withSecurityRulesDisabled(async c=>{
    const db=c.firestore();
    await setDoc(doc(db,'kindergartens/photo_kg/classes/photo_class'),{teacher_id:users.teacher.uid,name:'Photo class'});
    await setDoc(doc(db,'children',childId),{name:'Test child',guardian_ids:[users.parent.uid],kg_id:'photo_kg',class_id:'photo_class',status:1,main_photo_id:null});
  });
});
after(async()=>{if(env) await env.cleanup();});
test('unauthenticated read denied',()=>denied('readChildPhoto',null,{},401));
test('unrelated parent cannot save',()=>denied('saveChildPhoto','other',{imageBase64:png}));
test('non-image rejected',()=>denied('saveChildPhoto','parent',{imageBase64:Buffer.from('not image').toString('base64')},400));
test('guardian can save and read image',async()=>{await ok('saveChildPhoto','parent',{imageBase64:png}); assert.equal((await ok('readChildPhoto','parent')).imageBase64,png);});
test('assigned teacher can read but cannot write',async()=>{assert.equal((await ok('readChildPhoto','teacher')).imageBase64,png); await denied('saveChildPhoto','teacher',{imageBase64:png});});
test('other teacher and parent cannot read',async()=>{await denied('readChildPhoto','otherTeacher'); await denied('readChildPhoto','other');});
test('direct client storage access denied',async()=>{const storage=env.authenticatedContext(users.parent.uid).storage(`gs://${projectId}.firebasestorage.app`); await assertFails(getBytes(ref(storage,objectPath))); await assertFails(uploadBytes(ref(storage,objectPath),Buffer.from(png,'base64')));});
test('replacement preserves one metadata document',async()=>{await ok('saveChildPhoto','parent',{imageBase64:png}); await env.withSecurityRulesDisabled(async c=>{const db=c.firestore(); const child=(await getDoc(doc(db,'children',childId))).data(); const photos=await getDocs(collection(db,'children',childId,'photos')); assert.equal(photos.size,1); assert.equal(photos.docs[0].id,child.main_photo_id); assert.equal(photos.docs[0].data().image_ref,objectPath);});});
test('teacher losing membership cannot read',async()=>{await env.withSecurityRulesDisabled(c=>updateDoc(doc(c.firestore(),'users',users.teacher.uid),{kg_id:'other_kg'})); await denied('readChildPhoto','teacher');});
test('guardian delete clears file and metadata; repeat safe',async()=>{await ok('removeStoredChildPhoto','parent'); await ok('removeStoredChildPhoto','parent'); assert.equal((await ok('readChildPhoto','parent')).imageBase64,null); await env.withSecurityRulesDisabled(async c=>{const db=c.firestore(); assert.equal((await getDoc(doc(db,'children',childId))).data().main_photo_id,null); assert.equal((await getDocs(collection(db,'children',childId,'photos'))).size,0);});});
