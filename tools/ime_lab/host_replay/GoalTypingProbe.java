import com.kingzcheung.xime.rime.RimeEngine;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * 有目标地随机打：想打的句子是知道的，打法随机——有的字只打声母、拂出一个字母、中间按分词键、点左栏读音、打到一半先选前半句、
 * 停一下、退格再打回来、选错了退格撤回。每一步都知道该剩哪些键、下一个字该是什么，所以看得出 RandomTypingProbe（乱按，只看编码丢没丢）
 * 看不出的错：剩下的键多了少了、想要的字哪一页都没有、撤回以后编码不是原来那串、最后上屏的不是选的那些。
 * 参数：引擎库目录、部署好的用户目录（专用的拷贝，会写进学习记录）、句子（public_eval/keys.py 的输出）、种子、每种键盘的句数、方案……
 * -Dshow=N 每类写几个例子（默认 8），-Dtrace=N 写出出错前多少步（默认 40）。退出码 1 = 有不对的。
 */
public final class GoalTypingProbe {
  static final Map<String, Integer> kinds = new TreeMap<>();
  static final Map<String, List<String>> samples = new HashMap<>();
  static final ArrayDeque<String> trace = new ArrayDeque<>();
  static final int LOOK = 5000, SHOWN = 500, TRACE = Integer.getInteger("trace", 40);
  static RimeEngine e;
  static String schema, goal, before;
  static Random r;
  static boolean nine, idle;
  static int sentences, picks, pauses, undone, rails, unclear, edits;
  /** -Dedit=true：九键有时打开编辑条把没选的编码原样改一遍（T9InputController 改编码那一步），以后的选词、退格、拂字母照旧核对。 */
  static final boolean EDIT = Boolean.getBoolean("edit");
  /** -Dinitials=true：九键只打声母的 zh、ch、sh 有一半打满两个键，左栏点两个字母的那个（#1399）。 */
  static final boolean INITIALS = Boolean.getBoolean("initials");

  /** 一个字：想打的字、它的键、怎么打的。SHOWN：nativeInspectCandidates 最多给这么多个，再后面的看不到。 */
  static final class Syllable {
    String text, pinyin, keys;
    boolean full = true;
  }

  static void log(String op) { trace.addLast(op); while (trace.size() > TRACE) trace.removeFirst(); }

  static void report(String kind, String detail) {
    String key = schema + " " + kind;
    kinds.merge(key, 1, Integer::sum);
    List<String> list = samples.computeIfAbsent(key, k -> new ArrayList<>());
    if (list.size() < Integer.getInteger("show", 8)) list.add(detail + "    ← 「" + goal + "」前文[" + before + "] " + String.join(" ", trace));
  }

  static String digits(String s) {
    StringBuilder b = new StringBuilder();
    for (char c : s.toCharArray()) if (c >= '2' && c <= '9') b.append(c); else if (c >= 'a' && c <= 'z') b.append("22233344455566677778889999".charAt(c - 'a'));
    return b.toString();
  }

  static String text(String s) { return s == null ? "" : s; }
  static String left() { return digits(text(e.nativeT9GetRemainingDigits())); }

  static boolean key(int c) {
    log(c == 0xff08 ? "退格" : String.valueOf((char) c));
    boolean taken = e.nativeProcessKey(c, 0);
    if (nine) e.nativeT9FlushRimeInput();
    return taken;
  }

