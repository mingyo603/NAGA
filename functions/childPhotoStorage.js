const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { objectFor } = require("./childPhotoObject");
const { randomUUID, createHash } = require("node:crypto");
const sharp = require("sharp");

const MAX_BYTES = 2 * 1024 * 1024;
const OPTIONS = { region: "asia-northeast3", timeoutSeconds: 60 };
const MAX_PIXELS = 16_000_000;
const SAVE_OPTIONS = { ...OPTIONS, memory: "512MiB", concurrency: 2 };

function childIdOf(request) {
  if (!request.auth) throw new HttpsError("unauthenticated", "로그인이 필요합니다.");
  const id = request.data?.childId;
  if (typeof id !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(id)) {
    throw new HttpsError("invalid-argument", "아이 ID가 올바르지 않습니다.");
  }
  return id;
}

async function imageOf(value) {
  if (typeof value !== "string" || value.length > Math.ceil(MAX_BYTES / 3) * 4 ||
      !/^[A-Za-z0-9+/]+={0,2}$/.test(value)) {
    throw new HttpsError("invalid-argument", "사진은 2MB 이하의 JPEG 또는 PNG여야 합니다.");
  }
  const bytes = Buffer.from(value, "base64");
  if (bytes.length > MAX_BYTES || bytes.toString("base64") !== value) {
    throw new HttpsError("invalid-argument", "사진 데이터가 올바르지 않습니다.");
  }
  const jpeg = bytes.length >= 4 && bytes[0] === 255 && bytes[1] === 216 &&
    bytes[2] === 255 && bytes.at(-2) === 255 && bytes.at(-1) === 217;
  const png = bytes.length >= 24 && bytes.subarray(0, 8).equals(Buffer.from([137,80,78,71,13,10,26,10]));
  if (!jpeg && !png) throw new HttpsError("invalid-argument", "JPEG 또는 PNG 사진만 등록할 수 있습니다.");
  // 시그니처뿐 아니라 실제 픽셀을 디코딩한다. 압축된 대용량 이미지도 제한한다.
  try {
    const decoder = sharp(bytes, { failOn: "warning", limitInputPixels: MAX_PIXELS, sequentialRead: true });
    const meta = await decoder.metadata();
    if (meta.format !== (jpeg ? "jpeg" : "png") || !meta.width || !meta.height ||
        meta.width * meta.height > MAX_PIXELS || (meta.pages || 1) !== 1) {
      throw new Error("invalid image");
    }
    // 회전 정보를 픽셀에 반영하고 메타데이터를 포함하지 않는 새 이미지로 저장한다.
    const oriented = decoder.rotate();
    const cleanBytes = await (jpeg ? oriented.jpeg({ quality: 90 }) : oriented.png()).toBuffer();
    if (cleanBytes.length > MAX_BYTES) throw new Error("output too large");
    return { bytes: cleanBytes, contentType: jpeg ? "image/jpeg" : "image/png" };
  } catch (_) {
    throw new HttpsError("invalid-argument", "손상된 사진이거나 허용된 이미지 크기를 초과했습니다.");
  }
}

async function authorize(tx, db, id, uid, write) {
  const ref = db.doc(`children/${id}`);
  const [childSnap, userSnap] = await Promise.all([tx.get(ref), tx.get(db.doc(`users/${uid}`))]);
  const child = childSnap.data();
  const user = userSnap.data();
  if (!child || !user) throw new HttpsError("permission-denied", "사진 접근 권한이 없습니다.");
  if (child.photo_deletion_pending === true) {
    throw new HttpsError("aborted", "아이 정보 삭제가 진행 중입니다.");
  }
  if (user.role === "PARENT" && Array.isArray(child.guardian_ids) && child.guardian_ids.includes(uid)) {
    return { ref, child, user };
  }
  if (!write && user.role === "TEACHER" && child.status === 1 && child.kg_id && child.class_id && user.kg_id === child.kg_id) {
    const cls = await tx.get(db.doc(`kindergartens/${child.kg_id}/classes/${child.class_id}`));
    if (cls.data()?.teacher_id === uid) return { ref, child, user };
  }
  throw new HttpsError("permission-denied", "사진 접근 권한이 없습니다.");
}

