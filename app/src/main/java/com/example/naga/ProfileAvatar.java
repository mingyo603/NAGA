package com.example.naga;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.util.Log;
import android.util.LruCache;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.TextView;

import com.example.naga.data.child.ChildPhotoRepository;
import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 보호자 프로필 사진을 동그랗게 표시한다. 사진이 없거나 볼 권한이 없으면 이니셜을 그대로 보여 준다.
 * - 사진은 ChildPhotoRepository.readParentProfilePhoto(uid)로 받는다 (서버 함수가 권한 확인).
 * - 받은 사진은 메모리에 캐시하고, 같은 사람을 동시에 여러 번 요청해도 서버 호출은 한 번만 한다.
 * - "사진 없음/권한 없음"은 5분 동안 다시 묻지 않는다.
 * - 로그인 계정이 바뀌면(로그아웃·계정 전환) 캐시를 전부 비운다.
 * - invalidate·계정 전환 이전에 시작한 요청의 결과는 캐시에 저장하지 않는다.
 * - 메인 스레드에서만 호출한다.
 */
public final class ProfileAvatar {

    private static final String TAG = "ProfileAvatar";
    private static final long RETRY_AFTER_MS = 5 * 60 * 1000L;
    private static final int TARGET_PX = 192;

    private static final LruCache<String, Bitmap> PHOTOS =
            new LruCache<String, Bitmap>(4 * 1024 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return value.getByteCount();
                }
            };
    private static final Map<String, Long> MISSING = new HashMap<>();
    private static final Map<String, List<Runnable>> LOADING = new HashMap<>();
    // uid별 무효화 횟수. 요청 시작 때와 다르면 그 결과는 버린다.
    private static final Map<String, Integer> GENERATION = new HashMap<>();
    // 캐시 전체를 비운 횟수 (계정 전환). 요청 시작 때와 다르면 그 결과는 버린다.
    private static int epoch;
    // 지금 캐시를 채운 로그인 계정
    private static String owner;
    private static ChildPhotoRepository repository;

    private ProfileAvatar() {
    }

    /** 이름의 첫 글자 (이모지 등도 한 글자로) */
    public static String initialOf(String name) {
        if (name == null || name.trim().isEmpty()) return "?";
        String n = name.trim();
        return n.substring(0, n.offsetByCodePoints(0, 1));
    }

    /**
     * @param photo       사진을 그릴 ImageView (이니셜 위에 겹쳐 둔 것)
     * @param initialView 이니셜 TextView
     * @param uid         보호자 uid. null이면 이니셜만 표시
     * @param initialText 이니셜 글자
     */
    public static void bind(ImageView photo, TextView initialView, String uid, String initialText) {
        ensureOwner();
        initialView.setText(initialText);
        makeRound(photo);
        photo.setTag(uid);

        Bitmap cached = uid == null ? null : PHOTOS.get(uid);
        if (cached != null) {
            show(photo, initialView, cached);
            return;
        }
        hide(photo, initialView);
        if (uid == null || recentlyMissing(uid)) return;

        load(uid, () -> {
            if (!uid.equals(photo.getTag())) return;   // 그 사이 다른 사람으로 재사용된 뷰
            Bitmap bitmap = PHOTOS.get(uid);
            if (bitmap != null) show(photo, initialView, bitmap);
        });
    }

    /** 사진 저장·삭제·공개 전환 뒤 등, 다시 받아야 할 때. 진행 중인 예전 요청 결과도 버린다. */
    public static void invalidate(String uid) {
        if (uid == null) return;
        PHOTOS.remove(uid);
        MISSING.remove(uid);
        LOADING.remove(uid);
        GENERATION.put(uid, generationOf(uid) + 1);
    }

    /** 캐시 전체 비우기 (계정 전환 시 자동 호출) */
    public static void clearAll() {
        PHOTOS.evictAll();
        MISSING.clear();
        LOADING.clear();
        GENERATION.clear();
        epoch++;
    }

    // 로그인 계정이 바뀌었으면(로그아웃 포함) 이전 계정이 받은 캐시를 버린다.
    private static void ensureOwner() {
        String current = FirebaseAuth.getInstance().getUid();
        if (!Objects.equals(current, owner)) {
            clearAll();
            owner = current;
        }
    }

    private static int generationOf(String uid) {
        Integer g = GENERATION.get(uid);
        return g == null ? 0 : g;
    }

    private static void load(String uid, Runnable done) {
        List<Runnable> existing = LOADING.get(uid);
        if (existing != null) {
            existing.add(done);
            return;
        }
        final List<Runnable> waiting = new ArrayList<>();
        waiting.add(done);
        LOADING.put(uid, waiting);

        final int startEpoch = epoch;
        final int startGeneration = generationOf(uid);

        repo().readParentProfilePhoto(uid).addOnCompleteListener(task -> {
            // invalidate·계정 전환 이후에 끝난 예전 요청: 캐시에 저장하지 않는다.
            if (startEpoch != epoch
                    || startGeneration != generationOf(uid)
                    || LOADING.get(uid) != waiting) {
                return;
            }
            LOADING.remove(uid);

            Bitmap bitmap = null;
            if (task.isSuccessful() && task.getResult() != null) {
                bitmap = decode(task.getResult());
            } else if (!task.isSuccessful()) {
                Log.d(TAG, "프로필 사진을 받지 못해 이니셜로 표시: " + uid, task.getException());
            }
            if (bitmap != null) PHOTOS.put(uid, bitmap);
            else MISSING.put(uid, System.currentTimeMillis());
            for (Runnable r : waiting) r.run();
        });
    }

    private static boolean recentlyMissing(String uid) {
        Long at = MISSING.get(uid);
        if (at == null) return false;
        if (System.currentTimeMillis() - at < RETRY_AFTER_MS) return true;
        MISSING.remove(uid);
        return false;
    }

    private static Bitmap decode(byte[] bytes) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        int sample = 1;
        while (bounds.outWidth / (sample * 2) >= TARGET_PX
                && bounds.outHeight / (sample * 2) >= TARGET_PX) {
            sample *= 2;
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private static void show(ImageView photo, TextView initialView, Bitmap bitmap) {
        photo.setImageBitmap(bitmap);
        photo.setVisibility(View.VISIBLE);
        initialView.setVisibility(View.INVISIBLE);   // 동그란 배경 크기는 유지
    }

    private static void hide(ImageView photo, TextView initialView) {
        photo.setImageDrawable(null);
        photo.setVisibility(View.GONE);
        initialView.setVisibility(View.VISIBLE);
    }

    private static void makeRound(ImageView photo) {
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setClipToOutline(true);
        photo.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
    }

    private static ChildPhotoRepository repo() {
        if (repository == null) repository = new ChildPhotoRepository();
        return repository;
    }
}