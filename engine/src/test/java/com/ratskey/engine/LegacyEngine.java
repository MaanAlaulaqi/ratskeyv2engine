package com.ratskey.engine;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;

/* JADX INFO: loaded from: classes.dex */
public class LegacyEngine {
    private static final int MAX_COMBOS = 3;
    private static final int MAX_COMPLETIONS = 16;
    private ReferenceDict mDict;
    private ReferenceUserDict mUserDict;
    private boolean mForceLower = false;
    public String wordFound = null;

    private enum Capital {
        None,
        First,
        All;

        /* JADX INFO: renamed from: values, reason: to resolve conflict with enum method */
        public static Capital[] valuesCustom() {
            Capital[] capitalArrValuesCustom = values();
            int length = capitalArrValuesCustom.length;
            Capital[] capitalArr = new Capital[length];
            System.arraycopy(capitalArrValuesCustom, 0, capitalArr, 0, length);
            return capitalArr;
        }
    }

    public static class Result implements Comparable<Result> {
        public int index;
        public String prefix;
        public int rankScore;
        public int score;
        public String word;

        public Result(int score, int rankScore, String word, int index, String prefix) {
            this.score = score;
            this.rankScore = rankScore;
            this.index = index;
            this.word = word;
            this.prefix = prefix;
        }

        @Override // java.lang.Comparable
        public int compareTo(Result another) {
            if (this.score != another.score) {
                return another.score - this.score;
            }
            if (this.index != another.index) {
                return this.index - another.index;
            }
            return this.word.compareTo(another.word);
        }
    }

    LegacyEngine(ReferenceContext context, InputStream words, ReferenceConfig config) throws IOException {
        this.mDict = new ReferenceDict(words, config);
        this.mUserDict = new ReferenceUserDict(context, config);
    }

    public void addWord(ReferenceContext context, ReferenceConfig config, String word) {
        if (this.mUserDict != null && !this.mUserDict.stop) {
            this.mUserDict.write(word, config.code);
            this.mUserDict = new ReferenceUserDict(context, config);
        }
    }

    LegacyTrace traceForTypedLetter(ReferenceKeyboard keyboard, char c, long time) {
        return mDict == null ? null : LegacyTrace.createTraceForKey(time, keyboard, c, mDict);
    }

    public void updateUserDictionary(ReferenceContext context, ReferenceConfig config) {
        this.mUserDict = new ReferenceUserDict(context, config);
    }

    public void clean() {
        if (this.mDict != null) {
            this.mDict.clean();
            this.mDict = null;
        }
        if (this.mUserDict != null) {
            this.mUserDict.clean();
            this.mUserDict = null;
        }
    }

    private Capital getCapitalization(List<LegacyTrace> traces) {
        if (traces.size() == 0) {
            return Capital.None;
        }
        if (!traces.get(0).isCapitalStart()) {
            return Capital.None;
        }
        for (LegacyTrace t : traces) {
            if (!t.isCapitalEnd()) {
                return Capital.First;
            }
        }
        return Capital.All;
    }

    private Map<Integer, Character> getExplicitKeys(List<LegacyTrace> traces) {
        Map<Integer, Character> keys = new HashMap<>();
        int i = 0;
        for (LegacyTrace t : traces) {
            if (t.getKeys().size() > 1) {
                break;
            }
            if (!t.invalidated()) {
                char explicit = t.getKeys().get(0).explicit;
                if (explicit != 0) {
                    keys.put(Integer.valueOf(i), Character.valueOf(explicit));
                }
                i++;
            }
        }
        if (keys.size() == 0) {
            return null;
        }
        return keys;
    }

    public ReferenceCompletion[] correct(List<LegacyTrace> traces, ReferenceConfig config, ReferenceKeyboard keyboard, String word0, String prefix) {
        this.mForceLower = false;
        SortedSet<Result> results = correct_(traces, config, keyboard, word0, prefix);
        return results2Completions(results);
    }

