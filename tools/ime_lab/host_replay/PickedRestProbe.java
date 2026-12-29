import com.kingzcheung.xime.rime.RimeEngine;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * 选了前半句以后停一下，剩下打对的词还是不是首选。PickedRestProbe LIB USER CASES.tsv NEIGHBORS OUT SCHEMA
 * CASES：前半句的键、前半句的字、剩下的键、剩下的字。NEIGHBORS：交给引擎的键位表，「双拼邻键纠错」关着时前面带 "~;"。
 * OUT 每行：前三列照抄，再加想要的字、停之前的首选、停一下以后的首选。选不到前半句的写「选不到」。
 */
public final class PickedRestProbe {
  public static void main(String[] a) throws Exception {
    RimeEngine.loadReplayLibrary(a[0]);
    RimeEngine e = new RimeEngine();
    e.nativeInitialize(a[1], a[1]);
    e.nativeEnsureT9SchemaPatches("t9_pinyin");
    if (!e.nativeCreateSession() || !e.nativeSwitchSchema(a[5])) throw new Exception("no session");
    e.nativeSetOption("ascii_mode", false);
    try (PrintStream out = new PrintStream(a[4], "UTF-8")) {
      for (String line : Files.readAllLines(Paths.get(a[2]), StandardCharsets.UTF_8)) {
        String[] f = line.split("\t");
        e.nativeSetInput("");
        e.nativeSetNeighborMap(a[3]);
        for (char c : (f[0] + f[2]).toCharArray()) if (!e.nativeProcessKey(c, 0)) throw new Exception("unhandled " + c);
        String[][] rows = e.nativeInspectCandidates(100);
        int at = 0;
        while (at < rows.length && !rows[at][0].equals(f[1])) ++at;
        String before = "选不到", after = "选不到";
        if (at < rows.length && e.nativeSelectCandidateByGlobalIndex(at)) {
          rows = e.nativeInspectCandidates(3);
          before = rows.length > 0 ? rows[0][0] : "";
          e.nativeRefineOmission();
          rows = e.nativeInspectCandidates(3);
          after = rows.length > 0 ? rows[0][0] : "";
        }
        out.println(String.join("\t", f[0], f[1], f[2], f[3], before, after));
      }
    } finally { e.nativeDestroy(); }
  }
}
