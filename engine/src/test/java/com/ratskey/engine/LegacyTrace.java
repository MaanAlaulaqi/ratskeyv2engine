package com.ratskey.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/* JADX INFO: loaded from: classes.dex */
public class LegacyTrace {
    private static final int ASCII_SIZE = 256;
    private static final long EVENT_THRESHOLD_MS = 100;
    private static long lastStartTime = 0;
    private final int KEY_THRESHOLD;
    private final float LANDMARK_DISTANCE;
    private final float LANDMARK_EXTRA;
    private final float LANDMARK_LENGTH;
    private final int LANDMARK_SPACING;
    public final float MIN_PATH_LENGTH;
    private final float NEIGHBOR_THRESHOLD;
    public TraceKey[] keys;
    public boolean mCapitalStart;
    public long mEndTime;
    private boolean mInvalidated;
    private ReferenceKeyboard.Key mKey;
    private ReferenceKeyboard mKeyboard;
    private int mLandmark;
    private int mLength;
    private Map<Character, Float> mNeighbors;
    public float mPathLength;
    private int mPixels;
    public long mStartTime;
    private int mTag;
    private long mTimestamp;
    private List<TraceKey> mKeys = new ArrayList();
    private List<ReferencePoint> mPath = new ArrayList();
    private List<Long> mTimes = new ArrayList();
    private List<ReferencePoint> mPathPending = new ArrayList();
    private List<Long> mTimesPending = new ArrayList();
    public String mKeyString = "";
    public String mNeighborsString = "";
    public String mLandmarkString = "";
    public int mLandmarkCount = 0;
    public boolean mCapitalEnd = false;
    private float mMinLandmarkDistance = 1000.0f;
    public boolean[] cover_table = new boolean[ASCII_SIZE];

    public static class TraceKey {
        public char explicit;
        public int index;
        public char key;
        public boolean landmark;
        public float[] neighbor_table;
        public Map<Character, Float> neighbors;
        public long timestamp;

        TraceKey(ReferenceKeyboard.Key key, int index, boolean landmark, long timestamp, Map<Character, Float> neighbors) {
            this.explicit = (char) 0;
            this.neighbor_table = new float[LegacyTrace.ASCII_SIZE];
            this.key = LegacyTrace.charOf(key);
            this.index = index;
            this.landmark = landmark;
            this.neighbors = neighbors;
            this.timestamp = timestamp;
            Arrays.fill(this.neighbor_table, -1.0f);
        }

        TraceKey(ReferenceKeyboard.Key key, int index, boolean landmark, long timestamp) {
            this(key, index, landmark, timestamp, new HashMap());
        }

        public void computeTable() {
            Iterator<Character> it = this.neighbors.keySet().iterator();
            while (it.hasNext()) {
                char c = it.next().charValue();
                this.neighbor_table[c] = this.neighbors.get(Character.valueOf(c)).floatValue();
            }
        }
    }

    LegacyTrace(int tag, long startTime, ReferenceKeyboard keyboard, boolean capital, boolean monotonic) {
        this.mCapitalStart = false;
        if (!monotonic) {
            this.mStartTime = startTime;
        } else if (startTime > lastStartTime) {
            lastStartTime = startTime;
            this.mStartTime = startTime;
        } else {
            lastStartTime++;
            this.mStartTime = lastStartTime;
        }
        this.mPathLength = 0.0f;
        this.mTag = tag;
        this.mKeyboard = keyboard;
        this.mCapitalStart = capital;
        ReferenceKeyboard.Key key = this.mKeyboard.getKeys().get(0);
        this.LANDMARK_EXTRA = key.width;
        this.LANDMARK_LENGTH = key.height * 1.1f;
        this.LANDMARK_DISTANCE = ((float) ((Math.sqrt(2.0d) * ((double) this.LANDMARK_LENGTH)) / 2.0d)) * 1.1f;
        this.LANDMARK_SPACING = key.height;
        this.KEY_THRESHOLD = (key.width * 3) / 10;
        this.NEIGHBOR_THRESHOLD = 1.0f;
        this.MIN_PATH_LENGTH = (key.width * 5) / 10;
        Arrays.fill(this.cover_table, false);
    }

