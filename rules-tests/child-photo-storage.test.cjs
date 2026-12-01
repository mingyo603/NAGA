const { test, before, after } = require('node:test');
const assert = require('node:assert/strict');
const sharp = require('../functions/node_modules/sharp');
const { initializeTestEnvironment, assertFails } = require('@firebase/rules-unit-testing');
const { doc, setDoc, getDoc, getDocs, collection, updateDoc, Timestamp } = require('firebase/firestore');
const { ref, getBytes, uploadBytes, deleteObject } = require('firebase/storage');
const { readFileSync } = require('node:fs');
const { join } = require('node:path');
const projectId = 'demo-naga';
const childId = 'storage_test_child';
const objectPath = `child_photos/${childId}/representative`;
const png = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMwSpkGAAH4AS3k7SvZAAAAAElFTkSuQmCC';
// 재인코딩으로 파일 바이트가 달라질 수 있으므로 예상 저장 형식과 비교한다.
async function normalized(imageBase64) {
  const image = sharp(Buffer.from(imageBase64, 'base64')).rotate();
  const meta = await image.metadata();
  return (await (meta.format === 'jpeg' ? image.jpeg({ quality: 90 }) : image.png()).toBuffer()).toString('base64');
}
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
    await account('outsider','PARENT','outside_kg'); await account('unaffiliated','PARENT','');
    await account('noRole','GUEST','photo_kg');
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
test('corrupt PNG and fake JPEG signatures rejected',async()=>{
  const corruptPng='iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aX1sAAAAASUVORK5CYII=';
  const fakeJpeg=Buffer.from([255,216,255,0,0,255,217]).toString('base64');
  for(const imageBase64 of [corruptPng,fakeJpeg]){
    const result=await call('saveChildPhoto','parent',{imageBase64});
    assert.equal(result.body.error?.status,'INVALID_ARGUMENT',JSON.stringify(result.body));
  }
});
test('guardian can save and read image',async()=>{await ok('saveChildPhoto','parent',{imageBase64:png}); assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(png));});
test('assigned teacher can read but cannot write',async()=>{assert.equal((await ok('readChildPhoto','teacher')).imageBase64,await normalized(png)); await denied('saveChildPhoto','teacher',{imageBase64:png});});
test('other teacher and parent cannot read',async()=>{await denied('readChildPhoto','otherTeacher'); await denied('readChildPhoto','other');});
test('direct client storage access denied',async()=>{const storage=env.authenticatedContext(users.parent.uid).storage(`gs://${projectId}.firebasestorage.app`); await assertFails(getBytes(ref(storage,objectPath))); await assertFails(uploadBytes(ref(storage,objectPath),Buffer.from(png,'base64')));});
test('replacement preserves one metadata document',async()=>{await ok('saveChildPhoto','parent',{imageBase64:png}); await env.withSecurityRulesDisabled(async c=>{const db=c.firestore(); const child=(await getDoc(doc(db,'children',childId))).data(); const photos=await getDocs(collection(db,'children',childId,'photos')); assert.equal(photos.size,1); assert.equal(photos.docs[0].id,child.main_photo_id); assert.equal(photos.docs[0].data().image_ref,objectPath);});});
test('teacher losing membership cannot read',async()=>{await env.withSecurityRulesDisabled(c=>updateDoc(doc(c.firestore(),'users',users.teacher.uid),{kg_id:'other_kg'})); await denied('readChildPhoto','teacher');});
test('guardian delete clears file and metadata; repeat safe',async()=>{await ok('removeStoredChildPhoto','parent'); await ok('removeStoredChildPhoto','parent'); assert.equal((await ok('readChildPhoto','parent')).imageBase64,null); await env.withSecurityRulesDisabled(async c=>{const db=c.firestore(); assert.equal((await getDoc(doc(db,'children',childId))).data().main_photo_id,null); assert.equal((await getDocs(collection(db,'children',childId,'photos'))).size,0);});});

