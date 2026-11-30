package com.ratskey.engine;
import java.util.*;
final class ReferenceTraceUtil {
static <T> T getLast(List<T> l) { return l.isEmpty()?null:l.get(l.size()-1); }
    public static ReferencePoint correctPoint(int x, int y, ReferenceKeyboard keyboard) {
        ReferenceKeyboard.Key key = keyboard.getKeys().get(0);
        ReferencePoint p0 = new ReferencePoint(x, y);
        p0.y -= key.height / 5;
        p0.y = Math.max(0, p0.y);
        return p0;
    }
    public static ReferenceKeyboard.Key point2Key(ReferenceKeyboard keyboard, ReferencePoint p) {
        for (ReferenceKeyboard.Key key : keyboard.getKeys()) {
            if (key.isInside(p.x, p.y)) {
                return key;
            }
        }
        ReferenceKeyboard.Key k0 = null;
        float distance = 1.0E9f;
        for (ReferenceKeyboard.Key key2 : keyboard.getKeys()) {
            int dx = (key2.x + (key2.width / 2)) - p.x;
            int dy = (key2.y + (key2.height / 2)) - p.y;
            float d = (dx * dx) + (dy * dy);
            if (d < distance) {
                distance = d;
                k0 = key2;
            }
        }
        return k0;
    }
    public static float distance(ReferencePoint p0, ReferencePoint p1) {
        int dx = p1.x - p0.x;
        int dy = p1.y - p0.y;
        return (float) Math.sqrt((dx * dx) + (dy * dy));
    }
    public static float distanceFromKey(ReferenceKeyboard.Key k, ReferencePoint a, ReferencePoint b) {
        float max = Math.max(k.width, k.height);
        float normal = ((max - k.width) / 3.0f) + k.width;
        ReferencePointF a0 = new ReferencePointF(a.x / normal, a.y / k.height);
        ReferencePointF b0 = new ReferencePointF(b.x / normal, b.y / k.height);
        ReferencePointF k0 = new ReferencePointF((k.x + (k.width / 2.0f)) / normal, (k.y + (k.height / 2.0f)) / k.height);
        return distance2Line(a0, b0, k0);
    }
    public static float distance2Line(ReferencePointF A, ReferencePointF B, ReferencePointF P) {
        double nlen = Math.sqrt(((B.x - A.x) * (B.x - A.x)) + ((B.y - A.y) * (B.y - A.y)));
        return (float) (((double) Math.abs(((P.x - A.x) * (B.y - A.y)) - ((P.y - A.y) * (B.x - A.x)))) / nlen);
    }
    public static float angle(ReferencePoint p0, ReferencePoint p1) {
        double dx = p1.x - p0.x;
        double dy = p1.y - p0.y;
        if (dx == 0.0d) {
            dx = 1.0E-4d;
        }
        double a = Math.atan(Math.abs(dy / dx));
        if (dx < 0.0d) {
            a = 3.141592653589793d - a;
        }
        if (dy < 0.0d) {
            a = 6.283185307179586d - a;
        }
        return (float) a;
    }
}