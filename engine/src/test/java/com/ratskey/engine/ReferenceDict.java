package com.ratskey.engine;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;

/* JADX INFO: loaded from: classes.dex */
public class ReferenceDict {
    public static final byte[] LATIN_MAP = {97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 0, 0, 0, 0, 0, 0, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111, 112, 113, 114, 115, 116, 117, 118, 119, 120, 121, 122, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 97, 97, 97, 97, 97, 97, 0, 99, 101, 101, 101, 101, 105, 105, 105, 105, 0, 110, 111, 111, 111, 111, 111, 0, 0, 117, 117, 117, 117, 121, 0, 115, 97, 97, 97, 97, 97, 97, 0, 99, 101, 101, 101, 101, 105, 105, 105, 105, 0, 110, 111, 111, 111, 111, 111, 0, 0, 117, 117, 117, 117, 121, 0, 121, 97, 97, 97, 97, 97, 97, 99, 99, 99, 99, 99, 99, 99, 99, 100, 100, 0, 0, 101, 101, 101, 101, 101, 101, 101, 101, 101, 101, 103, 103, 103, 103, 103, 103, 103, 103, 104, 104, 0, 0, 105, 105, 105, 105, 105, 105, 105, 105, 105, 0, 0, 0, 106, 106, 107, 107, 0, 108, 108, 108, 108, 108, 108, 0, 0, 0, 0, 110, 110, 110, 110, 110, 110, 0, 0, 0, 111, 111, 111, 111, 111, 111, 0, 0, 114, 114, 114, 114, 114, 114, 115, 115, 115, 115, 115, 115, 115, 115, 116, 116, 116, 116, 0, 0, 117, 117, 117, 117, 117, 117, 117, 117, 117, 117, 117, 117, 119, 119, 121, 121, 121, 122, 122, 122, 122, 122, 122, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 111, 111, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 117, 117, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 97, 97, 105, 105, 111, 111, 117, 117, 117, 117, 117, 117, 117, 117, 117, 117, 0, 97, 97, 97, 97, 0, 0, 0, 0, 103, 103, 107, 107, 111, 111, 111, 111, 0, 0, 106, 0, 0, 0, 103, 103, 0, 0, 110, 110, 97, 97, 0, 0, 0, 0, 97, 97, 97, 97, 101, 101, 101, 101, 105, 105, 105, 105, 111, 111, 111, 111, 114, 114, 114, 114, 117, 117, 117, 117, 115, 115, 116, 116, 0, 0, 104, 104, 0, 0, 0, 0, 0, 0, 97, 97, 101, 101, 111, 111, 111, 111, 111, 111, 111, 111, 121, 121};
    public static final int LATIN_OFFSET = 65;
    ReferenceConfig mConfig;
    public byte[] mEndsN;
    public int[] mIndex;
    public int[] mIndexN;
    public byte[] mStartsN;
    public char[] mWords;
    public byte[] mWordsN;
    public volatile boolean loaded = false;
    public volatile boolean stop = false;

    protected ReferenceDict(ReferenceConfig config) {
        this.mConfig = config;
    }

    public ReferenceDict(final InputStream stream, final ReferenceConfig config) throws IOException {
        this.mConfig = config;
        String text = new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        int lines = (int)text.chars().filter(c -> c == '\n').count();
        if (!text.isEmpty() && !text.endsWith("\n")) lines++;
        this.loaded = readDictionary(new java.io.StringReader(text), config, lines, text.length());
    }

