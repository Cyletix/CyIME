import com.kingzcheung.xime.rime.RimeEngine;
import java.io.PrintStream;
import java.nio.file.*;
import java.util.*;

/**
 * 每个键要多久：每行一串键，打 ROUNDS 遍，每个键取最快的一遍（机器忙的时候也比得出来）。由 key_time_check.py 调用。
 *   KeyTimeProbe LIB USER SCHEMA INPUTS OUT ROUNDS     OUT 每行：键 <TAB> 逐键微秒
 * 一个键 = 送进引擎 + 取候选栏那一页（20 个），和应用每键做的一样。只打不上屏，不学习。
 */
public final class KeyTimeProbe {
  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    RimeEngine e = new RimeEngine();
    String schema = a[2];
    boolean t9 = schema.equals("t9_pinyin");
    int rounds = Integer.parseInt(a[5]);
    e.nativeInitialize(a[1], a[1]);
    if (!e.nativeCreateSession() || !e.nativeSwitchSchema(schema)) throw new Exception("session");
    e.nativeSetOption("ascii_mode", false);
    for (int i = 0; i < 3; i++) { type(e, t9, t9 ? "966636724686782542" : "womenjintianqunali", null); Thread.sleep(1500); }
    try (PrintStream out = new PrintStream(a[4], "UTF-8")) {
      for (String keys : Files.readAllLines(Paths.get(a[3]))) {
        long[] best = new long[keys.length()];
        Arrays.fill(best, Long.MAX_VALUE);
        for (int i = 0; i < rounds; i++) type(e, t9, keys, best);
        StringBuilder row = new StringBuilder(keys).append('\t');
        for (long t : best) row.append(t / 1000).append(' ');
        out.println(row.toString().trim());
      }
    }
    e.nativeDestroy();
  }

  static void type(RimeEngine e, boolean t9, String keys, long[] best) {
    e.nativeSetT9LeftContext("");
    for (int i = 0; i < keys.length(); i++) {
      long t = System.nanoTime();
      e.nativeProcessKey(keys.charAt(i), 0);
      if (t9) e.nativeT9FlushRimeInput();
      e.nativeInspectCandidates(20);
      if (best != null) best[i] = Math.min(best[i], System.nanoTime() - t);
    }
    if (t9) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); }
    e.nativeSetInput("");
  }
}
