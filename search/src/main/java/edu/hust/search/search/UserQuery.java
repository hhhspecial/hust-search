package edu.hust.search.search;

import java.util.ArrayList;
import java.util.List;

/**
 * Câu truy vấn người dùng gõ, tách thành phần văn bản tự do và các cụm trong dấu "...".
 * Dấu ngoặc kép không đóng thì phần sau nó được coi là văn bản tự do.
 */
public record UserQuery(String free, List<String> phrases) {

    public static UserQuery parse(String raw) {
        String text = TextUtil.nfc(raw).replace('“', '"').replace('”', '"').replace('„', '"');
        StringBuilder free = new StringBuilder();
        List<String> phrases = new ArrayList<>();
        int i = 0;
        while (i < text.length()) {
            int open = text.indexOf('"', i);
            if (open < 0) {
                free.append(text, i, text.length());
                break;
            }
            free.append(text, i, open).append(' ');
            int close = text.indexOf('"', open + 1);
            if (close < 0) {
                free.append(text, open + 1, text.length());
                break;
            }
            String phrase = text.substring(open + 1, close).strip();
            if (!phrase.isEmpty()) phrases.add(phrase);
            i = close + 1;
        }
        return new UserQuery(free.toString().strip().replaceAll("\\s+", " "), List.copyOf(phrases));
    }

    public boolean isEmpty() {
        return free.isEmpty() && phrases.isEmpty();
    }
}