// 확정 정책: 원생 사진을 프로필로 재사용, 회원 이미지 직접 쓰기 금지.
const profileData = () => ({parentUid:users.parent.uid});
async function parentDoc(){
  let result;
  await env.withSecurityRulesDisabled(async c => {
    result = (await getDoc(doc(c.firestore(),'users',users.parent.uid))).data();
  });
  return result;
}
test('profile initially uses same child object; same kindergarten members can view profile only', async()=>{
  await env.withSecurityRulesDisabled(c=>updateDoc(doc(c.firestore(),'users',users.teacher.uid),{kg_id:'photo_kg'}));
  await ok('saveChildPhoto','parent',{imageBase64:png});
  assert.equal((await parentDoc()).profile_img,objectPath);
  const expected = await normalized(png);
  for (const viewer of ['parent','teacher','other','otherTeacher']) {
    assert.equal((await ok('readParentProfilePhoto',viewer,profileData())).imageBase64,expected,viewer);
  }
  // 다른 원·미소속은 프로필도 볼 수 없다.
  await denied('readParentProfilePhoto','outsider',profileData());
  await denied('readParentProfilePhoto','noRole',profileData());
  await denied('readParentProfilePhoto','unaffiliated',profileData());
  // 원생 사진 원본은 여전히 보호자·담임만
  await denied('readChildPhoto','other');
  await denied('readChildPhoto','otherTeacher');
});
test('profile can be disabled without deleting child image; replacement preserves choice',async()=>{
  await ok('setChildPhotoProfile','parent',{enabled:false});
    assert.equal((await ok('readParentProfilePhoto','other',profileData())).imageBase64,null);
    await denied('readParentProfilePhoto','outsider',profileData());
  assert.equal((await parentDoc()).profile_img,null);
  assert.equal((await ok('readParentProfilePhoto','parent',profileData())).imageBase64,null);
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(png));
  await ok('saveChildPhoto','parent',{imageBase64:png});
  assert.equal((await parentDoc()).profile_img,null);
  await ok('setChildPhotoProfile','parent',{enabled:true});
  assert.equal((await parentDoc()).profile_img,objectPath);
});
test('profile replacement reads updated bytes using the same reference',async()=>{
  const replacement='iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFklEQVR4nGNkSDnBwMDAxMDAwMDAAAANcgEwSMh0DwAAAABJRU5ErkJggg==';
  await ok('saveChildPhoto','parent',{imageBase64:replacement});
  assert.equal((await parentDoc()).profile_img,objectPath);
  assert.equal((await ok('readParentProfilePhoto','parent',profileData())).imageBase64,await normalized(replacement));
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(replacement));
  await ok('saveChildPhoto','parent',{imageBase64:png});
});
test('teacher cannot set profile or upload; teacher own profile has no photo',async()=>{
  await denied('setChildPhotoProfile','teacher',{enabled:true});
  await denied('setChildPhotoProfile','teacher',{enabled:false});
  await denied('saveChildPhoto','teacher',{imageBase64:png});
  assert.equal((await ok('readParentProfilePhoto','teacher',{parentUid:users.teacher.uid})).imageBase64,null);
});
test('unrelated parent cannot link another child or forge profile references',async()=>{
  await denied('setChildPhotoProfile','other',{enabled:true});
  for(const actor of ['parent','other','teacher']){
    const db=env.authenticatedContext(users[actor].uid).firestore();
    await assertFails(updateDoc(doc(db,'users',users[actor].uid),{profile_img:'https://example.com/arbitrary.jpg'}));
    await assertFails(updateDoc(doc(db,'users',users[actor].uid),{profile_img:'child_photos/another_child/representative'}));
  }
});
test('deleting child image clears linked profile and cannot reselect missing photo',async()=>{
  await ok('removeStoredChildPhoto','parent');
  assert.equal((await parentDoc()).profile_img,null);
  assert.equal((await ok('readParentProfilePhoto','parent',profileData())).imageBase64,null);
  await denied('setChildPhotoProfile','parent',{enabled:true},400);
});
test('explicit opt-out at upload leaves child image independent of profile',async()=>{
  await ok('saveChildPhoto','parent',{imageBase64:png,useAsProfile:false});
  assert.equal((await parentDoc()).profile_img,null);
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(png));
  await ok('removeStoredChildPhoto','parent');
});