async function requireSingleChild(tx, db, uid, id) {
  const children = await tx.get(db.collection("children")
    .where("guardian_ids", "array-contains", uid).limit(2));
  if (children.size !== 1 || children.docs[0].id !== id) {
    throw new HttpsError("failed-precondition", "아이 한 명 등록 정책을 확인해주세요.");
  }
}

function photoLock(ref) {
  return ref.collection("photo_internal").doc("lock");
}

function assertPhotoReady(state) {
  // 만료된 잠금이라도 완료되지 않은 저장/삭제의 기록은 지우지 않는다.
  if (state?.pending === true || state?.expires_at?.toMillis() > Date.now()) {
    throw new HttpsError("aborted", "사진 처리가 완료되지 않았습니다. 잠시 후 저장 또는 삭제를 다시 시도해주세요.");
  }
}

function sha256(bytes) {
  return createHash("sha256").update(bytes).digest("hex");
}

async function resolveChildPhoto(tx, ref, child) {
  const state = (await tx.get(photoLock(ref))).data();
  assertPhotoReady(state);
  if (!child.main_photo_id) return null;
  const photo = await tx.get(ref.collection("photos").doc(child.main_photo_id));
  if (photo.data()?.image_ref !== objectFor(ref.id).name) return null;
  return { id: ref.id, photoId: photo.id, revision: state?.revision ?? null, digest: state?.sha256 ?? null };
}

function samePhoto(before, after) {
  return !!after && before.id === after.id && before.photoId === after.photoId &&
    before.revision === after.revision && before.digest === after.digest;
}

async function downloadVerified(before, resolve) {
  if (!before) return { imageBase64: null };
  let bytes;
  try {
    [bytes] = await objectFor(before.id).download();
  } catch (e) {
    if (Number(e.code) !== 404) throw e;
    // 정상 삭제가 끝난 경우와 참조만 남은 경우를 구별한다.
    if (!await resolve()) return { imageBase64: null };
    throw new HttpsError("failed-precondition", "사진 파일을 찾을 수 없습니다. 다시 저장하거나 삭제해주세요.");
  }
  if (bytes.length > MAX_BYTES) throw new HttpsError("failed-precondition", "사진 크기가 올바르지 않습니다.");
  // 파일을 읽는 중에 권한, 대표 사진 또는 저장 상태가 바뀌었는지 확인한다.
  if (!samePhoto(before, await resolve())) {
    throw new HttpsError("aborted", "사진 정보가 변경되었습니다. 다시 시도해주세요.");
  }
  if (before.digest !== null && sha256(bytes) !== before.digest) {
    throw new HttpsError("failed-precondition", "사진 정보가 일치하지 않습니다. 다시 저장하거나 삭제해주세요.");
  }
  return { imageBase64: bytes.toString("base64") };
}

// 저장된 원생 사진을 선택하거나 기본 프로필로 되돌린다. 이미지 복제 없음.
exports.setChildPhotoProfile = onCall(OPTIONS, async request => {
  const id = childIdOf(request);
  const uid = request.auth.uid;
  const enabled = request.data?.enabled;
  if (typeof enabled !== "boolean") throw new HttpsError("invalid-argument", "프로필 사용 여부가 필요합니다.");
  const db = getFirestore();
  const file = objectFor(id);
  if (enabled) {
    // 권한 확인 후 파일 존재 여부를 확인한다.
    await db.runTransaction(tx => authorize(tx, db, id, uid, true));
    const [exists] = await file.exists();
    if (!exists) throw new HttpsError("failed-precondition", "등록된 사진이 없습니다.");
  }
  await db.runTransaction(async tx => {
    const { ref, child, user } = await authorize(tx, db, id, uid, true);
    assertPhotoReady((await tx.get(photoLock(ref))).data());
    const userRef = db.doc(`users/${uid}`);
    if (enabled) {
      await requireSingleChild(tx, db, uid, id);
      if (!child.main_photo_id) throw new HttpsError("failed-precondition", "등록된 사진이 없습니다.");
      const photo = await tx.get(ref.collection("photos").doc(child.main_photo_id));
      if (photo.data()?.image_ref !== file.name) throw new HttpsError("failed-precondition", "등록된 사진이 없습니다.");
      tx.update(userRef, { profile_img: file.name });
    } else if (user.profile_img === file.name) {
      tx.update(userRef, { profile_img: null });
    }
  });
  return { success: true };
});

