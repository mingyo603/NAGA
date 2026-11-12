package com.example.naga.data.common.repository;

/**
 * 실시간 구독(onSnapshot) 결과를 화면에 넘겨줄 때 쓰는 공용 콜백.
 * 화면에서는 Fragment/Activity가 사라질 때 받은 ListenerRegistration.remove()를 꼭 호출한다.
 */
public interface DataListener<T> {
    void onChanged(T value);
    void onError(Exception e);
}
