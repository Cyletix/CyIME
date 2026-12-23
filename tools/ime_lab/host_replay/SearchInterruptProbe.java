import com.kingzcheung.xime.rime.RimeEngine;
import java.util.Arrays;

/**
 * 停顿后找整句（t9/search_lines）时来了按键：要马上收手，不能崩、不能把半截结果记下来。
 * SearchInterruptProbe LIB USER   退出码 0 = 过。用户目录是一次性的副本。
 * 九键、14 键、26 键各打一句长句，在整理开始后 1～120 毫秒的不同时刻从另一个线程知会「有键在等」：
 * 1. 收到知会到整理返回不超过 WAIT_MS（中位数）；2. 候选不空；3. 同一串键再整理一遍，和从没被打断过的一样；
 * 4. 等着上屏的整理（awaited）不被后面的键打断，结果也一样。
 */
public final class SearchInterruptProbe {
  // 两核云端机器上，不收手时（search_lines: 0，改前的样子）按键多等的中位数：14 键 176～192、26 键 81～92 毫秒。
  // 收手后 14 键 55～81（停不下来的是查词那一段）、26 键和九键 3～13。
  static final long WAIT_MS = 100;
  static RimeEngine e;
  static boolean nine;

  static void clear() { if (nine) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); } else e.nativeSetInput(""); }

  static void type(String keys) throws Exception {
    clear();
    for (char c : keys.toCharArray()) {
      if (!e.nativeProcessKey(c, 0)) throw new Exception("unhandled " + c);
      if (nine) e.nativeT9FlushRimeInput();
    }
    while (nine && e.nativeT9RefinementState() == 1) Thread.sleep(2);
  }

  static void refine() { if (nine) e.nativeRefineT9Sentences(); e.nativeRefineOmission(); }
  static String[] texts() { return Arrays.stream(e.nativeInspectCandidates(5)).map(r -> r[0]).toArray(String[]::new); }

  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    e = new RimeEngine();
    e.nativeInitialize(a[1], a[1]);
    e.nativeEnsureT9SchemaPatches("t9_pinyin");
    if (!e.nativeCreateSession()) throw new Exception("no session");
    String pinyin = "nihaozhoumojiarenxiangwaichuyouwannengfoubangwotuijianyigehaowandejingdian";
    boolean ok = true;
    for (String schema : new String[] {"t9_pinyin", "pinyin_14jian", "rime_ice"}) {
      if (!e.nativeSwitchSchema(schema)) throw new Exception("schema " + schema);
      T9MixedLearnProbe.schema = schema;
      nine = schema.equals("t9_pinyin");
      String keys = T9MixedLearnProbe.digits(pinyin);
      type(keys); refine();
      String[] whole = texts();
      long[] waits = new long[30];
      int counted = 0;
      for (int round = 0; round < waits.length; round++) {
        type(keys.substring(0, keys.length() - 1)); type(keys);  // 别的串挤一挤缓存
        final long delay = 1 + round * 3L;
        final long[] at = {0};
        Thread other = new Thread(() -> {
          try { Thread.sleep(delay); } catch (InterruptedException x) { return; }
          at[0] = System.nanoTime(); e.nativeKeyWaiting(false);
        });
        other.start(); refine();
        long done = System.nanoTime();
        other.join();
        if (done > at[0]) waits[counted++] = (done - at[0]) / 1_000_000;
        if (texts().length == 0) { System.out.println("坏：被打断后没有候选 " + schema); ok = false; }
        type(keys); refine();
        if (!Arrays.equals(whole, texts())) { System.out.println("坏：打断过以后再整理不一样 " + schema + " " + delay + " " + Arrays.toString(texts())); ok = false; }
      }
      Arrays.sort(waits, 0, counted);
      type(keys);
      e.nativeSetRefinementAwaited(true);
      Thread later = new Thread(() -> { for (int i = 0; i < 40; i++) { e.nativeKeyWaiting(false); try { Thread.sleep(3); } catch (InterruptedException x) { return; } } });
      later.start(); refine(); e.nativeSetRefinementAwaited(false); later.join();
      if (!Arrays.equals(whole, texts())) { System.out.println("坏：等着上屏的整理被后面的键打断 " + schema); ok = false; }
      long middle = counted > 0 ? waits[counted / 2] : 0, most = counted > 0 ? waits[counted - 1] : 0;
      System.out.println(schema + " 打断在整理当中 " + counted + " 次，之后多等 中位 " + middle + " 最多 " + most + " 毫秒；首选 " + whole[0]);
      if (counted < 3 || middle > WAIT_MS) { System.out.println("坏：收手太慢，或没打断到"); ok = false; }
      clear();
    }
    e.nativeDestroy();
    System.exit(ok ? 0 : 1);
  }
}
