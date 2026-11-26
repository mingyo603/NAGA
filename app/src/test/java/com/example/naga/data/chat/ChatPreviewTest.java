package com.example.naga.data.chat;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** 채팅 미리보기는 Firestore 규칙(validPreview)과 같은 기준이어야 한다 */
public class ChatPreviewTest {

    private static String rep(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    @Test
    public void nullText_isEmpty() {
        assertEquals("", ChatRepository.preview(null));
    }

    @Test
    public void shortText_isUnchanged() {
        assertEquals("안녕하세요", ChatRepository.preview("안녕하세요"));
    }

    @Test
    public void exactly50_isUnchanged() {
        assertEquals(rep("가", 50), ChatRepository.preview(rep("가", 50)));
    }

    @Test
    public void longText_isCutAt50() {
        assertEquals(rep("가", 50) + "…", ChatRepository.preview(rep("가", 60)));
    }

    // 이모지 25개 = 50칸, 경계가 맞으면 50칸 그대로
    @Test
    public void emojiOnBoundary_cutAt50() {
        String text = rep("😀", 30) + rep("가", 30);
        assertEquals(rep("😀", 25) + "…", ChatRepository.preview(text));
    }

    // 한글 1칸 + 이모지(2칸씩): 50번째 칸이 이모지 앞 절반 → 그 이모지는 빼고 49칸
    @Test
    public void emojiAcrossBoundary_isDropped() {
        String text = "가" + rep("😀", 30);
        assertEquals("가" + rep("😀", 24) + "…", ChatRepository.preview(text));
    }
}