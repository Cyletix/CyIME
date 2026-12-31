import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

/** 九键：点了左栏的读音以后，剩下的键开头是 94、24、74 时左栏有没有 zh、ch、sh，点了以后候选、上屏对不对（#1399）。
 *  RailInitialProbe LIB USER CASES   (CASES: 数字 \t 依次点的读音，用 ' 隔开 \t 想要的词 \t 选了以后该剩的键，没有写 -)
 *  每条一行 OK 或 BAD，最后 TOTAL n bad m。rail_check.py 用。 */
public final class RailInitialProbe {
  static RimeEngine e;
  /** 剩下的编码按键算：点过的读音（字母）也换成它的键。 */
  static String keys(String code) {
    StringBuilder b = new StringBuilder();
    for (char c : String.valueOf(code == null ? "" : code).toCharArray())
      if (c >= '2' && c <= '9') b.append(c); else if (c >= 'a' && c <= 'z') b.append("22233344455566677778889999".charAt(c - 'a'));
    return b.toString();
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
    Thread.sleep(3000);
    int total = 0, bad = 0;
    for (String line : Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8)) {
      if (line.isBlank() || line.startsWith("#")) continue;
      String[] f = line.split("\t");
      String[] picks = f[1].split("'");
      e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); e.nativeSetInput(""); e.nativeSetT9LeftContext("");
      for (char c : f[0].toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
      ++total;
      String why = null;
      for (String p : picks) {
        String panel = e.nativeT9GetLeftPanelState();
        String[] ps = panel.split(";", -1);
        String digits = ps.length > 4 ? ps[4] : "";
        String rail = String.valueOf(e.nativeT9GetFirstSyllableOptions(digits, 20));
        if (!Arrays.asList(rail.split(",")).contains(p + "|" + p.length())) { why = "左栏（" + digits + "）没有 " + p + "：" + rail; break; }
        if (!e.nativeT9SelectPinyinDirect(p, p.length())) { why = "点不了 " + p; break; }
        e.nativeT9FlushRimeInput();
      }
      String input = e.nativeGetInput();
      String[][] rows = e.nativeInspectCandidates(30);
      int at = -1;
      StringBuilder shown = new StringBuilder();
      for (int i = 0; i < rows.length; i++) { if (i < 6) shown.append(rows[i][0]).append(' '); if (at < 0 && rows[i][0].equals(f[2])) at = i; }
      if (why == null && at < 0) why = "前 30 个没有 " + f[2];
      String left = "";
      if (why == null) {
        e.nativeT9SelectCandidate(rows[at][1], rows[at][0], rows[at][0].length());
        e.nativeT9FlushRimeInput();
        left = keys(e.nativeT9GetRemainingDigits());
        String wanted = f.length > 3 && !f[3].equals("-") ? f[3] : "";
        if (!left.equals(wanted)) why = "选了 " + f[2] + " 应剩 " + (wanted.isEmpty() ? "（没有）" : wanted) + "，实剩 " + left;
      }
      System.out.println((why == null ? "OK  " : "BAD ") + f[0] + " " + f[1] + " → " + input + "  第 " + (at + 1) + " 个  [" + shown.toString().trim() + "]" + (why == null ? "" : "  " + why));
      if (why != null) ++bad;
    }
    System.out.println("TOTAL " + total + " bad " + bad);
    e.nativeDestroy();
    System.exit(0);
  }
}
