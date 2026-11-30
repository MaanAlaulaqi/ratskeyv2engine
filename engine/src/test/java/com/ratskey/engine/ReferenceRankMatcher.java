package com.ratskey.engine;
import java.util.*;
final class ReferenceRankMatcher {
    final LegacyMatcher matcher;
    final LegacyMatcher.MetaKey[] mKeys;
    ReferenceRankMatcher(List<LegacyTrace> traces) {
        traces.sort((a,b)->(int)(a.getStartTime()-b.getStartTime()));
        matcher=new LegacyMatcher(new ArrayList<>(traces.stream().map(ReferenceRankMatcher::snapshot).toList()));
        mKeys=matcher.mKeys;
    }
    int matchWord(byte[] word,int start,int end,int rank){return matcher.matchWord(word,start,end,rank);}
    void logCounters(){matcher.logCounters();}
    static GestureTrace snapshot(LegacyTrace trace) {
        var keys=Arrays.stream(trace.keys).map(k->new GestureKey(k.key,k.index,k.landmark,k.timestamp,k.neighbors,k.neighbor_table)).toArray(GestureKey[]::new);
        var path=trace.getPath().stream().map(p->new GesturePoint(p.x,p.y)).toList();
        return new GestureTrace(trace.getTag(),trace.getStartTime(),trace.getEndTime(),trace.mPathLength,path,keys,trace.cover_table,trace.isCapitalStart(),trace.isCapitalEnd(),trace.keys[0].explicit);
    }
}