    public static LegacyTrace createTraceForKey(long startTime, ReferenceKeyboard keyboard, char c, ReferenceDict dict) {
        if (!Character.isLetter(c)) {
            return null;
        }
        int tag = (int) startTime;
        boolean capital = Character.isUpperCase(c);
        LegacyTrace t = new LegacyTrace(tag, startTime, keyboard, capital, false);
        String s0 = dict.mapWord(Character.toString(c));
        if (s0.length() == 0) {
            return null;
        }
        char c0 = s0.charAt(0);
        ReferenceKeyboard.Key k = t.getCharKey(Character.valueOf(c0));
        if (k == null) {
            return null;
        }
        float x = k.x + (k.width / 2);
        float y = k.y + (k.height / 2);
        t.acquire(x, y, startTime, false);
        t.endTrace(startTime, false, capital);
        t.getKeys().get(0).explicit = c;
        return t;
    }

    public void invalidate() {
        this.mInvalidated = true;
    }

    public boolean invalidated() {
        return this.mInvalidated;
    }

    public boolean isSweepFunction() {
        if (this.mPathLength < this.MIN_PATH_LENGTH || this.mLandmarkCount > 2) {
            return false;
        }
        ReferencePoint p0 = this.mPath.get(0);
        ReferencePoint p1 = this.mPath.get(this.mPath.size() - 1);
        return ((double) (ReferenceTraceUtil.distance(p0, p1) / this.mPathLength)) >= 0.8d;
    }

    public boolean isSweep() {
        return this.mKeys.size() > 1;
    }

    public List<TraceKey> getKeys() {
        return this.mKeys;
    }

    public List<ReferencePoint> getPath() {
        return this.mPath;
    }

    public int getTag() {
        return this.mTag;
    }

    public long getStartTime() {
        return this.mStartTime;
    }

    public long getEndTime() {
        return this.mEndTime;
    }

    private boolean findLandmark() {
        if (this.mPath.size() < 3) {
            return false;
        }
        ReferencePoint xy = this.mPath.get(this.mPath.size() - 2);
        ReferencePoint xy0 = this.mPath.get(this.mPath.size() - 3);
        float d = ReferenceTraceUtil.distance(xy0, xy);
        float step = this.LANDMARK_LENGTH / 4.0f;
        for (int i = 1; i < 4; i++) {
            float di = i * step;
            if (di > d) {
                break;
            }
            ReferencePoint xy2 = linearComb(xy0, xy, di / d);
            if (_findLandmark(xy2)) {
                return true;
            }
        }
        return _findLandmark(xy);
    }

    private boolean _findLandmark(ReferencePoint xy) {
        ReferencePoint xy0 = xy;
        int len = 0;
        for (int i = this.mPath.size() - 3; i >= this.mLength; i--) {
            ReferencePoint xy1 = this.mPath.get(i);
            float dl = ReferenceTraceUtil.distance(xy0, xy1);
            if (len + dl < this.LANDMARK_LENGTH) {
                len = (int) (len + dl);
                xy0 = xy1;
            } else {
                float ratio = (this.LANDMARK_LENGTH - len) / dl;
                ReferencePoint xy2 = linearComb(xy0, xy1, ratio);
                this.mMinLandmarkDistance = Math.min(this.mMinLandmarkDistance, ReferenceTraceUtil.distance(xy, xy2));
                if (ReferenceTraceUtil.distance(xy, xy2) > this.LANDMARK_DISTANCE) {
                    return false;
                }
                int landmark = 0;
                float maxv = 0.0f;
                for (int j = this.mPath.size() - 3; j > i; j--) {
                    ReferencePoint xy3 = this.mPath.get(j);
                    float d0 = ReferenceTraceUtil.distance(xy, xy3);
                    float d1 = ReferenceTraceUtil.distance(xy2, xy3);
                    if (maxv < d0 + d1) {
                        maxv = d0 + d1;
                        landmark = j;
                    }
                }
                ReferencePoint xy4 = this.mPath.get(landmark);
                ReferencePoint xy5 = this.mPath.get(this.mLandmark);
                if (ReferenceTraceUtil.distance(xy5, xy4) < this.LANDMARK_SPACING) {
                    return false;
                }
                this.mLength = this.mPath.size();
                this.mLandmark = landmark;
                return true;
            }
        }
        return false;
    }