// One physical object per child. A server-only lease serializes normal concurrent writes.
async function mutate(request, remove) {
  const id = childIdOf(request);
  const uid = request.auth.uid;
  const useAsProfile = request.data?.useAsProfile;
  if (!remove && useAsProfile !== undefined && typeof useAsProfile !== "boolean") {
    throw new HttpsError("invalid-argument", "프로필 사용 여부를 확인해주세요.");
  }
  const db = getFirestore();
  // 권한 없는 요청은 이미지 디코딩 전에 차단한다. 실제 쓰기 전 다시 검증한다.
  if (!remove) await db.runTransaction(tx => authorize(tx, db, id, uid, true));
  const image = remove ? null : await imageOf(request.data?.imageBase64);
  const digest = remove ? null : sha256(image.bytes);
  const lock = photoLock(db.doc(`children/${id}`));
  const owner = randomUUID();
  await db.runTransaction(async tx => {
    await authorize(tx, db, id, uid, true);
    if (!remove) await requireSingleChild(tx, db, uid, id);
    const snap = await tx.get(lock);
    if (snap.data()?.expires_at?.toMillis() > Date.now()) {
      throw new HttpsError("aborted", "사진 처리 중입니다. 잠시 후 다시 시도해주세요.");
    }
    // Storage 변경 전에 복구 필요 상태를 영속화한다. 실패 시 만료되어도 pending은 유지된다.
    tx.set(lock, { owner, pending: true, expires_at: Timestamp.fromMillis(Date.now() + 180000) });
  });
  try {
    const file = objectFor(id);
    if (remove) await file.delete({ ignoreNotFound: true });
    else await file.save(image.bytes, { resumable: false, metadata: { contentType: image.contentType, cacheControl: "private, no-store" } });
    await db.runTransaction(async tx => {
      const { ref, child, user } = await authorize(tx, db, id, uid, true);
      if (!remove) await requireSingleChild(tx, db, uid, id);
      const lockSnap = await tx.get(lock);
      if (lockSnap.data()?.owner !== owner) throw new HttpsError("aborted", "사진 처리 시간이 초과되었습니다.");
      const photos = await tx.get(ref.collection("photos"));
      const userRef = db.doc(`users/${uid}`);
      if (remove) {
        // 이전 데이터에 공동 보호자가 있는 경우도 동일 참조를 함께 해제한다.
        const otherGuardians = [...new Set(child.guardian_ids)].filter(other =>
          typeof other === "string" && other !== uid && /^[A-Za-z0-9_-]{1,128}$/.test(other));
        const otherUsers = await Promise.all(otherGuardians.map(other => tx.get(db.doc(`users/${other}`))));
        if (user.profile_img === file.name) tx.update(userRef, { profile_img: null });
        for (const other of otherUsers) {
          if (other.data()?.role === "PARENT" && other.data()?.profile_img === file.name) {
            tx.update(other.ref, { profile_img: null });
          }
        }
        for (const photo of photos.docs) tx.delete(photo.ref);
        tx.update(ref, { main_photo_id: null });
      } else {
        const photo = photos.docs.find(p => p.id === child.main_photo_id) || photos.docs[0];
        const photoRef = photo?.ref || ref.collection("photos").doc("representative");
        for (const old of photos.docs) if (old.id !== photoRef.id) tx.delete(old.ref);
        tx.set(photoRef, { image_ref: file.name, registered_at: photo?.data().registered_at || FieldValue.serverTimestamp() });
        tx.update(ref, { main_photo_id: photoRef.id });
        // 처음 등록 시 기본으로 연동하고, 교체 시 기존 선택을 유지한다.
        const linkProfile = useAsProfile === undefined
          ? (!child.main_photo_id || user.profile_img === file.name) : useAsProfile;
        if (linkProfile) tx.update(userRef, { profile_img: file.name });
        else if (user.profile_img === file.name) tx.update(userRef, { profile_img: null });
      }
      // 메타데이터와 완료 상태를 같은 Firestore 트랜잭션에서 확정한다.
      if (remove) tx.delete(lock);
      else tx.set(lock, { pending: false, revision: owner, sha256: digest });
    });
    return { success: true };
  } catch (e) {
    // 두 서비스는 원자적으로 커밋할 수 없다. 실패 시 잠금/미완료 표시를 유지한다.
    // 잠금 만료 후 보호자가 저장 또는 삭제를 재시도하면 상태를 복구할 수 있다.
    // 완료 여부가 불명확한 원격 쓰기와 경합하지 않도록 잠금을 조기 해제하지 않는다.
    if (e instanceof HttpsError) throw e;
    console.error("Child photo operation not confirmed", { code: typeof e?.code === "number" ? e.code : "unknown" });
    throw new HttpsError("unavailable", "사진 처리를 완료하지 못했습니다. 잠시 후 다시 시도해주세요.");
  }
}