    private SortedSet<Result> correct_(List<LegacyTrace> traces, ReferenceConfig config, ReferenceKeyboard keyboard, String word0, String prefix) {
        if (this.mDict == null || !this.mDict.loaded || this.mDict.stop || traces.size() == 0) {
            return null;
        }
        long t0 = traces.get(0).getStartTime();
        for (int i = prefix.length() - 1; i >= 0; i--) {
            LegacyTrace trace = LegacyTrace.createTraceForKey((t0 - 1000) + ((long) (i * 10)), keyboard, prefix.charAt(i), this.mDict);
            if (trace != null) {
                traces.add(0, trace);
            }
        }
        SortedSet<Result> results0 = analyze_(traces, config, word0, false);
        SortedSet<Result> results1 = processResults(results0, traces);
        if (results1 == null) {
            results1 = new TreeSet<>();
        }
        if (results1.size() > 0) {
            return processResults2(results1, word0);
        }
        int start = Math.max(1, prefix == null ? 0 : prefix.length());
        for (int i2 = start; i2 < traces.size() - 1; i2++) {
            LegacyTrace t = traces.get(i2);
            char c = t.keys[0].key;
            if ("cvbn".indexOf(c) != -1) {
                ReferenceKeyboard.Key k = t.getCharKey(Character.valueOf(c));
                int ky = k.y + ((k.height * 2) / MAX_COMBOS);
                int py = t.getPath().get(0).y;
                if (ky < py && i2 + 1 < word0.length()) {
                    results1.addAll(correctSplit(traces, config, keyboard, word0, i2));
                }
            }
        }
        return results1;
    }

    public SortedSet<Result> correctSplit(List<LegacyTrace> traces, ReferenceConfig config, ReferenceKeyboard keyboard, String word0, int split) {
        SortedSet<Result> results1;
        SortedSet<Result> results2 = new TreeSet<>();
        SortedSet<Result> results0 = correct_(traces.subList(0, split), config, keyboard, word0.substring(0, split), "");
        if (results0 != null && results0.size() != 0 && (results1 = correct_(traces.subList(split + 1, traces.size()), config, keyboard, word0.substring(split + 1), "")) != null && results1.size() != 0) {
            int i = Math.min(results0.size(), MAX_COMBOS);
            for (Result r0 : results0) {
                i--;
                if (i <= 0) {
                    break;
                }
                int j = Math.min(results1.size(), MAX_COMBOS);
                for (Result r1 : results1) {
                    int j2 = j - 1;
                    if (j <= 0) {
                        break;
                    }
                    String word = String.valueOf(r0.word) + " " + r1.word;
                    double score = (((double) r0.score) / 1.0E8d) * ((double) r1.score);
                    Result r = new Result((int) score, r0.rankScore, word, r0.index, r0.prefix);
                    results2.add(r);
                    j = j2;
                }
            }
        }
        return results2;
    }

