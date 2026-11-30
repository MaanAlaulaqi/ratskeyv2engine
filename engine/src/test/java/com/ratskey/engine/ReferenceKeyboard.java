package com.ratskey.engine;
import java.util.List;
final class ReferenceKeyboard {
    static final class Key {
        final int x,y,width,height;
        final String label;
        final boolean left,right,top,bottom;
        Key(KeyGeometry key) {
            x=key.getX(); y=key.getY(); width=key.getWidth(); height=key.getHeight();
            label=String.valueOf(key.getToken()); left=key.getLeftEdge(); right=key.getRightEdge();
            top=key.getTopEdge(); bottom=key.getBottomEdge();
        }
        boolean isInside(int px,int py) {
            return (px>=x || left) && (px<x+width || right)
                && (py>=y || top) && (py<y+height || bottom);
        }
    }
    private final List<Key> keys;
    ReferenceKeyboard(List<Key> keys) { this.keys=keys; }
    List<Key> getKeys() { return keys; }
}
final class ReferencePoint {
    int x,y;
    ReferencePoint(int x,int y) { this.x=x;this.y=y; }
    @Override public boolean equals(Object obj) { return obj instanceof ReferencePoint p && p.x==x && p.y==y; }
    @Override public int hashCode() { return 31*x+y; }
}
final class ReferencePointF {
    final float x,y;
    ReferencePointF(float x,float y) { this.x=x;this.y=y; }
}
