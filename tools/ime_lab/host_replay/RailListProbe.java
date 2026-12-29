import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Nine keys, what the left rail lists: a reading must be spelt by the keys typed, or by all of them but one slipped key when a
 * corrected candidate reads it so. No device. Used by rail_check.py.
 *
 * RailListProbe LIB USER CASES     (CASES: digits, tab, the word, tab, a reading that must be listed as "pinyin|keys" or -)
 * -Dneighbor=true: 九键打字时纠错 on (off as the app is installed). Prints ODD and MISS lines, then TOTAL n odd o missing m.
 * 1.16.14 listed the first syllable of every candidate: yong above wo for 我们 (96636), shen for smshi.
 */
public final class RailListProbe {
  static final String[] KEYS = {"abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"};

  static String digits(String pinyin) {
    StringBuilder s = new StringBuilder();
    for (char c : pinyin.toCharArray()) for (int k = 0; k < 8; k++) if (KEYS[k].indexOf(c) >= 0) s.append((char) ('2' + k));
    return s.toString();
  }

  public static void main(String[] a) throws Exception {
    boolean neighbor = Boolean.getBoolean("neighbor");
    RimeEngine.loadReplayLibrary(a[0]);
    RimeEngine e = new RimeEngine();
    e.nativeInitialize(a[1], a[1]);
    e.nativeEnsureT9SchemaPatches("t9_pinyin");
    if (!new File(a[1], "build/t9_pinyin.schema.yaml").isFile()) {
      e.nativeStartMaintenance(true);
      while (e.nativeIsMaintaining()) Thread.sleep(100);
    }
    if (!e.nativeCreateSession() || !e.nativeSwitchSchema("t9_pinyin")) throw new Exception("no session");
    e.nativeSetOption("cyime_t9_typing_correction", neighbor);
    Thread.sleep(3000);  // the sentence model loads
    int total = 0, odd = 0, missing = 0;
    for (String line : Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8)) {
      String[] f = line.split("\t");
      e.nativeT9ClearComposition(1);
      e.nativeT9FlushRimeInput();
      e.nativeSetInput("");
      e.nativeSetT9LeftContext("");
      for (char c : f[0].toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
      List<String> listed = Arrays.asList(String.valueOf(e.nativeT9GetFirstSyllableOptions(f[0], 20)).split(","));
      ++total;
      for (String option : listed) {
        String[] o = option.split("\\|");
        String keys = o.length == 2 ? digits(o[0]) : "";
        int changed = 0;
        for (int i = 0; i < keys.length() && i < f[0].length(); i++) if (keys.charAt(i) != f[0].charAt(i)) ++changed;
        if (!keys.isEmpty() && keys.length() <= f[0].length() && keys.length() == Integer.parseInt(o[1]) && changed <= (neighbor ? 1 : 0)) continue;
        ++odd;
        System.out.println("ODD " + f[0] + " " + f[1] + " 左栏 " + listed);
        break;
      }
      if (f[2].equals("-") || listed.contains(f[2])) continue;
      ++missing;
      System.out.println("MISS " + f[0] + " " + f[1] + " 左栏没有 " + f[2] + "：" + listed);
    }
    System.out.println("TOTAL " + total + " odd " + odd + " missing " + missing);
    e.nativeDestroy();
    System.exit(0);
  }
}