    private static int findNonLetter(String word) {
        if (word == null) {
            return -1;
        }
        int l = word.length();
        for (int i = 0; i < l; i++) {
            if (!Character.isLetter(word.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private boolean canSplitDoubleTap(List<LegacyTrace> traces) {
        if (traces == null || traces.size() < MAX_COMBOS) {
            return false;
        }
        LegacyTrace t0 = traces.get(0);
        LegacyTrace t1 = traces.get(1);
        if (t0.isSweep() || t1.isSweep()) {
            return false;
        }
        LegacyTrace t2 = traces.get(2);
        if (t0.getEndTime() > t2.getStartTime() || t1.getEndTime() > t2.getStartTime()) {
            return false;
        }
        if (t2.isSweep()) {
            return true;
        }
        if (traces.size() == MAX_COMBOS) {
            return false;
        }
        LegacyTrace t3 = traces.get(MAX_COMBOS);
        return t2.getEndTime() > t3.getStartTime();
    }

    public ReferenceCompletion[] analyze(List<LegacyTrace> traces, ReferenceConfig config, boolean forceLower) {
        this.mForceLower = forceLower;
        SortedSet<Result> results0 = analyze2(traces, config);
        SortedSet<Result> results = processResults(results0, traces);
        return results2Completions(results);
    }

    public SortedSet<Result> analyze2(List<LegacyTrace> traces, ReferenceConfig config) {
        SortedSet<Result> results = analyze_(traces, config, null, true);
        if (!canSplitDoubleTap(traces)) {
            return results;
        }
        SortedSet<Result> results0 = analyze_(traces.subList(0, 2), config, null, false);
        if (results0 == null || results0.size() == 0) {
            return results;
        }
        SortedSet<Result> results1 = analyze_(traces.subList(2, traces.size()), config, null, false);
        if (results1 == null || results1.size() == 0) {
            return results;
        }
        if (results == null) {
            results = new TreeSet<>();
        }
        int i = Math.min(results0.size(), MAX_COMBOS);
        for (Result r0 : results0) {
            i--;
            if (i <= 0) {
                break;
            }
            int j = Math.min(results1.size(), MAX_COMBOS);
            for (Result r1 : results1) {
                int j2 = j - 1;
                if (j <= 0) {
                    break;
                }
                String word = String.valueOf(r0.word) + " " + r1.word;
                double score = (((double) r0.score) / 1.0E8d) * ((double) r1.score);
                Result r = new Result((int) score, r0.rankScore, word, r0.index, r0.prefix);
                results.add(r);
                j = j2;
            }
        }
        return results;
    }

    public SortedSet<Result> analyze_(List<LegacyTrace> traces, ReferenceConfig config, String word0, boolean split) {
        SortedSet<Result> results = null;
        this.wordFound = null;
        if (this.mDict != null && this.mDict.loaded && !this.mDict.stop && traces.size() != 0) {
            results = processDict(this.mDict, traces, config, 0, word0, split);
            if (this.mUserDict != null && this.mUserDict.loaded && !this.mUserDict.stop) {
                results.addAll(processDict(this.mUserDict, traces, config, 1000, word0, split));
            }
        }
        return results;
    }

    private SortedSet<Result> processResults(SortedSet<Result> results, List<LegacyTrace> traces) {
        if (results == null) {
            return null;
        }
        Map<Integer, Character> explicits = getExplicitKeys(traces);
        Capital capital = getCapitalization(traces);
        SortedSet<Result> results0 = new TreeSet<>();
        int combos = 0;
        for (Result result : results) {
            if (results0.size() < MAX_COMPLETIONS) {
                String word = result.word;
                if (result.prefix.length() > 0) {
                    int combos2 = combos + 1;
                    if (combos >= MAX_COMBOS) {
                        combos = combos2;
                        continue;
                    } else {
                        word = String.valueOf(String.valueOf(result.prefix)) + word;
                        combos = combos2;
                    }
                }
                if (this.mForceLower) {
                    word = word.toLowerCase();
                } else if (capital == Capital.All) {
                    word = word.toUpperCase();
                } else if (capital == Capital.First) {
                    word = String.valueOf(word.substring(0, 1).toUpperCase()) + word.substring(1);
                }
                result.word = word;
                if (explicits != null) {
                    boolean skip = false;
                    Iterator<Integer> it = explicits.keySet().iterator();
                    while (it.hasNext()) {
                        int i = it.next().intValue();
                        if (i >= word.length() || Character.toLowerCase(word.charAt(i)) != explicits.get(Integer.valueOf(i)).charValue()) {
                            skip = true;
                            break;
                        }
                    }
                    if (skip) {
                        continue;
                    }
                }
                results0.add(result);
            } else {
                return results0;
            }
        }
        return results0;
    }

    private SortedSet<Result> processResults2(SortedSet<Result> results, String word0) {
        if (results == null) {
            return null;
        }
        int nl0 = findNonLetter(word0);
        int l0 = word0.length();
        char c0 = nl0 >= 0 ? word0.charAt(nl0) : (char) 0;
        int promote = 2;
        SortedSet<Result> results0 = new TreeSet<>();
        for (Result result : results) {
            if (nl0 >= 0) {
                int nl = findNonLetter(result.word);
                if (nl0 != nl || c0 != result.word.charAt(nl)) {
                    result.score /= 1000;
                }
            } else if (promote > 0 && l0 == result.word.length() && findNonLetter(result.word) < 0) {
                promote--;
                result.score *= 10;
            }
            results0.add(result);
            if (results0.size() > 50) {
                return results0;
            }
        }
        return results0;
    }

    private ReferenceCompletion[] results2Completions(SortedSet<Result> results) {
        if (results == null || results.size() == 0) {
            return null;
        }
        List<ReferenceCompletion> completions = new ArrayList<>();
        for (Result result : results) {
            if (completions.size() >= MAX_COMPLETIONS) {
                break;
            }
            completions.add(new ReferenceCompletion(result.index, completions.size(), result.word));
        }
        if (completions.size() != 0) {
            return (ReferenceCompletion[]) completions.toArray(new ReferenceCompletion[completions.size()]);
        }
        return null;
    }

    public void setPersonalWordsForTest(java.util.List<String> words, ReferenceConfig config) throws java.io.IOException {
        String source = String.join("\n",words) + "\n";
        this.mUserDict = new ReferenceUserDict(new ReferenceContext(),config);
        this.mUserDict.loaded = this.mUserDict.readDictionary(new java.io.StringReader(source),config,words.size(),source.length());
    }

    // Test-only accessor: expose the very same ranked objects used for completions.
    public java.util.SortedSet<Result> ranked(java.util.List<LegacyTrace> traces, ReferenceConfig config, boolean forceLower) {
        this.mForceLower = forceLower;
        return processResults(analyze2(traces,config),traces);
    }

    public java.util.SortedSet<Result> correctedRanked(java.util.List<LegacyTrace> traces, ReferenceConfig config, ReferenceKeyboard keyboard, String word, String prefix) {
        this.mForceLower = false;
        return correct_(traces,config,keyboard,word,prefix);
    }

    // Reconstructed from LegacyEngine.smali processDict; see evidence/PORTING-NOTES.md.
    private SortedSet<Result> processDict(ReferenceDict dict, List<LegacyTrace> traces, ReferenceConfig config, int offset, String word0, boolean split) {
        SortedSet<Result> results = new TreeSet<>();
        ReferenceRankMatcher matcher = new ReferenceRankMatcher(traces);
        ReferenceRankMatcher matcher0 = null;
        String prefix = "";
        if (split && traces.size() > 1) {
            LegacyTrace t0 = traces.get(0);
            LegacyTrace t1 = traces.get(1);
            List<LegacyTrace.TraceKey> keys0 = traces.get(0).getKeys();
            if (keys0.size() == 1 && t0.getEndTime() < t1.getStartTime()) {
                LegacyTrace.TraceKey tk = keys0.get(0);
                char key = tk.explicit == 0 ? tk.key : tk.explicit;
                if (config.prefix.containsKey(Character.valueOf(key))) {
                    prefix = config.prefix.get(Character.valueOf(key));
                    matcher0 = new ReferenceRankMatcher(traces.subList(1, traces.size()));
                }
            }
        }
        int length = dict.length();
        byte[] word = dict.mWordsN;
        byte[] starts = dict.mStartsN;
        byte[] ends = dict.mEndsN;
        for (int i = 0; i < length; i++) {
            if (matcher.mKeys[starts[i]].isStart && matcher.mKeys[ends[i]].isEnd) {
                int start = dict.mIndexN[i];
                int end = dict.mIndexN[i + 1] - 1;
                int score = matcher.matchWord(word, start, end, i + offset);
                if (score != -1000000) {
                    String word1 = dict.word(i);
                    results.add(new Result(score, 0, word1, i, ""));
                    if (this.wordFound == null && word0 != null && word0.equalsIgnoreCase(word1)) {
                        this.wordFound = word1;
                    }
                    if (results.size() > 200) {
                        break;
                    }
                }
            }
            if (matcher0 != null && matcher0.mKeys[starts[i]].isStart && matcher0.mKeys[ends[i]].isEnd) {
                int start = dict.mIndexN[i];
                int end = dict.mIndexN[i + 1] - 1;
                int score = matcher0.matchWord(word, start, end, i + offset);
                if (score != -1000000) {
                    String word1 = dict.word(i);
                    results.add(new Result(score, 0, word1, i, prefix));
                    if (this.wordFound == null && word0 != null && word0.equalsIgnoreCase(word1)) {
                        this.wordFound = word1;
                    }
                    if (results.size() > 200) {
                        break;
                    }
                }
            }
        }
        matcher.logCounters();
        if (matcher0 != null) {
            matcher0.logCounters();
        }
        return results;
    }
}