    public void acquire(float x, float y, long eventTime, boolean correct) {
        ReferencePoint xy;
        if (correct) {
            xy = ReferenceTraceUtil.correctPoint((int) x, (int) y, this.mKeyboard);
        } else {
            xy = new ReferencePoint((int) x, (int) y);
        }
        if (this.mKeys.size() == 0) {
            ReferenceKeyboard.Key key = point2Key(xy);
            this.mKeys.add(new TraceKey(key, 0, true, eventTime));
            this.mKey = key;
            this.mTimestamp = eventTime;
            this.mPixels = 0;
            this.mNeighbors = new HashMap();
            this.mLandmark = 0;
            this.mLength = 1;
            this.mPath.add(xy);
            this.mTimes.add(Long.valueOf(eventTime));
            return;
        }
        if (this.mPathPending.size() == 0) {
            if (isPathEvent(xy)) {
                this.mPathPending.add(xy);
                this.mTimesPending.add(Long.valueOf(eventTime));
                return;
            } else {
                acquire_(xy, eventTime);
                return;
            }
        }
        this.mPathPending.add(xy);
        this.mTimesPending.add(Long.valueOf(eventTime));
        if (eventTime >= ((Long) ReferenceTraceUtil.getLast(this.mTimes)).longValue() + EVENT_THRESHOLD_MS) {
            for (int i = 0; i < this.mPathPending.size(); i++) {
                acquire_(this.mPathPending.get(i), this.mTimesPending.get(i).longValue());
            }
            this.mPathPending.clear();
            this.mTimesPending.clear();
        }
        if (isEventConfirmed(xy)) {
            this.mPathPending.clear();
            this.mTimesPending.clear();
            acquire_(xy, eventTime);
        }
    }

