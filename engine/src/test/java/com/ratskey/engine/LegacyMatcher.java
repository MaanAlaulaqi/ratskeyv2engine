package com.ratskey.engine;


import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/* JADX INFO: loaded from: classes.dex */
public class LegacyMatcher {
    private static final int ASCII_SIZE = 256;
    public static final int BASE_SCORE = 100000000;
    public static final int NO_MATCH = -1000000;
    public static final float NO_MATCH_F = 1024.0f;
    private static final int WORD_LENGTH_MAX = 32;
    private int filter_cover0_counter;
    private int filter_end_counter;
    private int filter_landmarks0_counter;
    private int filter_match_counter;
    public int filter_start_counter;
    public MetaKey[] mKeys;
    private Set<Character> mLandmarks;
    private GestureTrace[] mTraces;
    public float[] mDists = new float[1024];
    public int[] mTags = new int[1024];
    public int[] mTKeys = new int[1024];
    public int[] mLens = new int[WORD_LENGTH_MAX];
    private Stack[] mStack = new Stack[WORD_LENGTH_MAX];
    private boolean[] mLandmarkTable = new boolean[ASCII_SIZE];
    private char[] mLandmarkList = new char[ASCII_SIZE];
    private int mLandmarkCount = 0;

    private static class TraceComparator implements Comparator<GestureTrace> {
        private TraceComparator() {
        }

        /* synthetic */ TraceComparator(TraceComparator traceComparator) {
            this();
        }

        @Override // java.util.Comparator
        public int compare(GestureTrace trace0, GestureTrace trace1) {
            return (int) (trace0.getStartTime() - trace1.getStartTime());
        }
    }

    public static class MetaKey {
        public boolean isCover;
        public boolean isEnd;
        public boolean isStart;
        public char key;
        public boolean[] landmark_table;
        public char[] landmarks;

        MetaKey(char key) {
            this.isStart = false;
            this.isEnd = false;
            this.isCover = false;
            this.key = key;
        }

        MetaKey(char key, boolean isStart, boolean isEnd) {
            this.isStart = false;
            this.isEnd = false;
            this.isCover = false;
            this.key = key;
            this.isStart = isStart;
            this.isEnd = isEnd;
            this.isCover = true;
            initTables();
        }

        public void initTables() {
            this.landmark_table = new boolean[LegacyMatcher.ASCII_SIZE];
            for (int i = 0; i < LegacyMatcher.ASCII_SIZE; i++) {
                this.landmark_table[i] = false;
            }
        }

        public void computeTables() {
            this.landmarks = new char[ReferenceUtil.countTrueValues(this.landmark_table)];
            int j = 0;
            for (int i = 0; i < this.landmark_table.length; i++) {
                if (this.landmark_table[i]) {
                    this.landmarks[j] = (char) i;
                    j++;
                }
            }
        }
    }

    private static class Stack {
        public byte[] chars0;
        public int[] indexes0;
        public int size0;
        public GestureTrace[] traces0;

        private Stack() {
            this.traces0 = new GestureTrace[LegacyMatcher.WORD_LENGTH_MAX];
            this.indexes0 = new int[LegacyMatcher.WORD_LENGTH_MAX];
            this.chars0 = new byte[LegacyMatcher.WORD_LENGTH_MAX];
            this.size0 = 0;
        }

        /* synthetic */ Stack(Stack stack) {
            this();
        }

        public void copyFrom(Stack stack) {
            this.size0 = stack.size0;
            for (int i = 0; i < this.size0; i++) {
                this.traces0[i] = stack.traces0[i];
                this.indexes0[i] = stack.indexes0[i];
                this.chars0[i] = stack.chars0[i];
            }
        }

        public void pop(int pos) {
            for (int i = pos; i + 1 < this.size0; i++) {
                this.traces0[i] = this.traces0[i + 1];
                this.indexes0[i] = this.indexes0[i + 1];
                this.chars0[i] = this.chars0[i + 1];
            }
            this.size0--;
        }