  static void clear() {
    if (nine) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); }
    e.nativeSetInput("");
    e.nativeCommit();
  }

  /** 停手以后键盘做的整理（FixupProbe.pause 同样的几步）。 */
  static void pause() throws Exception {
    log("停");
    pauses++;
    long start = System.nanoTime();
    int state = e.nativeT9RefinementState();
    while (state == 1 && System.nanoTime() - start < 3e9) { Thread.sleep(2); state = e.nativeT9RefinementState(); }
    if (state == 2) e.nativeRefineT9Sentences();
    if (idle && state != 1) e.nativeRefineOmission();
    e.nativeRefineWords();
  }

  static String keysOf(List<Syllable> all, int from) {
    StringBuilder b = new StringBuilder();
    for (int i = from; i < all.size(); i++) b.append(all.get(i).keys);
    return b.toString();
  }

  /** 打一个字。九键可能拂出头一个字母。 */
  static void type(Syllable s, boolean first) {
    for (int i = 0; i < s.keys.length(); i++) {
      char c = s.keys.charAt(i);
      if (nine && i == 0 && !first && r.nextInt(12) == 0) {
        String letter = s.pinyin.substring(0, 1);
        log("拂" + letter);
        if (!e.nativeT9FixLetter(letter)) report("拂出的字母没接上", letter);
        e.nativeT9FlushRimeInput();
      } else if (!key(c)) report("键没人接", String.valueOf(c));
    }
  }

  static void sentence(String[] f, String given) throws Exception {
    String[] syllables = f[2].split("'");
    if (syllables.length != f[1].length()) return;
    goal = f[1];
    trace.clear();
    clear();
    before = given;
    e.nativeSetT9LeftContext(given);
    sentences++;
    List<Syllable> all = new ArrayList<>();
    for (int i = 0; i < syllables.length; i++) {
      Syllable s = new Syllable();
      s.text = f[1].substring(i, i + 1);
      s.pinyin = syllables[i];
      s.keys = SentenceEvalProbe.typed(schema, syllables[i], f[3].substring(2 * i, 2 * i + 2));
      // 声母：双拼一个字两个键，只打声母不是常见的打法。
      if (!schema.startsWith("double") && s.keys.length() > 1 && "aoe".indexOf(s.pinyin.charAt(0)) < 0 && r.nextInt(8) == 0) {
        // -Dinitials=true：zh、ch、sh 开头的一半打两个键，点左栏时点 zh、ch、sh（#1399）。
        boolean two = INITIALS && nine && s.pinyin.length() > 2 && s.pinyin.charAt(1) == 'h' && "zcs".indexOf(s.pinyin.charAt(0)) >= 0
            && r.nextBoolean();
        s.keys = s.keys.substring(0, two ? 2 : 1);
        s.full = false;
      }
      all.add(s);
    }
    int typed = 0, done = 0, railed = 0;  // 打了几个字，选掉几个字，选掉的后面点了几个左栏读音（-1：退过格，这一句不再点）
    ArrayDeque<int[]> taken = new ArrayDeque<>();  // 每次选之前的 done
    StringBuilder committed = new StringBuilder();
    int guard = 0;
    boolean picked = false;  // 刚选完，还没再打键
    // 字母键盘选过一个只打了声母的字，它的读音却多盖了后面的键（打 d 想要「打」，选的「打 da」吃掉了「算」的 s）：同一个字两种盖法，
    // 候选里只留一个，选它是测试自己说不准，后面的字找不到不算错（2026-12-27，14 键 750 句里 4 处都是这样）。
    boolean overreached = false;
    while (done < all.size()) {
      if (++guard > 200) { report("打不完", ""); clear(); return; }
      int what = r.nextInt(100);
      if (typed < all.size() && (what < 70 || typed == done)) {
        if (typed > done && nine && r.nextInt(25) == 0) { key('\''); }
        type(all.get(typed), typed == done);
        typed++;
        picked = false;
        if (nine) check(all, done, typed, "打完一个字");
        continue;
      }
      if (what < 78) { pause(); if (nine) check(all, done, typed, "停一下"); continue; }
      if (EDIT && nine && what < 81 && typed > done && railed == 0) {  // 编辑条里改编码：删掉最后一个键再打回来，交回来的是同一串
        String code = text(e.nativeT9GetRemainingDigits());
        log("改编码" + code);
        if (e.nativeT9ReplaceEditableSuffix(code)) {
          edits++;
          railed = -1;  // 改过的一段存成一整段，左栏接着列它后面的键，不再列这几个字的读音：这一句不再点
          e.nativeT9FlushRimeInput();
          if (!check(all, done, typed, "改编码")) { clear(); return; }
        }
        continue;
      }
      if (what < 84 && typed > done) {  // 退几个键再打回来；九键先撤左栏点的读音、选过的词，再删键
        railed = -1;
        if (nine) {
          int times = 1 + r.nextInt(6), missing = 0;
          for (int i = 0; i < times && !left().isEmpty(); i++) {
            key(0xff08);
            int back = e.nativeT9GetAndConsumeUndoneRightCommitCount();
            if (back > 0) { undone += back; log("(撤" + back + ")"); }
            if (back > taken.size()) { report("撤回的比选过的多", back + " 个"); clear(); return; }
            for (; back > 0; back--) done = taken.pop()[0];
            committed.setLength(done);
            String now = left(), whole = digits(keysOf(all.subList(0, typed), done));
            int gone = whole.length() - now.length();
            if (!whole.startsWith(now) || gone < missing || gone > missing + 1) {
              report("退格以后剩的键不对", "应是 " + whole.substring(0, whole.length() - missing) + " 或再少一个，实是 " + now);
              clear();
              return;
            }
            missing = gone;
          }
          if (r.nextInt(3) == 0) pause();
          String whole = digits(keysOf(all.subList(0, typed), done));
          for (char c : whole.substring(whole.length() - missing).toCharArray()) key(c);
          if (!check(all, done, typed, "退几格再打回来")) { clear(); return; }
        } else {
          String had = e.nativeGetInput(), keys = keysOf(all.subList(0, typed), done);
          key(0xff08);
          if (picked && !taken.isEmpty()) {  // 刚选完就退格：撤回选的词，键一个不少
            undone++;
            done = taken.pop()[0];
            committed.setLength(done);
            picked = false;
            if (!e.nativeGetInput().equals(had)) { report("撤回选的词以后编码变了", had + " → " + e.nativeGetInput()); clear(); return; }
            continue;
          }
          if (e.nativeGetInput().equals(had) && !taken.isEmpty()) {
            report("选过词又打了键，退格撤回的是选的词，刚打的键还在（提示）", had);  // 14 键、九键现在是这样，26 键、双拼删键：IME-028
            done = taken.pop()[0];
            committed.setLength(done);
            continue;
          }
          if (r.nextInt(3) == 0) pause();
          key(keys.charAt(keys.length() - 1));
          if (!e.nativeGetInput().replace("'", "").equals(had.replace("'", ""))) { report("退一格再打回来编码变了", had + " → " + e.nativeGetInput()); clear(); return; }
        }
        continue;
      }
      if (nine && what < 90 && railed >= 0 && typed > done + railed && !e.nativeT9GetLeftPanelState().endsWith(";1")) {  // 点左栏，接着上次点到的字往后（按过分词键、左栏锁住时它列的是前一段，不点）
        int n = 1 + r.nextInt(Math.min(3, typed - done - railed));
        for (int i = 0; i < n; i++) {
          Syllable s = all.get(done + railed);
          String reading = s.full ? s.pinyin : s.pinyin.substring(0, s.keys.length());
          log("左" + reading);
          rails++;
          if (!e.nativeT9SelectPinyinDirect(reading, reading.length())) { report("左栏读音没接上", reading + " 对 " + left() + " " + e.nativeT9GetLeftPanelState()); clear(); return; }
          e.nativeT9FlushRimeInput();
          railed++;
        }
        if (!check(all, done, typed, "点左栏")) { clear(); return; }
      }
      if (typed == done) continue;
      if (r.nextInt(2) == 0) pause();
      // 选：多半选最长的对的前半句，有时选短的。
      String rest = goal.substring(done, typed);
      String[][] rows = e.nativeInspectCandidates(LOOK);
      int best = -1;
      List<Integer> right = new ArrayList<>();
      for (int i = 0; i < rows.length; i++) {
        String t = rows[i][0];
        if (t.isEmpty() || !rest.startsWith(t)) continue;
        right.add(i);
        if (best < 0 || t.length() > rows[best][0].length()) best = i;
      }
      if (best < 0) {
        if (typed < all.size()) continue;  // 还没打完：接着打，回头再选
        Syllable s = all.get(done);
        report(rows.length >= SHOWN ? "想要的字在 500 个以后（提示）" : overreached ? "选的字盖过了只打声母的那个键，后面的字没有（提示）" : s.full ? "想要的字哪一页都没有" : "只打声母的字没有（提示）", rest + " 键 " + keysOf(all.subList(0, typed), done) + " 编码 " + e.nativeGetInput()
            + " 首选 " + (rows.length > 0 ? rows[0][0] : "无") + " 共 " + rows.length + retyped(keysOf(all.subList(0, typed), done), rest));
        clear();
        return;
      }
      if (r.nextInt(4) == 0) best = right.get(r.nextInt(right.size()));
      String t = rows[best][0];
      log("选" + best + t);
      picks++;
      taken.push(new int[] {done, typed});
      boolean plain = true;  // 选掉的字都打全了，读音也是想打的那个：剩几个键没有歧义
      StringBuilder reading = new StringBuilder();
      for (int i = done; i < done + t.length(); i++) { plain &= all.get(i).full; reading.append(all.get(i).pinyin); }
      plain &= rows[best][1].replaceAll("[' ]", "").equals(reading.toString());
      if (!nine && Integer.parseInt(rows[best][6]) - Integer.parseInt(rows[best][5]) > keysOf(all.subList(0, done + t.length()), done).length()) overreached = true;
      done += t.length();
      picked = true;
      if (railed >= 0) railed = Math.max(0, railed - t.length());
      committed.append(t);
      if (nine) {
        boolean whole = rows[best][1].isEmpty() && !e.nativeT9LeavesDigits(t)
            || e.nativeT9SelectCandidate(rows[best][1], t, t.length());
        e.nativeT9FlushRimeInput();
        String now = whole ? "" : left(), wanted = digits(keysOf(all.subList(0, typed), done));
        if (!now.equals(wanted)) {
          if (plain) report("选了词剩的键不对", t + "（" + rows[best][1] + "）应剩 " + wanted + "，实剩 " + now); else unclear++;
          clear();
          return;
        }
        if (whole) { e.nativeT9ClearComposition(1); e.nativeT9FlushRimeInput(); e.nativeSetInput(""); taken.clear(); }
        else e.nativeSetInput(text(e.nativeT9GetRemainingDigits()));
      } else {
        e.nativeSelectCandidateByGlobalIndex(best);
        String out = text(e.nativeCommit());
        if (done == typed) {
          String since = goal.substring(taken.getLast()[0], done);
          if (!out.equals(since)) { report("上屏的不是选的", "应是 " + since + "，实是 " + out + "，还剩 " + e.nativeGetInput()); clear(); return; }
          if (!e.nativeGetInput().isEmpty()) { report("上屏以后还剩编码", e.nativeGetInput()); clear(); return; }
          taken.clear();
          e.nativeSetT9LeftContext(text(given) + committed);
        } else if (!out.isEmpty()) { report("没选完就上屏了", out); clear(); return; }
      }
    }
    if (nine && !left().isEmpty()) report("都选完了还剩键", left());
    e.nativeNoteTypedText(goal);
    if (nine) e.nativeT9Memorize(goal, "");
    clear();
  }

  /** 同一串键清空重打一遍，第一个字在不在：只在接着选、退过格以后才没有的，是状态没理清。 */
  static String retyped(String keys, String rest) throws Exception {
    clear();
    for (char c : keys.toCharArray()) { e.nativeProcessKey(c, 0); if (nine) e.nativeT9FlushRimeInput(); }
    pause();
    String[][] rows = e.nativeInspectCandidates(LOOK);
    for (int i = 0; i < rows.length; i++) if (!rows[i][0].isEmpty() && rest.startsWith(rows[i][0])) return "，重打有（" + i + " " + rows[i][0] + "）";
    return "，重打也没有（共 " + rows.length + "）";
  }

  static boolean check(List<Syllable> all, int done, int typed, String when) {
    String now = left(), wanted = digits(keysOf(all.subList(0, typed), done));
    if (now.equals(wanted)) return true;
    report(when + "，剩的键不对", "应是 " + wanted + "，实是 " + now);
    return false;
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
    if (!e.nativeCreateSession()) throw new Exception("no session");
    List<String> lines = Files.readAllLines(new File(a[2]).toPath(), StandardCharsets.UTF_8);
    long seed = Long.parseLong(a[3]);
    int count = Integer.parseInt(a[4]);
    for (int n = 5; n < a.length; n++) {
      schema = a[n];
      if (!e.nativeSwitchSchema(schema)) throw new Exception("schema unavailable " + schema);
      e.nativeSetOption("ascii_mode", false);
      T9MixedLearnProbe.schema = schema;
      nine = SentenceEvalProbe.nine(schema);
      idle = e.nativeGetSchemaString(schema, "cyime_edit_schema") != null || e.nativeGetSchemaString(schema, "cyime_omission_schema") != null;
      for (int i = 0; i < count; i++) {
        r = new Random(seed * 1_000_003 + i);
        String[] f = lines.get(1 + r.nextInt(lines.size() - 1)).split("\t", -1);
        String given = r.nextInt(3) > 0 ? null : r.nextBoolean() ? lines.get(1 + r.nextInt(lines.size() - 1)).split("\t", -1)[1] + "，" : "";
        sentence(f, given);
      }
    }
    e.nativeDestroy();
    int bad = 0;
    for (Map.Entry<String, Integer> kind : kinds.entrySet()) {
      System.out.println(kind.getValue() + "\t" + kind.getKey());
      for (String sample : samples.get(kind.getKey())) System.out.println("    " + sample);
      if (!kind.getKey().contains("（提示）")) bad += kind.getValue();
    }
    System.out.println("句 " + sentences + "，选 " + picks + "，停 " + pauses + "，点左栏 " + rails + "，撤回 " + undone + "，改编码 " + edits + "，只打声母说不准剩几个键的 " + unclear);
    System.out.println("VIOLATIONS " + bad);
    if (bad != 0) System.exit(1);
  }
}
