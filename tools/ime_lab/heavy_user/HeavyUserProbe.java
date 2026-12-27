import com.kingzcheung.xime.rime.RimeEngine;
import java.io.*; import java.nio.file.*; import java.util.*;
/**
 * 用了很久的人：逐键耗时、停一下等多久、首选对不对。由 heavy_user.py 调用。
 *   HeavyUserProbe LIB USER SCHEMA CASES OUT           量一遍；CASES 是 public_eval 的题（id half group text pinyin …）
 *   HeavyUserProbe LIB USER x x x SNAPSHOT.userdb.txt  把造好的词典装进 USER（一份用过就丢的用户目录）
 * -Dcommit=true：每句选上屏（会学进去）。-Dhash=true：每个键、停一下以后的前 300 个候选记成指纹，两版引擎比得出差在哪个键
 * （「时间、日期」候选每次都不同，不算）。OUT 每行：id 句子 名次 停后首选 停前首选 停一下微秒 上屏微秒 逐键微秒 指纹。
 */
public final class HeavyUserProbe {
  static final boolean H=Boolean.getBoolean("hash"); static StringBuilder hs=new StringBuilder(); static String[][] ALL;
  static String hash(String[][] r) { int h=r.length; for (String[] x : r) h=h*31+Arrays.toString(x).hashCode(); return Integer.toHexString(h); }
  static long rss() throws Exception { for (String l : Files.readAllLines(Paths.get("/proc/self/status"))) if (l.startsWith("RssAnon")) return Long.parseLong(l.replaceAll("\\D+","")); return 0; }
  static String keys(String s, String py) {
    String p="qwQerEtyTuiUopOasAdfDghGjkJzxZcvCbnB"; StringBuilder b=new StringBuilder();
    for (char c : py.replace("'","").toCharArray()) { if (s.equals("rime_ice")) {b.append(c);continue;}
      if (s.equals("t9_pinyin")) { b.append("22233344455566677778889999".charAt(c-'a')); continue; }
      int at=p.indexOf(c); b.append(at<0?c:p.charAt(at-at%3+2)); }
    return b.toString(); }
  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]); RimeEngine e=new RimeEngine(); String s=a[2]; boolean t9=s.equals("t9_pinyin");
    long t0=System.nanoTime(); e.nativeInitialize(a[1],a[1]);
    if (a.length>5) { long[] r=e.nativeHostRestoreUserDict(a[5],"rime_ice"); if (r==null||r[0]<=0) throw new Exception("restore"); System.err.println("restore "+Arrays.toString(r)+" "+(System.nanoTime()-t0)/1000000+"ms"); e.nativeDestroy(); return; }
    long t1=System.nanoTime();
    if (!e.nativeCreateSession()||!e.nativeSwitchSchema(s)) throw new Exception("session");
    long t2=System.nanoTime(); System.err.println("init_ms="+(t1-t0)/1000000+" session_ms="+(t2-t1)/1000000+" rssanon_kb="+rss());
    e.nativeSetOption("ascii_mode",false); e.nativeSetOption("full_shape",false);
    boolean commit=Boolean.getBoolean("commit"); PrintStream o=new PrintStream(a[4],"UTF-8");
    boolean warm=false;
    for (int round=0; round<2 && !warm; round++) { // 模型载入
      for (char c : keys(s,"wo'men'jin'tian'qu'na'li").toCharArray()) { e.nativeProcessKey(c,0); if (t9) e.nativeT9FlushRimeInput(); }
      settle(e,t9); Thread.sleep(4000); clear(e,t9); }
    int n=0;
    for (String line : Files.readAllLines(Paths.get(a[3]))) { hs.setLength(0);
      String[] f=line.split("\t"); String k=keys(s,f[4]); StringBuilder us=new StringBuilder();
      e.nativeSetT9LeftContext("");
      for (char c : k.toCharArray()) { long t=System.nanoTime(); e.nativeProcessKey(c,0); if (t9) e.nativeT9FlushRimeInput(); e.nativeInspectCandidates(20); us.append((System.nanoTime()-t)/1000).append(' '); if (H) hs.append(hash(e.nativeInspectCandidates(300))).append(' '); }
      String[][] r0=e.nativeInspectCandidates(1); String b0=r0.length>0?r0[0][0]:"";
      long t=System.nanoTime(); settle(e,t9); String[][] r=e.nativeInspectCandidates(100); if (H) ALL=e.nativeInspectCandidates(300); long pause=(System.nanoTime()-t)/1000;
      int rank=0; for (int i=0;i<r.length&&rank==0;i++) if (r[i][0].equals(f[3])) rank=i+1;
      long com=0;
      if (commit && rank>0) { t=System.nanoTime();
        if (t9) { e.nativeT9SelectCandidate(r[rank-1][1],f[3],f[3].length()); e.nativeT9FlushRimeInput(); e.nativeT9Memorize(f[3],""); }
        else { e.nativeSelectCandidateByGlobalIndex(rank-1); e.nativeCommit(); }
        com=(System.nanoTime()-t)/1000; }
      if (H) hs.append("P").append(hash(ALL));
      clear(e,t9);
      o.println(f[0]+"\t"+f[3]+"\t"+rank+"\t"+(r.length>0?r[0][0]:"")+"\t"+b0+"\t"+pause+"\t"+com+"\t"+us.toString().trim()+"\t"+hs); n++; }
    o.close(); System.err.println("n="+n+" rssanon_kb="+rss()); e.nativeDestroy(); }
  static void clear(RimeEngine e, boolean t9) { if (t9) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); } e.nativeSetInput(""); }
  static void settle(RimeEngine e, boolean t9) throws Exception { long st=System.nanoTime(); int x; while ((x=e.nativeT9RefinementState())==1 && System.nanoTime()-st<3e9) Thread.sleep(2); if (x==2) e.nativeRefineT9Sentences(); if (x!=1) e.nativeRefineOmission(); }
}