// 실제 장애를 주입하지 않고, Storage만 변경된 중간 상태를 재현해 조회 차단 및 재시도를 검증한다.
const lockPath=`children/${childId}/photo_internal/lock`;
const newImage='iVBORw0KGgoAAAANSUhEUgAAAAIAAAACCAIAAAD91JpzAAAAFklEQVR4nGNkSDnBwMDAxMDAwMDAAAANcgEwSMh0DwAAAABJRU5ErkJggg==';
async function seedPending(active=false){
  await env.withSecurityRulesDisabled(c=>setDoc(doc(c.firestore(),lockPath),{
    pending:true, owner:'interrupted-operation', expires_at:Timestamp.fromMillis(Date.now()+(active?180000:-1000))
  }));
}
async function adminObject(action){
  await env.withSecurityRulesDisabled(async c=>{
    const object=ref(c.storage(`gs://${projectId}.firebasestorage.app`),objectPath);
    await action(object);
  });
}
async function expectPhotoError(name,actor,data,status){
  const result=await call(name,actor,data);
  assert.equal(result.body.error?.status,status,JSON.stringify(result.body));
}
test('valid JPEG decodes and returns normalized bytes',async()=>{
  const jpeg='/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAAUDBAQEAwUEBAQFBQUGBwwIBwcHBw8LCwkMEQ8SEhEPERETFhwXExQaFRERGCEYGh0dHx8fExciJCIeJBweHx7/2wBDAQUFBQcGBw4ICA4eFBEUHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh7/wAARCAACAAIDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwDhKKKK+1PkT//Z';
  await ok('saveChildPhoto','parent',{imageBase64:jpeg});
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(jpeg));
  await ok('removeStoredChildPhoto','parent');
});
test('stored JPEG removes EXIF GPS and applies orientation',async()=>{
  // 합성 테스트 이미지: 3x2, EXIF orientation 6 및 가상 GPS 태그 포함.
  const input = '/9j/4AAQSkZJRgABAQAAAQABAAD/4QCURXhpZgAATU0AKgAAAAgAAgESAAMAAAABAAYAAIglAAQAAAABAAAAJgAAAAAABAABAAIAAAACTgAAAAACAAUAAAADAAAAXAADAAIAAAACRQAAAAAEAAUAAAADAAAAdAAAAAAAAAAlAAAAAQAAAB4AAAABAAAAAAAAAAEAAAB/AAAAAQAAAAAAAAABAAAAAAAAAAH/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRofHh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/2wBDAQkJCQwLDBgNDRgyIRwhMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjIyMjL/wAARCAACAAMDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwDlaKKK+eP0k//Z';
  const original = await sharp(Buffer.from(input,'base64')).metadata();
  assert.equal(original.orientation,6);
  assert.ok(original.exif);
  await ok('saveChildPhoto','parent',{imageBase64:input});
  const child = (await ok('readChildPhoto','parent')).imageBase64;
  const profile = (await ok('readParentProfilePhoto','parent',profileData())).imageBase64;
  assert.equal(child,profile);
  const saved = await sharp(Buffer.from(child,'base64')).metadata();
  assert.equal(saved.format,'jpeg');
  assert.equal(saved.width,2);
  assert.equal(saved.height,3);
  assert.equal(saved.exif,undefined);
  assert.equal(saved.orientation,undefined);
  await adminObject(async object=>assert.equal(Buffer.from(await getBytes(object)).toString('base64'),child));
  await ok('removeStoredChildPhoto','parent');
});
test('uncommitted initial upload is not readable; retry commits reference',async()=>{
  await seedPending();
  await adminObject(object=>uploadBytes(object,Buffer.from(png,'base64')));
  await expectPhotoError('readChildPhoto','parent',{},'ABORTED');
  await ok('saveChildPhoto','parent',{imageBase64:png});
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(png));
  await ok('removeStoredChildPhoto','parent');
});
test('active lease blocks mutation and pending replacement remains hidden after expiry',async()=>{
  await ok('saveChildPhoto','parent',{imageBase64:png});
  await seedPending(true);
  await expectPhotoError('saveChildPhoto','parent',{imageBase64:newImage},'ABORTED');
  await expectPhotoError('removeStoredChildPhoto','parent',{},'ABORTED');
  await adminObject(object=>uploadBytes(object,Buffer.from(newImage,'base64')));
  await seedPending();
  await expectPhotoError('readChildPhoto','parent',{},'ABORTED');
  await expectPhotoError('readParentProfilePhoto','parent',profileData(),'ABORTED');
  await expectPhotoError('setChildPhotoProfile','parent',{enabled:true},'ABORTED');
  await ok('saveChildPhoto','parent',{imageBase64:newImage});
  assert.equal((await ok('readParentProfilePhoto','parent',profileData())).imageBase64,await normalized(newImage));
  await ok('removeStoredChildPhoto','parent');
});
test('interrupted deletion can be retried to clear metadata and profile',async()=>{
  await ok('saveChildPhoto','parent',{imageBase64:png});
  await seedPending();
  await adminObject(object=>deleteObject(object));
  await expectPhotoError('readChildPhoto','parent',{},'ABORTED');
  await expectPhotoError('readParentProfilePhoto','parent',profileData(),'ABORTED');
  await ok('removeStoredChildPhoto','parent');
  assert.equal((await parentDoc()).profile_img,null);
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,null);
  await env.withSecurityRulesDisabled(async c=>{
    const db=c.firestore();
    assert.equal((await getDoc(doc(db,'children',childId))).data().main_photo_id,null);
    assert.equal((await getDocs(collection(db,'children',childId,'photos'))).size,0);
    assert.equal((await getDoc(doc(db,lockPath))).exists(),false);
  });
});
test('unexpected object replacement fails digest check and can be repaired',async()=>{
  await ok('saveChildPhoto','parent',{imageBase64:png});
  await adminObject(object=>uploadBytes(object,Buffer.from(newImage,'base64')));
  await expectPhotoError('readChildPhoto','parent',{},'FAILED_PRECONDITION');
  await expectPhotoError('readParentProfilePhoto','parent',profileData(),'FAILED_PRECONDITION');
  await ok('saveChildPhoto','parent',{imageBase64:png});
  assert.equal((await ok('readChildPhoto','parent')).imageBase64,await normalized(png));
  await ok('removeStoredChildPhoto','parent');
});
test('server photo state cannot be read or changed by client',async()=>{
  await ok('saveChildPhoto','parent',{imageBase64:png});
  const db=env.authenticatedContext(users.parent.uid).firestore();
  await assertFails(getDoc(doc(db,lockPath)));
  await assertFails(setDoc(doc(db,lockPath),{pending:false}));
  await ok('removeStoredChildPhoto','parent');
});