    private void acquire_(ReferencePoint xy, long eventTime) {
        if (!((ReferencePoint) ReferenceTraceUtil.getLast(this.mPath)).equals(xy)) {
            this.mPath.add(xy);
            this.mTimes.add(Long.valueOf(eventTime));
            boolean found_landmark = findLandmark();
            ReferencePoint xy0 = this.mPath.get(this.mPath.size() - 2);
            this.mPathLength += ReferenceTraceUtil.distance(xy0, xy);
            long jLongValue = eventTime - this.mTimes.get(this.mTimes.size() - 2).longValue();
            while (true) {
                List<ReferencePoint> points = splitOnKey(xy0, xy);
                ReferencePoint xy1 = points.get(1);
                ReferenceKeyboard.Key key = point2Key(xy0);
                Map<Character, Float> neighbors = getPointNeighbors(xy0, this.NEIGHBOR_THRESHOLD);
                updateNeighbors(neighbors, getPointNeighbors(xy1, this.NEIGHBOR_THRESHOLD));
                float distance = ReferenceTraceUtil.distanceFromKey(key, xy0, xy1) / this.NEIGHBOR_THRESHOLD;
                if (!neighbors.containsKey(Character.valueOf(charOf(key))) || neighbors.get(Character.valueOf(charOf(key))).floatValue() > distance) {
                    neighbors.put(Character.valueOf(charOf(key)), Float.valueOf(distance));
                }
                if (((TraceKey) ReferenceTraceUtil.getLast(this.mKeys)).key != charOf(key)) {
                    if (key != this.mKey) {
                        this.mKey = key;
                        this.mTimestamp = eventTime;
                        this.mNeighbors = new HashMap();
                    }
                    this.mPixels = (int) (this.mPixels + ReferenceTraceUtil.distance(xy0, xy1));
                    updateNeighbors(this.mNeighbors, neighbors);
                    if (this.mPixels >= this.KEY_THRESHOLD) {
                        this.mKeys.add(new TraceKey(key, this.mPath.size() - 1, false, this.mTimestamp, this.mNeighbors));
                        this.mPixels = 0;
                        this.mNeighbors = new HashMap();
                    }
                } else {
                    updateNeighbors(((TraceKey) ReferenceTraceUtil.getLast(this.mKeys)).neighbors, neighbors);
                }
                if (points.size() == 2) {
                    break;
                } else {
                    xy0 = points.get(2);
                }
            }
            if (found_landmark) {
                ReferenceKeyboard.Key landmark_key = point2Key(this.mPath.get(this.mLandmark));
                int i = this.mKeys.size() - 1;
                while (this.mKeys.get(i).index > this.mLandmark) {
                    i--;
                }
                if (this.mKeys.get(i).key != charOf(landmark_key) && i == this.mKeys.size() - 1) {
                    this.mKeys.add(new TraceKey(landmark_key, this.mLandmark, true, this.mTimestamp, this.mNeighbors));
                    this.mPixels = 0;
                    this.mNeighbors = new HashMap();
                } else if (this.mKeys.get(i).key == charOf(landmark_key)) {
                    this.mKeys.get(i).landmark = true;
                    this.mKeys.get(i).index = this.mLandmark;
                } else if (this.mKeys.get(i + 1).key == charOf(landmark_key)) {
                    this.mKeys.get(i + 1).landmark = true;
                    this.mKeys.get(i + 1).index = this.mLandmark;
                } else {
                    this.mKeys.get(i).landmark = true;
                    this.mKeys.get(i).index = this.mLandmark;
                }
            }
        }
    }

    private ReferencePointF getPolar(ReferencePoint pl0, ReferencePoint pl1) {
        return new ReferencePointF(ReferenceTraceUtil.distance(pl0, pl1), ReferenceTraceUtil.angle(pl0, pl1));
    }

    private boolean isPathEvent(ReferencePoint p) {
        int pathSize = this.mPath.size();
        if (pathSize < 2) {
            return false;
        }
        ReferencePoint p0 = this.mPath.get(pathSize - 2);
        ReferencePoint p1 = this.mPath.get(pathSize - 1);
        ReferencePointF pl0 = getPolar(p0, p1);
        ReferencePointF pl1 = getPolar(p1, p);
        return pl0 != null && pl1 != null && pl0.x >= 3.0f && pl1.x >= 3.0f && Math.abs(((double) Math.abs(pl0.y - pl1.y)) - 3.141592653589793d) < 0.3d;
    }

    private boolean isEventConfirmed(ReferencePoint p) {
        int pathSize = this.mPath.size();
        if (pathSize < 2) {
            return false;
        }
        ReferencePoint p0 = this.mPath.get(pathSize - 2);
        ReferencePoint p1 = this.mPath.get(pathSize - 1);
        ReferencePointF pl0 = getPolar(p0, p1);
        ReferencePointF pl1 = getPolar(p1, p);
        return pl0 != null && pl1 != null && pl0.x >= 3.0f && pl1.x >= 3.0f && Math.abs(((double) Math.abs(pl0.y - pl1.y)) - 3.141592653589793d) > 1.5707963267948966d;
    }

    public boolean ended() {
        return this.mEndTime > 0;
    }

    public boolean isCapitalStart() {
        return this.mCapitalStart;
    }

    public boolean isCapitalEnd() {
        return this.mCapitalEnd;
    }

