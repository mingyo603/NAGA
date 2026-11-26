const { onCall, HttpsError } = require("firebase-functions/v2/https");

const {
  getFirestore,
  Timestamp,
  GeoPoint
} = require("firebase-admin/firestore");

const { randomInt } = require("node:crypto");

// 신규 초대코드는 영문 대문자와 숫자를 모두 포함한 6자리로 생성한다.
function generateMixedInviteCode() {
  const alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
  let code;
  do {
    code = Array.from({ length: 6 }, () =>
      alphabet[randomInt(alphabet.length)]).join("");
  } while (!/[A-Z]/.test(code) || !/[0-9]/.test(code));
  return code;
}


const INVITE_VALIDITY_MS =
  7 * 24 * 60 * 60 * 1000;

const MAX_CODE_ATTEMPTS = 20;

function requireAuth(request) {
  if (!request.auth || !request.auth.uid) {
    throw new HttpsError(
      "unauthenticated",
      "로그인이 필요합니다."
    );
  }

  return request.auth.uid;
}

function isBlank(value) {
  return typeof value !== "string" ||
    value.trim().length === 0;
}

function hasNoKindergarten(user) {
  return user.kg_id == null || user.kg_id === "";
}

function requireTeacher(user) {
  if (!user || user.role !== "TEACHER") {
    throw new HttpsError(
      "permission-denied",
      "교사 계정만 이용할 수 있습니다."
    );
  }
}

function generateCode() {
  return generateMixedInviteCode();
}

function expirationTime() {
  return Timestamp.fromMillis(
    Date.now() + INVITE_VALIDITY_MS
  );
}

function validateKindergarten(data) {
  if (isBlank(data.name) ||
      data.name.trim().length > 100) {

    throw new HttpsError(
      "invalid-argument",
      "원 이름을 확인해주세요."
    );
  }

  if (isBlank(data.address) ||
      data.address.trim().length > 300) {

    throw new HttpsError(
      "invalid-argument",
      "원 주소를 확인해주세요."
    );
  }

  if (!Number.isFinite(data.latitude) ||
      !Number.isFinite(data.longitude) ||
      data.latitude < -90 ||
      data.latitude > 90 ||
      data.longitude < -180 ||
      data.longitude > 180) {

    throw new HttpsError(
      "invalid-argument",
      "원 위치 좌표가 올바르지 않습니다."
    );
  }
}

// 원 생성과 초대코드 확보 및 교사 소속 연결
exports.createKindergarten = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const data = request.data || {};

    validateKindergarten(data);

    const db = getFirestore();

    const userRef = db.doc(`users/${uid}`);
    const kgRef = db.collection("kindergartens").doc();

    for (let i = 0; i < MAX_CODE_ATTEMPTS; i++) {
      const code = generateCode();

      const codeRef = db.doc(`invite_codes/${code}`);

      const existingQuery = db
        .collection("kindergartens")
        .where("invite_code", "==", code)
        .limit(1);

      const result = await db.runTransaction(async (tx) => {
        // 읽기
        const userSnapshot = await tx.get(userRef);
        const user = userSnapshot.data();

        requireTeacher(user);

        if (!hasNoKindergarten(user)) {
          throw new HttpsError(
            "failed-precondition",
            "이미 소속된 원이 있습니다."
          );
        }

        const codeSnapshot = await tx.get(codeRef);
        const existing = await tx.get(existingQuery);

        if (codeSnapshot.exists || !existing.empty) {
          return null;
        }

        const expiresAt = expirationTime();

        // 쓰기
        tx.create(codeRef, {
          kg_id: kgRef.id,
          expires_at: expiresAt
        });

        tx.create(kgRef, {
          name: data.name.trim(),
          address: data.address.trim(),
          geo: new GeoPoint(
            data.latitude,
            data.longitude
          ),
          invite_code: code,
          invite_code_expires_at: expiresAt
        });

        tx.update(userRef, {
          kg_id: kgRef.id
        });

        return {
          kg_id: kgRef.id,
          invite_code: code
        };
      });

      if (result !== null) {
        return result;
      }
    }

    throw new HttpsError(
      "resource-exhausted",
      "사용 가능한 초대코드를 생성하지 못했습니다."
    );
  }
);

// 소속 원의 초대코드 재발급
exports.regenerateKindergartenInviteCode = onCall(
  async (request) => {
    const uid = requireAuth(request);
    const db = getFirestore();

    const userRef = db.doc(`users/${uid}`);

    for (let i = 0; i < MAX_CODE_ATTEMPTS; i++) {
      const newCode = generateCode();

      const newCodeRef = db.doc(
        `invite_codes/${newCode}`
      );

      const existingQuery = db
        .collection("kindergartens")
        .where("invite_code", "==", newCode)
        .limit(1);

      const result = await db.runTransaction(async (tx) => {
        // 읽기
        const userSnapshot = await tx.get(userRef);
        const user = userSnapshot.data();

        requireTeacher(user);

        if (hasNoKindergarten(user)) {
          throw new HttpsError(
            "failed-precondition",
            "소속된 원이 없습니다."
          );
        }

        const kgRef = db.doc(
          `kindergartens/${user.kg_id}`
        );

        const kgSnapshot = await tx.get(kgRef);

        if (!kgSnapshot.exists) {
          throw new HttpsError(
            "not-found",
            "원 정보를 찾을 수 없습니다."
          );
        }

        const kg = kgSnapshot.data();

        const newCodeSnapshot =
          await tx.get(newCodeRef);

        const existing =
          await tx.get(existingQuery);

        if (newCodeSnapshot.exists || !existing.empty) {
          return null;
        }

        let oldCodeRef = null;
        let oldCodeSnapshot = null;

        if (typeof kg.invite_code === "string" &&
            /^[A-Z0-9]{6}$/.test(kg.invite_code)) {

          oldCodeRef = db.doc(
            `invite_codes/${kg.invite_code}`
          );

          oldCodeSnapshot =
            await tx.get(oldCodeRef);
        }

        const expiresAt = expirationTime();

        // 쓰기
        tx.create(newCodeRef, {
          kg_id: kgRef.id,
          expires_at: expiresAt
        });

        tx.update(kgRef, {
          invite_code: newCode,
          invite_code_expires_at: expiresAt
        });

        // 기존 초대코드 확보 문서 제거
        if (oldCodeSnapshot &&
            oldCodeSnapshot.exists &&
            oldCodeSnapshot.get("kg_id") === kgRef.id) {

          tx.delete(oldCodeRef);
        }

        return {
          kg_id: kgRef.id,
          invite_code: newCode
        };
      });

      if (result !== null) {
        return result;
      }
    }

    throw new HttpsError(
      "resource-exhausted",
      "초대코드를 재발급하지 못했습니다."
    );
  }
);