import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Nine keys, the first 0, 1 and 2 readings chosen on the left rail, a pause, then each of the first 30 candidates that leaves keys
 * is tapped: the keys left must be those behind the candidate's end, none more and none fewer. No device. Used by rail_check.py.
 *
 * RailPickProbe LIB USER CASES     (CASES: digits, tab, the readings parted by ')
 * Prints a line for each one that is wrong, then TOTAL n bad m.
 */
public final class RailPickProbe {
  static RimeEngine e;

  static void type(String digits, String[] readings, int chosen) throws Exception {
    e.nativeT9ClearComposition(1);
    e.nativeT9FlushRimeInput();
    e.nativeSetInput("");
    e.nativeSetT9LeftContext("");
    for (char c : digits.toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
    for (int i = 0; i < chosen; i++) {
      if (!e.nativeT9SelectPinyinDirect(readings[i], readings[i].length())) throw new Exception("no reading " + readings[i] + " for " + digits);
      e.nativeT9FlushRimeInput();
    }
    long start = System.nanoTime();
    while (e.nativeT9RefinementState() == 1 && System.nanoTime() - start < 2e9) Thread.sleep(2);
    if (e.nativeT9RefinementState() == 2) e.nativeRefineT9Sentences();
    e.nativeRefineOmission();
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
    if (!e.nativeCreateSession() || !e.nativeSwitchSchema("t9_pinyin")) throw new Exception("no session");
    Thread.sleep(3000);  // the sentence model loads
    int total = 0, bad = 0;
    for (String line : Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8)) {
      String[] f = line.split("\t"), readings = f[1].split("'");
      for (int chosen = 0; chosen <= 2; chosen++) {
        type(f[0], readings, chosen);
        String input = e.nativeGetInput();
        for (String[] row : e.nativeInspectCandidates(30)) {
          String behind = input.substring(Math.min(Integer.parseInt(row[6]), input.length()));
          // Those that end inside the readings chosen leave letters: another path.
          if (row[1].isEmpty() || !behind.matches("['2-9]*[2-9]")) continue;
          type(f[0], readings, chosen);
          e.nativeInspectCandidates(30);
          e.nativeT9SelectCandidate(row[1], row[0], row[0].length());
          e.nativeT9FlushRimeInput();
          String left = e.nativeT9GetRemainingDigits(), wanted = behind.replace("'", "");
          ++total;
          if (left.equals(wanted)) continue;
          ++bad;
          System.out.println("BAD " + input + " 选 " + row[0] + "（" + row[1] + "）应剩 " + wanted + "，实剩 " + left);
        }
      }
    }
    System.out.println("TOTAL " + total + " bad " + bad);
    e.nativeDestroy();
    System.exit(0);
  }
}
