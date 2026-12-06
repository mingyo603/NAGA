const { onCall, HttpsError } = require("firebase-functions/v2/https");
const { getFirestore } = require("firebase-admin/firestore");

exports.getKindergartenTeachers = onCall(
  async (request) => {
    if (!request.auth || !request.auth.uid) {
      throw new HttpsError(
        "unauthenticated",
        "로그인이 필요합니다."
      );
    }

    const uid = request.auth.uid;
    const kgId = request.data?.kg_id;

    if (typeof kgId !== "string" ||
        kgId.trim() === "" ||
        kgId.includes("/")) {

      throw new HttpsError(
        "invalid-argument",
        "기관 ID가 필요합니다."
      );
    }

    const db = getFirestore();

    const teachers = await db.runTransaction(async (tx) => {
      const userSnapshot = await tx.get(
        db.doc(`users/${uid}`)
      );

      const user = userSnapshot.data();

      if (!user ||
          user.role !== "TEACHER" ||
          user.kg_id !== kgId) {

        throw new HttpsError(
          "permission-denied",
          "소속된 원의 교사만 조회할 수 있습니다."
        );
      }

      const teacherQuery = db.collection("users")
        .where("kg_id", "==", kgId)
        .where("role", "==", "TEACHER");

      const snapshot = await tx.get(teacherQuery);

      return snapshot.docs.map((item) => {
        const teacher = item.data();

        return {
          user_id: item.id,
          name: teacher.name || "",
          role: "TEACHER",
          kg_id: kgId,
          profile_img: null // 교사 프로필 사진은 사용하지 않는다.
        };
      });
    });

    return {
      teachers: teachers
    };
  }
);