exports.saveChildPhoto = onCall(SAVE_OPTIONS, request => mutate(request, false));
exports.removeStoredChildPhoto = onCall(OPTIONS, request => mutate(request, true));
exports.readChildPhoto = onCall(OPTIONS, async request => {
  const id = childIdOf(request);
  const db = getFirestore();
  const resolve = () => db.runTransaction(async tx => {
    const { ref, child } = await authorize(tx, db, id, request.auth.uid, false);
    return resolveChildPhoto(tx, ref, child);
  });
  return downloadVerified(await resolve(), resolve);
});

// 학부모 프로필 사진 조회
// - 본인, 같은 원 소속 회원: 프로필로 켜 둔 사진을 볼 수 있다. (채팅·명예의 전당)
// - 그 외: 기존 아동 사진 조회 권한(보호자·담임)을 따른다.
// 원생 사진 원본(readChildPhoto)은 계속 보호자·담임만 볼 수 있다.
exports.readParentProfilePhoto = onCall(OPTIONS, async request => {
  if (!request.auth) throw new HttpsError("unauthenticated", "로그인이 필요합니다.");
  const parentUid = request.data?.parentUid;
  if (typeof parentUid !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(parentUid)) {
    throw new HttpsError("invalid-argument", "회원 ID가 올바르지 않습니다.");
  }
  const db = getFirestore();
  const uid = request.auth.uid;
  const deny = () => new HttpsError("permission-denied", "사진 접근 권한이 없습니다.");
  const resolve = () => db.runTransaction(async tx => {
    const [targetSnap, viewerSnap] = await Promise.all([
      tx.get(db.doc(`users/${parentUid}`)),
      tx.get(db.doc(`users/${uid}`)),
    ]);
    const target = targetSnap.data();
    const viewer = viewerSnap.data();
    if (!target || !viewer) throw deny();

    const kgId = target.kg_id;
    // 같은 원 회원: 정상 회원(PARENT·TEACHER)이고 소속이 같을 때만
    const viewerIsMember = viewer.role === "PARENT" || viewer.role === "TEACHER";
    const sameKg = viewerIsMember && typeof kgId === "string" && kgId !== "" && viewer.kg_id === kgId;
    const canView = uid === parentUid || sameKg;

    const match = typeof target.profile_img === "string" &&
      /^child_photos\/([A-Za-z0-9_-]{1,128})\/representative$/.exec(target.profile_img);
    if (target.role !== "PARENT" || !match) {
      // 프로필 사진이 없으면 볼 수 있는 사람에게는 "없음"만 알려준다.
      if (!canView) throw deny();
      return null;
    }

    let ref;
    let child;
    if (canView) {
      ref = db.doc(`children/${match[1]}`);
      child = (await tx.get(ref)).data();
      if (!child) throw deny();
      if (child.photo_deletion_pending === true) {
        throw new HttpsError("aborted", "아이 정보 삭제가 진행 중입니다.");
      }
    } else {
      ({ ref, child } = await authorize(tx, db, match[1], uid, false));
    }
    if (!child.guardian_ids?.includes(parentUid)) throw deny();
    return resolveChildPhoto(tx, ref, child);
  });
  return downloadVerified(await resolve(), resolve);
});