    public void endTrace(long endTime, boolean trim2last, boolean capital) {
        for (int i = 0; i < this.mPathPending.size(); i++) {
            acquire_(this.mPathPending.get(i), this.mTimesPending.get(i).longValue());
        }
        this.mPathPending.clear();
        this.mTimesPending.clear();
        this.mEndTime = endTime;
        this.mCapitalEnd = capital;
        if (charOf(this.mKey) != ((TraceKey) ReferenceTraceUtil.getLast(this.mKeys)).key) {
            this.mKeys.add(new TraceKey(this.mKey, this.mPath.size() - 1, true, this.mTimestamp, this.mNeighbors));
        } else {
            ((TraceKey) ReferenceTraceUtil.getLast(this.mKeys)).landmark = true;
            ((TraceKey) ReferenceTraceUtil.getLast(this.mKeys)).index = this.mPath.size() - 1;
        }
        if (trim2last) {
            this.mPathLength = 0.0f;
            while (this.mKeys.size() > 1) {
                this.mKeys.remove(0);
            }
        }
        if (this.mKeys.size() == 2 && this.mPathLength < this.MIN_PATH_LENGTH) {
            this.mKeys.remove(this.mKeys.size() - 1);
        }
        for (TraceKey tk : this.mKeys) {
            if (tk.landmark) {
                tk.neighbors = getTrajectoryNeighbors(tk.index);
            }
        }
        this.keys = new TraceKey[this.mKeys.size()];
        this.mKeys.toArray(this.keys);
        for (TraceKey key : this.mKeys) {
            key.computeTable();
            Iterator<Character> it = key.neighbors.keySet().iterator();
            while (it.hasNext()) {
                char c = it.next().charValue();
                this.cover_table[c] = true;
            }
        }
        for (TraceKey key2 : this.mKeys) {
            this.mKeyString = String.valueOf(this.mKeyString) + key2.key;
            this.mNeighborsString = String.valueOf(this.mNeighborsString) + key2.neighbors.keySet().toString();
            if (key2.landmark) {
                this.mLandmarkCount++;
                this.mLandmarkString = String.valueOf(this.mLandmarkString) + key2.key;
            } else {
                this.mLandmarkString = String.valueOf(this.mLandmarkString) + ' ';
            }
        }
    }

    private List<ReferencePoint> splitOnKey(ReferencePoint p0, ReferencePoint p1) {
        List<ReferencePoint> split = new ArrayList<>(4);
        split.add(p0);
        ReferenceKeyboard.Key startKey = point2Key(p0);
        if (startKey != point2Key(p1) && ReferenceTraceUtil.distance(p0, p1) >= 2.0f) {
            // Hit testing can assign points outside a key's rectangle to that key.
            // Bracket the transition on the actual segment using two known hit results.
            int dx = p1.x - p0.x;
            int dy = p1.y - p0.y;
            int steps = Math.max(Math.abs(dx), Math.abs(dy));
            int inside = 0;
            int outside = steps;
            ReferencePoint lastInside = p0;
            ReferencePoint firstOutside = p1;
            while (outside - inside > 1) {
                int mid = inside + (outside - inside) / 2;
                double ratio = (double) mid / steps;
                ReferencePoint sample = new ReferencePoint(p0.x + (int) Math.round(dx * ratio),
                        p0.y + (int) Math.round(dy * ratio));
                if (point2Key(sample) == startKey) {
                    inside = mid;
                    lastInside = sample;
                } else {
                    outside = mid;
                    firstOutside = sample;
                }
            }
            split.add(lastInside);
            split.add(firstOutside);
        }
        split.add(p1);
        return split;
    }

    private static float distanceFromKey(ReferenceKeyboard.Key k, ReferencePoint p) {
        float max = Math.max(k.width, k.height);
        float normal = ((max - k.width) / 3.0f) + k.width;
        float dx = ((p.x - k.x) - (k.width / 2.0f)) / normal;
        float dy = ((p.y - k.y) - (k.height / 2.0f)) / k.height;
        return (float) Math.sqrt((dx * dx) + (dy * dy));
    }