const registration = request_id => ({name:'One child',birth_date:'2020-01-01',gender:'F',relation:'Mother',request_id});
async function childrenOf(actor){
  const {query,where}=require('firebase/firestore');
  let result;
  await env.withSecurityRulesDisabled(async c=>{
    result = await getDocs(query(collection(c.firestore(),'children'),where('guardian_ids','array-contains',users[actor].uid)));
  });
  return result;
}
test('existing child in any status blocks both registration APIs',async()=>{
  await env.withSecurityRulesDisabled(c=>setDoc(doc(c.firestore(),'kindergartens','photo_kg'),{name:'Photo kg'}));
  const legacy = {kg_id:'photo_kg',class_id:'photo_class',name:'Another child',birth_date:'2020-01-01',gender:'F',guardian_ids:[users.parent.uid],guardians:{[users.parent.uid]:{relation:'Mother',is_primary:true}}};
  for(const status of [0,1,2,3]){
    await env.withSecurityRulesDisabled(c=>updateDoc(doc(c.firestore(),'children',childId),{status}));
    const a=await call('registerChild','parent',registration('second_'+status));
    const b=await call('requestChildEnrollment','parent',legacy);
    assert.equal(a.body.error?.status,'ALREADY_EXISTS',JSON.stringify(a.body));
    assert.equal(b.body.error?.status,'ALREADY_EXISTS',JSON.stringify(b.body));
  }
  assert.equal((await childrenOf('parent')).size,1);
});
test('first registration and exact retry succeed; different request is rejected',async()=>{
  await account('oneChild','PARENT',null);
  const first=await ok('registerChild','oneChild',registration('first'));
  const retry=await ok('registerChild','oneChild',registration('first'));
  assert.equal(retry.child_id,first.child_id);
  assert.equal((await call('registerChild','oneChild',registration('second'))).body.error?.status,'ALREADY_EXISTS');
  assert.equal((await childrenOf('oneChild')).size,1);
});
test('concurrent different registration requests create only one child',async()=>{
  await account('race','PARENT',null);
  const results=await Promise.all(['first','second'].map(id=>call('registerChild','race',registration(id))));
  assert.equal(results.filter(r=>r.status===200).length,1,JSON.stringify(results));
  assert.equal(results.filter(r=>r.body.error?.status==='ALREADY_EXISTS').length,1,JSON.stringify(results));
  assert.equal((await childrenOf('race')).size,1);
});
test('legacy and new registration APIs share the same concurrent limit',async()=>{
  await account('crossRace','PARENT','photo_kg');
  await env.withSecurityRulesDisabled(c=>setDoc(doc(c.firestore(),'kindergartens','photo_kg'),{name:'Photo kg'}));
  const uid=users.crossRace.uid;
  const legacy={kg_id:'photo_kg',class_id:'photo_class',name:'Legacy child',birth_date:'2020-01-01',gender:'F',guardian_ids:[uid],guardians:{[uid]:{relation:'Mother',is_primary:true}}};
  const results=await Promise.all([call('registerChild','crossRace',registration('first')),call('requestChildEnrollment','crossRace',legacy)]);
  assert.equal(results.filter(r=>r.status===200).length,1,JSON.stringify(results));
  assert.equal(results.filter(r=>r.body.error?.status==='ALREADY_EXISTS').length,1,JSON.stringify(results));
  assert.equal((await childrenOf('crossRace')).size,1);
});
test('legacy shared guardians use one object and deletion clears both profiles',async()=>{
  await env.withSecurityRulesDisabled(c=>updateDoc(doc(c.firestore(),'children',childId),{guardian_ids:[users.parent.uid,users.other.uid]}));
  await ok('saveChildPhoto','parent',{imageBase64:png});
  await ok('setChildPhotoProfile','other',{enabled:true});
  assert.equal((await ok('readParentProfilePhoto','other',{parentUid:users.other.uid})).imageBase64,await normalized(png));
  await ok('removeStoredChildPhoto','parent');
  assert.equal((await parentDoc()).profile_img,null);
  await env.withSecurityRulesDisabled(async c=>{
    const db=c.firestore();
    assert.equal((await getDoc(doc(db,'users',users.other.uid))).data().profile_img,null);
    await updateDoc(doc(db,'children',childId),{guardian_ids:[users.parent.uid]});
  });
});
test('legacy multiple children are preserved but new photo uploads blocked',async()=>{
  await env.withSecurityRulesDisabled(c=>setDoc(doc(c.firestore(),'children','legacy_extra'),{name:'Legacy child',guardian_ids:[users.parent.uid],status:3,main_photo_id:null}));
  const result=await call('saveChildPhoto','parent',{imageBase64:png});
  assert.equal(result.body.error?.status,'FAILED_PRECONDITION',JSON.stringify(result.body));
  assert.equal((await childrenOf('parent')).size,2);
});
