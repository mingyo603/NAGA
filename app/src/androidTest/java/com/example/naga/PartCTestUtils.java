package com.example.naga;

import com.example.naga.data.common.repository.DataListener;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.CollectionReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.Source;
import com.google.firebase.firestore.WriteBatch;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 파트 C 통합 테스트 공용 도구 */
final class PartCTestUtils {

    private PartCTestUtils() {
    }

    /** 테스트마다 겹치지 않는 가짜 UID / ID */
    static String testId(String prefix) {
        return "test_c_" + prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    static <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 30, TimeUnit.SECONDS);
    }

    /** Task가 실패하는지 확인하고, 실패 원인을 돌려준다 */
    static Exception awaitFailure(Task<?> task) throws Exception {
        try {
            Tasks.await(task, 30, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            return e;
        }
        throw new AssertionError("실패해야 하는데 성공했어요");
    }

    static Exception awaitFailure(String message, Task<?> task) throws Exception {
        try {
            return awaitFailure(task);
        } catch (AssertionError e) {
            throw new AssertionError(message + ": 실패해야 하는데 성공했어요");
        }
    }

    interface Registrar<T> {
        ListenerRegistration register(DataListener<T> listener);
    }

    interface Condition<T> {
        boolean test(T value);
    }

    /**
     * 실시간 구독 값이 조건을 만족할 때까지 기다린다.
     * 복합 인덱스가 없으면 Firestore 오류 메시지에 인덱스 생성 링크가 들어 있다. 그 링크를 열어 만들면 된다.
     */
    static <T> T waitUntil(Registrar<T> registrar, Condition<T> condition, long seconds) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<T> last = new AtomicReference<>();
        AtomicReference<Exception> error = new AtomicReference<>();

        ListenerRegistration reg = registrar.register(new DataListener<T>() {
            @Override
            public void onChanged(T value) {
                last.set(value);
                if (condition.test(value)) latch.countDown();
            }

            @Override
            public void onError(Exception e) {
                error.set(e);
                latch.countDown();
            }
        });

        try {
            boolean ok = latch.await(seconds, TimeUnit.SECONDS);
            if (error.get() != null) {
                throw new AssertionError("Firestore 오류 (인덱스가 없으면 이 메시지의 링크로 생성): "
                        + error.get().getMessage(), error.get());
            }
            if (!ok) {
                throw new AssertionError(seconds + "초 안에 조건을 만족하지 못했어요. 마지막 값: " + last.get());
            }
            return last.get();
        } finally {
            reg.remove();
        }
    }

    /**
     * 쿼리를 서버에서 직접 실행해 본다. 복합 인덱스가 없으면 여기서 실패한다.
     * (실시간 구독은 이 기기에서 방금 쓴 데이터를 캐시에서 먼저 보여 줘서, 인덱스가 없어도 통과할 수 있음)
     */
    static QuerySnapshot assertServerQueryWorks(Query query) throws Exception {
        try {
            return Tasks.await(query.get(Source.SERVER), 30, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new AssertionError("서버 쿼리 실패 (인덱스가 없으면 이 메시지의 링크로 생성): "
                    + e.getCause().getMessage(), e);
        }
    }

    /** 컬렉션 안 문서를 전부 지운다 (테스트 데이터 정리용) */
    static void deleteAll(FirebaseFirestore db, CollectionReference collection) throws Exception {
        QuerySnapshot snap = await(collection.get());
        if (snap.isEmpty()) return;
        WriteBatch batch = db.batch();
        for (DocumentSnapshot doc : snap.getDocuments()) {
            batch.delete(doc.getReference());
        }
        await(batch.commit());
    }
}