        public void append(GestureTrace trace, int index, byte c) {
            this.traces0[this.size0] = trace;
            this.indexes0[this.size0] = index;
            this.chars0[this.size0] = c;
            this.size0++;
        }
    }

    LegacyMatcher(List<GestureTrace> traces) {
        Arrays.fill(this.mLandmarkTable, false);
        for (int i = 0; i < this.mStack.length; i++) {
            this.mStack[i] = new Stack(null);
        }
        prepareData(traces);
    }

    public void logCounters() {
    }

    public int matchWord(byte[] word, int start, int end, int rank) {
        if (end - start >= WORD_LENGTH_MAX || end <= start) {
            return NO_MATCH;
        }
        this.filter_end_counter++;
        for (int i = start + 1; i < end - 1; i++) {
            if (!this.mKeys[word[i]].isCover) {
                return -1000000;
            }
        }
        this.filter_cover0_counter++;
        for (int i2 = start; i2 < end; i2++) {
            for (char landmark : this.mKeys[word[i2]].landmarks) {
                if (!this.mLandmarkTable[landmark]) {
                    this.mLandmarkTable[landmark] = true;
                    char[] cArr = this.mLandmarkList;
                    int i3 = this.mLandmarkCount;
                    this.mLandmarkCount = i3 + 1;
                    cArr[i3] = landmark;
                }
            }
        }
        for (int i4 = 0; i4 < this.mLandmarkCount; i4++) {
            this.mLandmarkTable[this.mLandmarkList[i4]] = false;
        }
        if (this.mLandmarkCount < this.mLandmarks.size()) {
            this.mLandmarkCount = 0;
            return -1000000;
        }
        this.mLandmarkCount = 0;
        this.filter_landmarks0_counter++;
        this.mStack[0].size0 = 0;
        float scoref = match3(word, start, end, 0, 0);
        if (scoref == 1024.0f) {
            return -1000000;
        }
        this.filter_match_counter++;
        float p0 = LegacyProbability.keyError(getMatchLength() + 1, this.mDists[0] + scoref);
        float plen = getLengthRatio();
        float p1 = LegacyProbability.lenError(plen);
        int score = (int) (((double) ((1.0E8f * p0) * p1)) / Math.pow(rank + 1, 0.67d));
        return !isOrdered() ? score / 10 : score;
    }

    private void prepareData(List<GestureTrace> traces) {
        Collections.sort(traces, new TraceComparator(null));
        this.mTraces = new GestureTrace[traces.size()];
        traces.toArray(this.mTraces);
        this.mKeys = prepareKeys(traces);
        this.mLandmarks = findLandmarks(traces);
        this.filter_start_counter = 0;
        this.filter_end_counter = 0;
        this.filter_cover0_counter = 0;
        this.filter_landmarks0_counter = 0;
        this.filter_match_counter = 0;
    }

    private static Set<Character> findTracesCover(List<GestureTrace> traces) {
        Set<Character> cover = new HashSet<>();
        for (GestureTrace trace : traces) {
            for (GestureKey key : trace.getKeys()) {
                cover.addAll(key.neighbors.keySet());
            }
        }
        return cover;
    }

    private static Set<Character> findEndpointCover(List<GestureTrace> traces) {
        Set<Character> cover = new HashSet<>();
        long lastStartTime = ((GestureTrace) ReferenceUtil.getLast(traces)).getStartTime();
        for (GestureTrace trace : traces) {
            if (trace.getEndTime() > lastStartTime) {
                GestureKey lastKey = (GestureKey) ReferenceUtil.getLast(trace.getKeys());
                cover.addAll(lastKey.neighbors.keySet());
            }
        }
        return cover;
    }

