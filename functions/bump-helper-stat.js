/**
 * 명예의 전당 헬퍼 실적 올리기 (시연용)
 *
 * 앱의 FirestoreHelperStatsRecorder.recordHelp()와 같은 방식으로
 *   kindergartens/{kgId}/helper_stats/{yyyyMM}_{uid}
 * 문서의 help_count, score를 올린다. (이번 달, 한국 시간 기준)
 *
 * 실행 (functions 폴더에서, GOOGLE_APPLICATION_CREDENTIALS 설정 후)
 *   node bump-helper-stat.js                       → test_parent_1 을 1 올림
 *   node bump-helper-stat.js test_parent_1 3       → 3 올림
 *   node bump-helper-stat.js 0105@sungshin.ac.kr   → 이메일로 찾아서 1 올림
 */

const admin = require("firebase-admin");

admin.initializeApp({ projectId: "naga-e328c" });

const db = admin.firestore();
const { FieldValue } = admin.firestore;

// 앱의 FirestoreHelperStatsRecorder.SCORE_PER_HELP 와 같은 값
const SCORE_PER_HELP = 1;

const target = process.argv[2] || "test_parent_1";
const amount = Number(process.argv[3] || 1);

// 한국 시간 기준 "2026-12", "202612"
function kstMonth() {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "2-digit",
  }).formatToParts(new Date());

  const y = parts.find((p) => p.type === "year").value;
  const m = parts.find((p) => p.type === "month").value;
  return { yearMonth: `${y}-${m}`, compact: `${y}${m}` };
}

// UID 또는 이메일 → UID
async function resolveUid(idOrEmail) {
  if (idOrEmail.includes("@")) {
    const user = await admin.auth().getUserByEmail(idOrEmail);
    return user.uid;
  }
  return idOrEmail;
}

async function main() {
  if (!Number.isInteger(amount) || amount < 1) {
    throw new Error("올릴 횟수는 1 이상의 정수여야 합니다: " + process.argv[3]);
  }

  const uid = await resolveUid(target);

  const userSnap = await db.collection("users").doc(uid).get();
  if (!userSnap.exists) {
    throw new Error(`users/${uid} 문서가 없습니다.`);
  }

  // 명예의 전당은 원 단위라 소속 원이 있어야 한다
  const kgId = userSnap.get("kg_id");
  if (!kgId) {
    throw new Error(`${userSnap.get("name") || uid}님은 소속 원이 없습니다. 원 가입 후 실행하세요.`);
  }

  const { yearMonth, compact } = kstMonth();
  const ref = db
    .collection("kindergartens")
    .doc(kgId)
    .collection("helper_stats")
    .doc(`${compact}_${uid}`);

  await ref.set(
    {
      user_id: uid,
      year_month: yearMonth,
      help_count: FieldValue.increment(amount),
      score: FieldValue.increment(amount * SCORE_PER_HELP),
    },
    { merge: true }
  );

  const after = await ref.get();
  console.log(
    `${userSnap.get("name") || uid} (${yearMonth}): ` +
      `help_count ${after.get("help_count")}, score ${after.get("score")}`
  );
  console.log(`문서: ${ref.path}`);
}

main()
  .then(() => process.exit(0))
  .catch((e) => {
    console.error("실패:", e.message);
    process.exit(1);
  });