import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The first 24 candidates after a pause, and after a key more, that key deleted and another pause (no device): what the
 * second pause finds must not be lost to what the first one left in the menu. Used by beginning_check.py.
 *
 * PauseTwiceProbe LIB USER KEYS OUT SCHEMA     (KEYS: id, tab, keys)
 * Output, two rows per line of KEYS: id#0 and id#1, then for each candidate text|type|comment.
 */
public final class PauseTwiceProbe {
  static RimeEngine e;
  static boolean nine;

  static void key(int code) {
    e.nativeProcessKey(code, 0);
    if (nine) e.nativeT9FlushRimeInput();
  }

  /** What the keyboard does when typing stops (ImeSessionController, T9InputController). */
  static void pause() throws Exception {
    long start = System.nanoTime();
    int state = e.nativeT9RefinementState();
    while (state == 1 && (System.nanoTime() - start) / 1_000_000 < 3000) { Thread.sleep(2); state = e.nativeT9RefinementState(); }
    if (state == 2) e.nativeRefineT9Sentences();
    if (state != 1) e.nativeRefineOmission();
    e.nativeRefineWords();
  }

  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    e = new RimeEngine();
    e.nativeInitialize(a[1], a[1]);
    e.nativeEnsureT9SchemaPatches("t9_pinyin");
    if (!new File(a[1], "build/t9_pinyin.schema.yaml").isFile()) {
      e.nativeStartMaintenance(true);
      while (e.nativeIsMaintaining()) Thread.sleep(100);
    }
    if (!e.nativeCreateSession() || !e.nativeSwitchSchema(a[4])) throw new Exception("schema unavailable " + a[4]);
    e.nativeSetOption("ascii_mode", false);
    nine = a[4].equals("t9_pinyin");
    try (PrintStream out = new PrintStream(new File(a[3]), "UTF-8")) {
      for (String line : Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8)) {
        String[] f = line.split("\t");
        for (int round = 0; round < 2; round++) {
          if (nine) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); } else e.nativeSetInput("");
          for (char c : f[1].toCharArray()) key(c);
          if (round == 1) { pause(); key(nine ? '2' : 'a'); key(0xff08); }
          pause();
          StringBuilder row = new StringBuilder(f[0] + "#" + round);
          for (String[] r : e.nativeInspectCandidates(24)) row.append('\t').append(r[0]).append('|').append(r[2]).append('|').append(r[1]);
          out.println(row);
        }
      }
    } finally { e.nativeDestroy(); }
  }
}