    private static Set<Character> findLandmarks(List<GestureTrace> traces) {
        Set<Character> landmarks = new HashSet<>();
        for (GestureTrace trace : traces) {
            for (GestureKey key : trace.getKeys()) {
                if (key.landmark) {
                    landmarks.add(Character.valueOf(key.key));
                }
            }
        }
        return landmarks;
    }

    private static MetaKey[] prepareKeys(List<GestureTrace> traces) {
        Set<Character> endpointCover = findEndpointCover(traces);
        Set<Character> traceCover = findTracesCover(traces);
        MetaKey[] keys = new MetaKey[ASCII_SIZE];
        GestureTrace t0 = traces.get(0);
        GestureKey k0 = t0.getKeys().get(0);
        Set<Character> startCover = k0.neighbors.keySet();
        for (char c = 0; c < keys.length; c++) {
            keys[c] = traceCover.contains(c)
                    ? new MetaKey(c, startCover.contains(c), endpointCover.contains(c))
                    : new MetaKey(c);
        }
        for (GestureTrace trace : traces) {
            for (GestureKey tk : trace.getKeys()) {
                if (tk.landmark) {
                    Iterator<Character> it = tk.neighbors.keySet().iterator();
                    while (it.hasNext()) {
                        char nb = it.next().charValue();
                        keys[nb].landmark_table[tk.key] = true;
                    }
                }
            }
        }
        for (MetaKey key : keys) {
            if (key.isCover) {
                key.computeTables();
            }
        }
        return keys;
    }

    private boolean popEarliestTrace(int traceIndex, Stack stack) {
        if (traceIndex >= this.mTraces.length) {
            return false;
        }
        if (stack.size0 == 0) {
            return true;
        }
        long end = stack.traces0[0].getEndTime();
        for (int i = 1; i < stack.size0; i++) {
            if (stack.traces0[i].getEndTime() < end) {
                end = stack.traces0[i].getEndTime();
            }
        }
        if (this.mTraces[traceIndex].getStartTime() <= end) {
            return true;
        }
        for (int i2 = 0; i2 < stack.size0; i2++) {
            GestureTrace trace = stack.traces0[i2];
            if (trace.getEndTime() == end && stack.indexes0[i2] + 1 >= trace.keys.length) {
                stack.pop(i2);
                return popEarliestTrace(traceIndex, stack);
            }
        }
        return false;
    }