    protected boolean readDictionary(Reader reader, ReferenceConfig config, int length, int size) throws IOException {
        int i1;
        int w1;
        int offset = 65;
        byte[] map = LATIN_MAP;
        if (config.map != null) {
            offset = config.offset;
            map = config.map;
        }
        int mapEnd = offset + map.length;
        char[] words = new char[size];
        int[] index = new int[length + 1];
        byte[] wordsN = new byte[size];
        int[] indexN = new int[length + 1];
        int w2 = 0;
        byte[] endsN = new byte[length];
        byte[] startsN = new byte[length];
        boolean start = true;
        int i0 = 0 + 1;
        index[0] = 0;
        int i2 = 0 + 1;
        indexN[0] = 0;
        int pos = 0;
        int i3 = i2;
        while (true) {
            int i4 = i0;
            if (pos < size) {
                int len = reader.read(words, pos, size - pos);
                if (len < 0) {
                    break;
                }
                int end = pos + len;
                int w0 = pos;
                while (true) {
                    i1 = i3;
                    w1 = w2;
                    i0 = i4;
                    if (w0 >= end) {
                        break;
                    }
                    char c = words[w0];
                    if (c == '\n') {
                        if (this.stop) {
                            return false;
                        }
                        if (start) {
                            startsN[i1 - 1] = 0;
                            endsN[i1 - 1] = 0;
                        }
                        i4 = i0 + 1;
                        index[i0] = w0 + 1;
                        w2 = w1 + 1;
                        wordsN[w1] = 10;
                        i3 = i1 + 1;
                        indexN[i1] = w2;
                        start = true;
                    } else if (c < offset) {
                        i3 = i1;
                        w2 = w1;
                        i4 = i0;
                    } else if (c >= mapEnd) {
                        i3 = i1;
                        w2 = w1;
                        i4 = i0;
                    } else {
                        byte code0 = map[c - offset];
                        if (code0 <= 0) {
                            i3 = i1;
                            w2 = w1;
                            i4 = i0;
                        } else {
                            w2 = w1 + 1;
                            wordsN[w1] = code0;
                            endsN[i1 - 1] = code0;
                            if (start) {
                                start = false;
                                startsN[i1 - 1] = code0;
                            }
                            i3 = i1;
                            i4 = i0;
                        }
                    }
                    w0++;
                }
                pos += len;
                i3 = i1;
                w2 = w1;
            } else {
                break;
            }
        }
        this.mWords = words;
        this.mIndex = index;
        this.mWordsN = wordsN;
        this.mIndexN = indexN;
        this.mStartsN = startsN;
        this.mEndsN = endsN;
        if (this.stop) {
            clean();
            return false;
        }
        return true;
    }

    public void clean() {
        this.stop = true;
        this.mWords = null;
        this.mIndex = null;
        this.mWordsN = null;
        this.mIndexN = null;
        this.mStartsN = null;
        this.mEndsN = null;
    }

    public String word(int index) {
        return String.valueOf(this.mWords, this.mIndex[index], wordLength(index));
    }

    private int wordLength(int index) {
        return (this.mIndex[index + 1] - 1) - this.mIndex[index];
    }

    public int length() {
        return this.mIndex.length - 1;
    }

    public String mapWord(String word) {
        int offset = 65;
        byte[] map = LATIN_MAP;
        if (this.mConfig.map != null) {
            offset = this.mConfig.offset;
            map = this.mConfig.map;
        }
        int mapEnd = offset + map.length;
        StringBuilder sb = new StringBuilder();
        for (char c : word.toCharArray()) {
            if (c >= offset && c < mapEnd) {
                byte code0 = map[c - offset];
                if (code0 > 0) {
                    sb.append((char) code0);
                }
            }
        }
        return sb.toString();
    }
}

final class ReferenceContext {}
final class ReferenceConfig {
    final CharacterMapping mapping;
    final java.util.Map<Character,String> prefix;
    byte[] map;
    int offset;
    String code="en";
    ReferenceConfig(CharacterMapping mapping, java.util.Map<Character,String> prefix) { this.mapping=mapping;this.prefix=prefix; }
    ReferenceConfig(CharacterMapping mapping, java.util.Map<Character,String> prefix, int offset, String tokens) {
        this(mapping,prefix);this.offset=offset;
        this.map=new byte[tokens.length()];
        for(int i=0;i<tokens.length();i++) this.map[i]=(byte)(tokens.charAt(i)=='_'?0:tokens.charAt(i));
    }
}
final class ReferenceUserDict extends ReferenceDict {
    ReferenceUserDict(ReferenceContext context, ReferenceConfig config) { super(config); loaded=false; }
    void write(String word,String language){}
}
record ReferenceCompletion(long id,int position,String text) {}
