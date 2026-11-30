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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 보호자 프로필 사진을 동그랗게 표시한다. 사진이 없거나 볼 권한이 없으면 이니셜을 그대로 보여 준다.
 * - 사진은 ChildPhotoRepository.readParentProfilePhoto(uid)로 받는다 (서버 함수가 권한 확인).
 * - 받은 사진은 메모리에 캐시하고, 같은 사람을 동시에 여러 번 요청해도 서버 호출은 한 번만 한다.
 * - "사진 없음/권한 없음"은 5분 동안 다시 묻지 않는다.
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

    /** 내 사진을 바꾼 뒤 등, 다시 받아야 할 때 */
    public static void invalidate(String uid) {
        if (uid == null) return;
        PHOTOS.remove(uid);
        MISSING.remove(uid);
    }

    private static void load(String uid, Runnable done) {
        List<Runnable> waiting = LOADING.get(uid);
        if (waiting != null) {
            waiting.add(done);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(done);
        LOADING.put(uid, waiting);

        repo().readParentProfilePhoto(uid).addOnCompleteListener(task -> {
            List<Runnable> callbacks = LOADING.remove(uid);
            Bitmap bitmap = null;
            if (task.isSuccessful() && task.getResult() != null) {
                bitmap = decode(task.getResult());
            } else if (!task.isSuccessful()) {
                Log.d(TAG, "프로필 사진을 받지 못해 이니셜로 표시: " + uid, task.getException());
            }
            if (bitmap != null) PHOTOS.put(uid, bitmap);
            else MISSING.put(uid, System.currentTimeMillis());
            if (callbacks != null) for (Runnable r : callbacks) r.run();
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