    public float match3(byte[] word, int start, int end, int traceIndex, int depth) {
        Stack stack = this.mStack[depth];
        if (start >= end) {
            if (traceIndex < this.mTraces.length) {
                return 1024.0f;
            }
            for (int i = 0; i < stack.size0; i++) {
                if (stack.traces0[i].keys.length > stack.indexes0[i] + 1) {
                    return 1024.0f;
                }
            }
            this.mLens[depth] = 0;
            return 0.0f;
        }
        byte c = word[start];
        float score = 1024.0f;
        for (int i2 = 0; i2 < stack.size0; i2++) {
            GestureTrace trace = stack.traces0[i2];
            if (trace.cover[c]) {
                int offset = c == stack.chars0[i2] ? 0 : 1;
                int loopend = offset > 0 ? trace.keys.length : stack.indexes0[i2] + 1;
                int j = stack.indexes0[i2] + offset;
                while (j < loopend) {
                    GestureKey key = trace.keys[j];
                    float distance = key.neighborDistances[c];
                    if (distance >= 0.0f) {
                        Stack stack0 = this.mStack[depth + 1];
                        stack0.copyFrom(stack);
                        stack0.indexes0[i2] = j;
                        stack0.chars0[i2] = c;
                        float score0 = match3(word, start + 1, end, traceIndex, depth + 1);
                        if (score0 != 1024.0f) {
                            int leno = j > stack.indexes0[i2] ? 1 : 0;
                            if (leno == 1) {
                                score0 += distance;
                            }
                            if (score0 < score) {
                                score = score0;
                                int pos = depth * WORD_LENGTH_MAX;
                                if (leno == 1) {
                                    this.mDists[pos] = distance;
                                    this.mTags[pos] = trace.getTag();
                                    this.mTKeys[pos] = j;
                                }
                                int len = this.mLens[depth + 1];
                                this.mLens[depth] = len + leno;
                                System.arraycopy(this.mDists, pos + WORD_LENGTH_MAX, this.mDists, pos + leno, len);
                                System.arraycopy(this.mTags, pos + WORD_LENGTH_MAX, this.mTags, pos + leno, len);
                                System.arraycopy(this.mTKeys, pos + WORD_LENGTH_MAX, this.mTKeys, pos + leno, len);
                            }
                        }
                    }
                    if (key.landmark && j > stack.indexes0[i2]) {
                        break;
                    }
                    j++;
                }
            }
        }
        if (popEarliestTrace(traceIndex, stack)) {
            GestureTrace trace2 = this.mTraces[traceIndex];
            float distance2 = trace2.keys[0].neighborDistances[c];
            if (distance2 >= 0.0f) {
                this.mStack[depth + 1].copyFrom(stack);
                this.mStack[depth + 1].append(trace2, 0, c);
                float score1 = match3(word, start + 1, end, traceIndex + 1, depth + 1);
                if (score1 != 1024.0f) {
                    float score2 = score1 + distance2;
                    if (score2 < score) {
                        int pos2 = depth * WORD_LENGTH_MAX;
                        this.mDists[pos2] = distance2;
                        this.mTags[pos2] = trace2.getTag();
                        this.mTKeys[pos2] = 0;
                        int len2 = this.mLens[depth + 1];
                        this.mLens[depth] = len2 + 1;
                        System.arraycopy(this.mDists, pos2 + WORD_LENGTH_MAX, this.mDists, pos2 + 1, len2);
                        System.arraycopy(this.mTags, pos2 + WORD_LENGTH_MAX, this.mTags, pos2 + 1, len2);
                        System.arraycopy(this.mTKeys, pos2 + WORD_LENGTH_MAX, this.mTKeys, pos2 + 1, len2);
                        return score2;
                    }
                    return score;
                }
                return score;
            }
            return score;
        }
        return score;
    }

    public int getMatchLength() {
        return this.mLens[0];
    }

    public boolean isOrdered() {
        int len;
        if (this.mTraces.length == 1 || (len = this.mLens[0]) == 0) {
            return true;
        }
        GestureTrace t = this.mTraces[0];
        long ts = 0;
        for (int i = 0; i < len; i++) {
            int tag = this.mTags[i];
            for (int j = 0; t.getTag() != tag && j < this.mTraces.length; j++) {
                t = this.mTraces[j];
            }
            GestureKey tk = t.keys[this.mTKeys[i]];
            if (tk.timestamp < ts) {
                return false;
            }
            ts = tk.timestamp;
        }
        return true;
    }

    public float getLengthRatio() {
        float l0 = 0.0f;
        float l = 0.0f;
        int len = this.mLens[0];
        for (GestureTrace t : this.mTraces) {
            l0 += t.getPathLength();
            int tag = t.getTag();
            List<GesturePoint> points = t.getPath();
            int i = 0;
            while (i < len) {
                if (tag == this.mTags[i]) {
                    GestureKey tk0 = t.keys[this.mTKeys[i]];
                    GesturePoint p0 = points.get(tk0.index);
                    i++;
                    while (i < len) {
                        if (tag == this.mTags[i]) {
                            GestureKey tk1 = t.keys[this.mTKeys[i]];
                            GesturePoint p1 = points.get(tk1.index);
                            l += ReferenceUtil.distance(p0, p1);
                            p0 = p1;
                        }
                        i++;
                    }
                }
                i++;
            }
        }
        if (l0 == 0.0f || l == 0.0f) {
            return 1.0f;
        }
        return l0 / l;
    }
}
