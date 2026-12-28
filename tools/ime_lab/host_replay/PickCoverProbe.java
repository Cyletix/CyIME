import com.kingzcheung.xime.rime.RimeEngine;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 选了前半句，选掉的键对不对：整句打完，在候选里找前半句那个词，看它盖到第几个键，选了以后剩下的前几个候选里有没有想要的下半句的开头。
 * PickCoverProbe LIB USER CASES.tsv OUT。CASES 每行：方案、整串键、前半句的词、它该盖几个键、剩下的字。
 * OUT 每行照抄前五列，再加：实际盖到第几个键（找不到写 -1）、第一个是剩下的字的开头的候选在第几个（前 100 个里没有写 -1）。
 */
public final class PickCoverProbe {
  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    RimeEngine e = new RimeEngine();
    e.nativeInitialize(a[1], a[1]);
    if (!e.nativeCreateSession()) throw new Exception("no session");
    try (PrintStream out = new PrintStream(a[3], "UTF-8")) {
      for (String line : Files.readAllLines(Paths.get(a[2]), StandardCharsets.UTF_8)) {
        String[] f = line.split("\t");
        if (!e.nativeSwitchSchema(f[0])) throw new Exception("no schema " + f[0]);
        e.nativeSetOption("ascii_mode", false);
        e.nativeSetInput("");
        for (char c : f[1].toCharArray()) if (!e.nativeProcessKey(c, 0)) throw new Exception("unhandled " + c);
        String[][] rows = e.nativeInspectCandidates(500);
        int at = 0;
        while (at < rows.length && !(rows[at][0].equals(f[2]) && rows[at][5].equals("0"))) ++at;
        int end = -1, next = -1;
        if (at < rows.length) {
          end = Integer.parseInt(rows[at][6]);
          if (e.nativeSelectCandidateByGlobalIndex(at)) {
            String[][] rest = e.nativeInspectCandidates(100);
            for (int i = 0; i < rest.length && next < 0; i++) if (!rest[i][0].isEmpty() && f[4].startsWith(rest[i][0])) next = i;
          }
        }
        out.println(String.join("\t", f) + "\t" + end + "\t" + next);
        e.nativeSetInput("");
        e.nativeCommit();
      }
    }
  }
}
