const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
const { getStorage } = require("firebase-admin/storage");
const { randomUUID } = require("node:crypto");

const MAX_BYTES = 2 * 1024 * 1024;
const OPTIONS = { region: "asia-northeast3", timeoutSeconds: 60 };

function childIdOf(request) {
  if (!request.auth) throw new HttpsError("unauthenticated", "로그인이 필요합니다.");
  const id = request.data?.childId;
  if (typeof id !== "string" || !/^[A-Za-z0-9_-]{1,128}$/.test(id)) {
    throw new HttpsError("invalid-argument", "아이 ID가 올바르지 않습니다.");
  }
  return id;
}

function imageOf(value) {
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
  return { bytes, contentType: jpeg ? "image/jpeg" : "image/png" };
}

function objectFor(id) {
  const project = process.env.GCLOUD_PROJECT || process.env.GOOGLE_CLOUD_PROJECT;
  const bucket = process.env.FUNCTIONS_EMULATOR === "true"
    ? `${project || "demo-naga"}.firebasestorage.app`
    : "naga-e328c.firebasestorage.app";
  return getStorage().bucket(bucket).file(`child_photos/${id}/representative`);
}

async function authorize(tx, db, id, uid, write) {
  const ref = db.doc(`children/${id}`);
  const [childSnap, userSnap] = await Promise.all([tx.get(ref), tx.get(db.doc(`users/${uid}`))]);
  const child = childSnap.data();
  const user = userSnap.data();
  if (!child || !user) throw new HttpsError("permission-denied", "사진 접근 권한이 없습니다.");
  if (user.role === "PARENT" && Array.isArray(child.guardian_ids) && child.guardian_ids.includes(uid)) {
    return { ref, child };
  }
  if (!write && user.role === "TEACHER" && child.status === 1 && child.kg_id && child.class_id && user.kg_id === child.kg_id) {
    const cls = await tx.get(db.doc(`kindergartens/${child.kg_id}/classes/${child.class_id}`));
    if (cls.data()?.teacher_id === uid) return { ref, child };
  }
  throw new HttpsError("permission-denied", "사진 접근 권한이 없습니다.");
}

// One physical object per child. A server-only lease serializes normal concurrent writes.
async function mutate(request, remove) {
  const id = childIdOf(request);
  const uid = request.auth.uid;
  const image = remove ? null : imageOf(request.data?.imageBase64);
  const db = getFirestore();
  const lock = db.doc(`children/${id}/photo_internal/lock`);
  const owner = randomUUID();
  await db.runTransaction(async tx => {
    await authorize(tx, db, id, uid, true);
    const snap = await tx.get(lock);
    if (snap.data()?.expires_at?.toMillis() > Date.now()) {
      throw new HttpsError("aborted", "사진 처리 중입니다. 잠시 후 다시 시도해주세요.");
    }
    tx.set(lock, { owner, expires_at: Timestamp.fromMillis(Date.now() + 180000) });
  });
  try {
    const file = objectFor(id);
    if (remove) await file.delete({ ignoreNotFound: true });
    else await file.save(image.bytes, { resumable: false, metadata: { contentType: image.contentType, cacheControl: "private, no-store" } });
    await db.runTransaction(async tx => {
      const { ref, child } = await authorize(tx, db, id, uid, true);
      const lockSnap = await tx.get(lock);
      if (lockSnap.data()?.owner !== owner) throw new HttpsError("aborted", "사진 처리 시간이 초과되었습니다.");
      const photos = await tx.get(ref.collection("photos"));
      if (remove) {
        for (const photo of photos.docs) tx.delete(photo.ref);
        tx.update(ref, { main_photo_id: null });
      } else {
        const photo = photos.docs.find(p => p.id === child.main_photo_id) || photos.docs[0];
        const photoRef = photo?.ref || ref.collection("photos").doc("representative");
        for (const old of photos.docs) if (old.id !== photoRef.id) tx.delete(old.ref);
        tx.set(photoRef, { image_ref: file.name, registered_at: photo?.data().registered_at || FieldValue.serverTimestamp() });
        tx.update(ref, { main_photo_id: photoRef.id });
      }
      tx.delete(lock);
    });
    return { success: true };
  } finally {
    await db.runTransaction(async tx => {
      const snap = await tx.get(lock);
      if (snap.data()?.owner === owner) tx.delete(lock);
    });
  }
}

exports.saveChildPhoto = onCall(OPTIONS, request => mutate(request, false));
exports.removeStoredChildPhoto = onCall(OPTIONS, request => mutate(request, true));
exports.readChildPhoto = onCall(OPTIONS, async request => {
  const id = childIdOf(request);
  const db = getFirestore();
  await db.runTransaction(tx => authorize(tx, db, id, request.auth.uid, false));
  try {
    const [bytes] = await objectFor(id).download();
    if (bytes.length > MAX_BYTES) throw new HttpsError("failed-precondition", "사진 크기가 올바르지 않습니다.");
    // Recheck after the file read, including teacher membership changes.
    await db.runTransaction(tx => authorize(tx, db, id, request.auth.uid, false));
    return { imageBase64: bytes.toString("base64") };
  } catch (e) {
    if (Number(e.code) === 404) return { imageBase64: null };
    throw e;
  }
});
