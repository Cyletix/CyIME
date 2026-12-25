import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.util.Random;
import java.util.concurrent.locks.ReentrantLock;

/**
 * App 里不拿引擎锁就会调的那些原生函数，和正在打字、整理、换方案的引擎一起跑。单独跑只看崩不崩；
 * 配上 build_host.py --sanitize 编的引擎（memory_check.sh），用过期内存、两个线程抢同一份数据都会报出来。
 * 按键线程照 App 拿着锁打字；另外三个线程不拿锁：读写方案和 user.yaml 的设置；知会有键在等、记下上屏的字、换输入框；
 * 放掉第二个模型和模型页、简繁互转。和 RimeEngine.kt 里没有 locked / tryLocked 的调用对得上，那边改了这里要跟着改。
 * 参数：引擎库目录、部署好的用户目录（专用的拷贝）、种子、秒数。-Dconfig=false：不碰设置的读写。
 */
public final class OffLockProbe {
  static final String[] SCHEMAS = {"t9_pinyin", "rime_ice", "pinyin_14jian"};
  static final String[] BEFORE = {"我们去", "这家店的", "好的，", "周边有什么酒店呢？", "3", "她说", "妈妈来了\u001d", "\n", "推薦的菜"};
  static final ReentrantLock engine = new ReentrantLock(true);
  static volatile boolean stop;
  static volatile Throwable failed;

  interface Step { void run(Random r); }

  static Thread loop(String name, long seed, int pauseMicros, Step step) {
    Thread t = new Thread(() -> {
      Random r = new Random(seed);
      try {
        while (!stop) {
          step.run(r);
          if (pauseMicros > 0) java.util.concurrent.locks.LockSupport.parkNanos(1000L * (1 + r.nextInt(pauseMicros)));
        }
      } catch (Throwable x) { failed = x; stop = true; }
    }, name);
    t.start();
    return t;
  }

  static void clear(RimeEngine e, boolean nine) {
    if (nine) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); }
    e.nativeSetInput("");
    e.nativeCommit();
  }

  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    File user = new File(a[1]);
    long seed = Long.parseLong(a[2]);
    int seconds = Integer.parseInt(a[3]);
    RimeEngine e = new RimeEngine();
    e.nativeInitialize(user.getPath(), user.getPath());
    e.nativeEnsureT9SchemaPatches("t9_pinyin");
    if (!e.nativeCreateSession()) throw new Exception("session unavailable");
    long[] counts = new long[6];
    String opencc = new File(user, "opencc/cyime_tw2s.json").getPath();
    Thread[] threads = {
      loop("keys", seed, 0, r -> {
        String schema = SCHEMAS[r.nextInt(SCHEMAS.length)];
        boolean nine = schema.startsWith("t9");
        engine.lock();
        try { e.nativeSwitchSchema(schema); e.nativeSetOption("ascii_mode", false); clear(e, nine); }
        finally { engine.unlock(); }
        for (int i = 0; i < 40 && !stop; i++) {
          engine.lock();
          try {
            if (i % 14 == 0) { clear(e, nine); e.nativeSetT9LeftContext(BEFORE[r.nextInt(BEFORE.length)]); }
            e.nativeProcessKey(nine ? '2' + r.nextInt(8) : "aaaeeeiiiinnnoouughhsszzdjxylmwbctqrkfpv".charAt(r.nextInt(40)), 0);
            if (nine) e.nativeT9FlushRimeInput();
            e.nativeInspectCandidates(20);
            counts[0]++;
            if (r.nextInt(8) == 0) {
              if (!nine || e.nativeT9RefinementState() == 2) { if (nine) e.nativeRefineT9Sentences(); e.nativeRefineOmission(); counts[1]++; }
              String[][] rows = e.nativeInspectCandidates(20);
              if (rows.length > 0 && r.nextInt(2) == 0) {
                if (nine) { e.nativeT9SelectCandidate(rows[0][1], rows[0][0], rows[0][0].codePointCount(0, rows[0][0].length())); e.nativeT9FlushRimeInput(); }
                else e.nativeSelectCandidateByGlobalIndex(0);
                e.nativeCommit();
                counts[2]++;
              }
            }
          } finally { engine.unlock(); }
        }
      }),
      loop("ui", seed + 1, 3000, r -> {
        String key = "var/option/probe_" + r.nextInt(40);
        if (Boolean.parseBoolean(System.getProperty("config", "true"))) {
          e.nativeGetUserConfigBool(key);
          e.nativeSetUserConfigBool(key, r.nextBoolean());
          e.nativeGetUserConfigString("var/previously_selected_schema");
          if (r.nextInt(8) == 0) e.nativeSetUserConfigString("var/previously_selected_schema", SCHEMAS[r.nextInt(SCHEMAS.length)]);
          String schema = SCHEMAS[r.nextInt(SCHEMAS.length)];
          e.nativeGetSchemaString(schema, "translator/dictionary");
          e.nativeGetSchemaList(schema, "engine/translators");
          if (r.nextInt(8) == 0) e.nativeGetAvailableSchemas();
        }
        e.nativeIsMaintaining();
        counts[3]++;
      }),
      loop("editor", seed + 2, 6000, r -> {
        e.nativeKeyWaiting(r.nextInt(5) == 0);
        if (r.nextInt(6) == 0) e.nativeListWaiting();
        e.nativeNoteTypedText(BEFORE[r.nextInt(BEFORE.length)]);
        if (r.nextInt(10) == 0) e.nativeNoteOtherField(r.nextBoolean());
        counts[4]++;
      }),
      loop("memory", seed + 3, 200000, r -> {
        if (r.nextInt(4) == 0) e.nativeRestSecondModel();
        if (r.nextInt(2) == 0) e.nativeReleaseT9ModelPages();
        if (!"這個景點的評分".equals(e.nativeOpenccConvert(opencc, "無關"))) counts[5]++;
      }),
    };
    long until = System.currentTimeMillis() + seconds * 1000L;
    while (!stop && System.currentTimeMillis() < until) Thread.sleep(200);
    stop = true;
    for (Thread t : threads) t.join();
    e.nativeDestroy();
    System.out.println("按键 " + counts[0] + "，整理 " + counts[1] + "，选词 " + counts[2] + "；不拿锁的：设置 " + counts[3]
        + "，输入框 " + counts[4] + "，内存 " + counts[5]);
    if (failed != null) { failed.printStackTrace(); System.exit(1); }
  }
}
