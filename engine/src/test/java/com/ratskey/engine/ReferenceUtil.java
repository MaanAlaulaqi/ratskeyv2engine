package com.ratskey.engine;
import java.util.List;
final class ReferenceUtil {
    static <T> T getLast(List<T> items) { return items.isEmpty() ? null : items.get(items.size()-1); }
    static int countTrueValues(boolean[] values) {
        int count = 0;
        for (boolean value : values) if (value) count++;
        return count;
    }
    static float distance(GesturePoint a, GesturePoint b) {
        int dx = b.getX() - a.getX(), dy = b.getY() - a.getY();
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
