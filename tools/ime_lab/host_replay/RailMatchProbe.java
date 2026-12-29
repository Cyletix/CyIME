import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Nine keys, the first 1, 2 and 3 readings chosen on the left rail, a pause: every one of the first 30 candidates must be read as
 * the readings chosen and must not end inside one of them, and tapping one that ends at an earlier reading must leave exactly what
 * is behind it. No device. Used by rail_check.py.
 *
 * RailMatchProbe LIB USER CASES     (CASES: digits, tab, the readings parted by ')
 * Prints a line for each one that is wrong, then TOTAL listed n inside a other b tapped t left c hidden d edited e lost f.
 */
public final class RailMatchProbe {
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

  // Code edited by hand is no reading chosen, and with the caret inside a reading only the keys before it count: the words for part
  // of the code stay listed. Returns 1 when they are gone.
  static int shortOnes(String what, String digits, String edited, int caret) throws Exception {
    type(digits, new String[] {"gan", "jue"}, caret < 0 ? 0 : 2);
    if (caret < 0 && !e.nativeT9ReplaceEditableSuffix(edited)) throw new Exception("not edited: " + edited);
    e.nativeT9FlushRimeInput();
    if (caret >= 0) e.nativeSetCaret(caret);
    int size = e.nativeGetInput().length(), found = 0;
    for (String[] row : e.nativeInspectCandidates(60)) if (Integer.parseInt(row[6]) < size) ++found;
    System.out.println("SHORT " + what + " " + e.nativeGetInput() + " " + found);
    return found > 5 ? 0 : 1;
  }

  // Code edited, then the first letter of the next character flicked out (784726 edited as it was, b for 不, then 86364): the words for
  // the edited part stay listed and the letter counts. Until 2026-12-27 虽然 and 岁 were gone, three were left and the letter was read
  // on another key (虽然啊 for a flicked b). Returns 1 when wrong.
  static int flicked(String digits, String letter, String after, String word) throws Exception {
    type(digits, null, 0);
    if (!e.nativeT9ReplaceEditableSuffix(digits)) throw new Exception("not edited: " + digits);
    e.nativeT9FlushRimeInput();
    if (!e.nativeT9FixLetter(letter)) throw new Exception("not flicked: " + letter);
    e.nativeT9FlushRimeInput();
    for (char c : after.toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
    String[][] rows = e.nativeInspectCandidates(200);
    int syllables = -1;
    for (String[] row : rows) if (row[0].equals(word)) syllables = row[1].trim().split("[' ]+").length;
    String read = "";
    for (String[] row : rows) {
      if (Integer.parseInt(row[6]) <= digits.length() || syllables < 0) continue;
      String[] parts = row[1].trim().split("[' ]+");
      read = row[0] + " " + row[1];
      if (parts.length <= syllables || !parts[syllables].startsWith(letter)) syllables = -2;
      break;
    }
    System.out.println("FLICK " + digits + " " + letter + after + " 共 " + rows.length + "，" + (syllables == -1 ? "没有" + word : "第一个盖过去的 " + read));
    return syllables >= 0 && rows.length > 5 ? 0 : 1;
  }

  // The code edited, a letter flicked behind it, two words picked and the second taken back: the flicked letter is still on its own
  // key (你看 | 是…: 是 is offered again). Until 2026-12-28 it stood as many keys further on as the first word had.
  static int flickedAndTakenBack() throws Exception {
    type("64", null, 0);
    if (!e.nativeT9ReplaceEditableSuffix("64")) throw new Exception("not edited: 64");
    e.nativeT9FlushRimeInput();
    for (char c : "526".toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
    if (!e.nativeT9FixLetter("s")) throw new Exception("not flicked: s");
    e.nativeT9FlushRimeInput();
    for (char c : "44943948264".toCharArray()) { e.nativeProcessKey(c, 0); e.nativeT9FlushRimeInput(); }
    for (String word : new String[] {"你看", "是"}) if (!pick(word)) { System.out.println("FLICK 你看|是 没有「" + word + "」"); return 1; }
    e.nativeProcessKey(0xff08, 0);
    e.nativeT9FlushRimeInput();
    for (String[] row : e.nativeInspectCandidates(300)) if (row[0].equals("是")) return 0;
    System.out.println("FLICK 选了 你看、是，退格撤回「是」以后，拂出的 s 对到了别的键上：候选里没有「是」");
    return 1;
  }

  static boolean pick(String word) {
    for (String[] row : e.nativeInspectCandidates(300)) {
      if (!row[0].equals(word)) continue;
      e.nativeT9SelectCandidate(row[1], word, word.length());
      e.nativeT9FlushRimeInput();
      e.nativeSetInput(e.nativeT9GetRemainingDigits());
      return true;
    }
    return false;
  }

  // A key changed inside the code, then a word for part of it tapped: the keys behind it stay, and one backspace brings the word's
  // keys back. Until 2026-12-27 every key behind it was lost.
  static int[] edited(String typed, String edited) throws Exception {
    int tapped = 0, wrong = 0;
    String[][] rows = null;
    for (int i = -1; rows == null || i < rows.length; i++) {
      if (i >= 0 && (rows[i][1].isEmpty() || Integer.parseInt(rows[i][6]) >= edited.length())) continue;
      type(typed, null, 0);
      if (!e.nativeT9ReplaceEditableSuffix(edited)) throw new Exception("not edited: " + edited);
      e.nativeT9FlushRimeInput();
      String[][] now = e.nativeInspectCandidates(80);
      if (rows == null) { rows = now; continue; }
      String text = rows[i][0], wanted = edited.substring(Integer.parseInt(rows[i][6])).replaceFirst("^'", "");
      boolean full = e.nativeT9SelectCandidate(rows[i][1], text, text.codePointCount(0, text.length()));
      e.nativeT9FlushRimeInput();
      String left = e.nativeT9GetRemainingDigits();
      e.nativeSetInput(left);
      e.nativeT9GetAndConsumeUndoneRightCommitCount();
      e.nativeProcessKey(0xff08, 0);
      e.nativeT9FlushRimeInput();
      int undone = e.nativeT9GetAndConsumeUndoneRightCommitCount();
      String back = e.nativeT9GetRemainingDigits().replace("'", "");
      ++tapped;
      // Then the whole of it in one: nothing is left.
      String rest = "";
      String[][] again = e.nativeInspectCandidates(1);
      if (again.length > 0 && Integer.parseInt(again[0][6]) == e.nativeGetInput().length()
          && !e.nativeT9SelectCandidate(again[0][1], again[0][0], again[0][0].codePointCount(0, again[0][0].length())))
        rest = " 再选整句 " + again[0][0] + " 剩 " + e.nativeT9GetRemainingDigits();
      if (!full && left.equals(wanted) && undone == 1 && back.equals(edited.replace("'", "")) && rest.isEmpty()) continue;
      if (++wrong <= 10) System.out.println("EDITED " + edited + " 选 " + text + " 应剩 " + wanted + "，实剩 " + left + "，退格 " + undone + " " + back + rest);
    }
    return new int[] {tapped, wrong};
  }

  // -Ddump=true: what is left and offered after the tap, after one backspace and after two, to compare two builds.
  static String state(String digits, String[] readings, int chosen, String[] row) throws Exception {
    type(digits, readings, chosen);
    StringBuilder all = new StringBuilder("STATE " + e.nativeGetInput() + " " + row[0] + " " + row[1].replace(' ', '\'') + " " + row[6]);
    e.nativeInspectCandidates(30);
    boolean full = e.nativeT9SelectCandidate(row[1], row[0], row[0].length());
    all.append(full ? " full" : "");
    e.nativeT9FlushRimeInput();
    if (!full && !e.nativeT9GetRemainingDigits().equals(e.nativeGetInput())) e.nativeSetInput(e.nativeT9GetRemainingDigits());
    for (int step = 0; step < 3; step++) {
      if (step > 0) e.nativeProcessKey(0xff08, 0);
      e.nativeT9FlushRimeInput();
      all.append(" | ").append(e.nativeT9GetRemainingDigits()).append(' ').append(e.nativeT9GetAndConsumeUndoneRightCommitCount());
      for (String[] next : e.nativeInspectCandidates(3)) all.append(' ').append(next[0]);
    }
    return all.toString();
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
    int hidden = shortOnes("改成一串数字", "94369448264", "94369448264", -1) + shortOnes("改成一串字母", "9694482664", "woxihuanni", -1)
        + shortOnes("光标在点过的读音里", "426583", "", 2)
        + flicked("784726", "b", "86364", "虽然") + flicked("784726", "c", "", "虽然") + flicked("9694482664", "y", "", "我喜欢你") + flickedAndTakenBack();
    int editedTaps = 0, editedWrong = 0;
    for (String[] one : new String[][] {{"42658333674", "426583336748"}, {"9436944826", "94369448264"}, {"42658333674", "gan583336748"},
        {"9694482664", "woxihuanni"}, {"4265833367", "gan'jue'33367"}}) {
      int[] got = edited(one[0], one[1]);
      editedTaps += got[0];
      editedWrong += got[1];
    }
    boolean show = Boolean.getBoolean("show");
    int listed = 0, inside = 0, other = 0, tapped = 0, wrong = 0;
    for (String line : Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8)) {
      String[] f = line.split("\t"), readings = f[1].split("'");
      for (int chosen = 1; chosen <= 3 && chosen < readings.length; chosen++) {
        type(f[0], readings, chosen);
        String input = e.nativeGetInput();
        String[][] rows = e.nativeInspectCandidates(30);
        if (show) {
          StringBuilder all = new StringBuilder("LIST " + input);
          for (String[] row : rows) all.append(' ').append(row[0]).append('/').append(row[1].replace(' ', '\'')).append('/').append(row[6]);
          System.out.println(all);
        }
        for (String[] row : rows) {
          if (row[1].isEmpty()) continue;
          ++listed;
          int end = Integer.parseInt(row[6]), at = 0, covered = 0;
          boolean cut = false;
          for (; covered < chosen; ++covered) {  // wo'song'...: a candidate ends behind a reading, its ' or not
            if (end <= at) break;
            if (end < at + readings[covered].length()) { cut = true; break; }
            at += readings[covered].length() + 1;
          }
          if (cut) {
            ++inside;
            System.out.println("INSIDE " + input + " " + row[0] + "（" + row[1] + "）停在 " + end);
          } else {
            String[] said = row[1].trim().split(" ");
            boolean same = said.length >= covered;
            for (int i = 0; same && i < covered; i++) same = said[i].equals(readings[i]);
            if (!same) {
              ++other;
              System.out.println("OTHER " + input + " " + row[0] + "（" + row[1] + "）停在 " + end);
            }
          }
          if (Boolean.getBoolean("dump")) System.out.println(state(f[0], readings, chosen, row));
          if (covered == chosen && !cut) continue;  // behind all the readings chosen: RailPickProbe
          type(f[0], readings, chosen);
          e.nativeInspectCandidates(30);
          e.nativeT9SelectCandidate(row[1], row[0], row[0].length());
          e.nativeT9FlushRimeInput();
          // The readings behind it stay chosen: song'426 with 我 of wo'song'426 tapped.
          String left = e.nativeT9GetRemainingDigits(), wanted = input.substring(at);
          ++tapped;
          if (!cut && left.equals(wanted)) continue;
          ++wrong;
          System.out.println("LEFT " + input + " 选 " + row[0] + "（" + row[1] + "）应剩 " + (cut ? "?" : wanted) + "，实剩 " + left);
        }
      }
    }
    System.out.println("TOTAL listed " + listed + " inside " + inside + " other " + other + " tapped " + tapped + " left " + wrong + " hidden " + hidden + " edited " + editedTaps + " lost " + editedWrong);
    e.nativeDestroy();
    System.exit(0);
  }
}