    private static ReferencePoint linearComb(ReferencePoint p0, ReferencePoint p1, float ratio) {
        if (ratio > 0.999f) {
            return p1;
        }
        if (ratio < 0.001f) {
            return p0;
        }
        int dx = p1.x - p0.x;
        int dy = p1.y - p0.y;
        int x = (int) ((dx * ratio) + p0.x);
        int y = (int) ((dy * ratio) + p0.y);
        return new ReferencePoint(x, y);
    }

    private ReferenceKeyboard.Key point2Key(ReferencePoint p) {
        return ReferenceTraceUtil.point2Key(this.mKeyboard, p);
    }

    private Map<Character, Float> getPointNeighbors(ReferencePoint p, float threshold) {
        Map<Character, Float> neighbors = new HashMap<>();
        for (ReferenceKeyboard.Key key : this.mKeyboard.getKeys()) {
            float distance = distanceFromKey(key, p);
            if (distance <= threshold) {
                neighbors.put(Character.valueOf(charOf(key)), Float.valueOf(distance / threshold));
            }
        }
        return neighbors;
    }

    private Map<Character, Float> getTrajectoryNeighbors(int index) {
        ReferencePoint xy = this.mPath.get(index);
        ReferencePoint xy0 = xy;
        int len = 0;
        for (int i = index - 1; i >= 0; i--) {
            ReferencePoint xy1 = this.mPath.get(i);
            float dl = ReferenceTraceUtil.distance(xy0, xy1);
            if (len + dl < this.LANDMARK_EXTRA) {
                len = (int) (len + dl);
                xy0 = xy1;
            } else {
                float ratio = (this.LANDMARK_EXTRA - len) / dl;
                ReferencePoint xy2 = linearComb(xy0, xy1, ratio);
                if (ReferenceTraceUtil.distance(xy, xy2) < ((double) this.LANDMARK_EXTRA) / 1.5d) {
                    break;
                }
                int dx = xy.x - xy2.x;
                int dy = xy.y - xy2.y;
                ReferencePoint xy3 = new ReferencePoint(xy.x + dx, xy.y + dy);
                Map<Character, Float> n0 = getPointNeighbors(xy, this.NEIGHBOR_THRESHOLD * 2.0f);
                Map<Character, Float> n1 = getPointNeighbors(xy3, this.NEIGHBOR_THRESHOLD * 2.0f);
                Map<Character, Float> n2 = new HashMap<>();
                for (Character c : n0.keySet()) {
                    float d0 = n0.get(c).floatValue();
                    if (n1.containsKey(c)) {
                        float d1 = n1.get(c).floatValue();
                        if (d1 <= d0) {
                            d0 = (d0 + d1) / 2.0f;
                        }
                    }
                    if (d0 < 0.5f) {
                        n2.put(c, Float.valueOf(2.0f * d0));
                    }
                }
                return n2;
            }
        }
        return getPointNeighbors(xy, this.NEIGHBOR_THRESHOLD);
    }

    public ReferenceKeyboard.Key getCharKey(Character c) {
        for (ReferenceKeyboard.Key key : this.mKeyboard.getKeys()) {
            if (key.label.charAt(0) == c.charValue()) {
                return key;
            }
        }
        return null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static char charOf(ReferenceKeyboard.Key k) {
        return k.label.charAt(0);
    }

    private static void updateNeighbors(Map<Character, Float> n0, Map<Character, Float> n1) {
        Iterator<Character> it = n1.keySet().iterator();
        while (it.hasNext()) {
            char c = it.next().charValue();
            float d = n1.get(Character.valueOf(c)).floatValue();
            if (!n0.containsKey(Character.valueOf(c))) {
                n0.put(Character.valueOf(c), Float.valueOf(d));
            } else if (n0.get(Character.valueOf(c)).floatValue() > d) {
                n0.put(Character.valueOf(c), Float.valueOf(d));
            }
        }
    }
}
