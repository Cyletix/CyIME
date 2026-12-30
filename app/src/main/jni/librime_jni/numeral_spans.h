#pragma once
// 句子里用拼音打的数字和单位（2026-12-28）：发烧三十八度无 → 发烧三十八度五，油价涨到就快死了 → 油价涨到九块四了，空调开始一度 → 空调开十一度。
// People who type a price or a temperature with its reading write it in Han characters, but in the text the models learnt from
// it is nearly always 38度5 and 9块4: they find 度无 as likely as 度五, and the word model does not even make 九块四. So after
// the pause the first sentence is looked through for places that read as a number with its unit, and where characters stand that
// hardly ever stand there it is read once more with the number (PutNumeralsRight in left_context_filter.cc; Android:
// CandidatePolicy::NumeralToLead). `pull` is what the sentence model is off by. Only sentences whose reading stays the same; what
// is a number already is left alone.
// No librime types here; the same file as Android's (tests there: numeral_spans_test.cc).
#include <cstddef>
#include <cstring>
#include <initializer_list>
#include <string>
#include <vector>

namespace cyime::numeral {

struct Span {
  std::size_t at;    // characters from the beginning
  std::string text;  // what stands there as a number
  double pull;       // in units of the sentence model's ln P
};

inline const char* Digit(const std::string& reading) {
  static constexpr const char* kDigits[][2] = {{"yi", "一"}, {"er", "二"}, {"san", "三"}, {"si", "四"}, {"wu", "五"},
                                               {"liu", "六"}, {"qi", "七"}, {"ba", "八"}, {"jiu", "九"}};
  for (const auto& digit : kDigits)
    if (reading == digit[0]) return digit[1];
  return nullptr;
}

// The numbers up to 999 that begin at `at`.
inline std::vector<std::string> Numbers(const std::vector<std::string>& readings, std::size_t at) {
  std::vector<std::string> out;
  const auto is = [&](std::size_t i, const char* reading) { return i < readings.size() && readings[i] == reading; };
  const auto digit = [&](std::size_t i) { return i < readings.size() ? Digit(readings[i]) : nullptr; };
  const std::string first = digit(at) ? digit(at) : "";
  if (!first.empty()) out.push_back(first);
  if (is(at, "liang")) out.push_back("两");
  // [二]十[八]
  const auto tens = [&](const std::string& before, std::size_t ten) {
    out.push_back(before + "十");
    if (const char* one = digit(ten + 1)) out.push_back(before + "十" + one);
  };
  if (is(at, "shi")) tens("", at);
  if (!first.empty() && first != "一" && is(at + 1, "shi")) tens(first, at + 1);
  if ((!first.empty() || is(at, "liang")) && is(at + 1, "bai")) {
    const std::string hundreds = (first.empty() ? std::string("两") : first) + "百";
    out.push_back(hundreds);
    if (const char* next = digit(at + 2)) {
      out.push_back(hundreds + next);
      if (is(at + 3, "shi")) tens(hundreds + next, at + 3);
    }
  }
  return out;
}

inline bool AnyOf(const std::string& text, std::initializer_list<const char*> beginnings) {
  for (const char* word : beginnings)
    if (text.compare(0, std::strlen(word), word) == 0) return true;
  return false;
}

inline bool AnyEnd(const std::string& text, std::initializer_list<const char*> ends) {
  for (const std::string word : ends)
    if (text.size() >= word.size() && text.compare(text.size() - word.size(), word.size(), word) == 0) return true;
  return false;
}

// What is counted by the ninety. `clear`: nothing else reads so, whatever follows.
struct Unit {
  const char* text;
  const char* readings[3];
  bool clear;
};
constexpr Unit kUnits[] = {
    {"平米", {"ping", "mi", ""}, true},   {"平方", {"ping", "fang", ""}, true}, {"厘米", {"li", "mi", ""}, true},
    {"毫升", {"hao", "sheng", ""}, true}, {"公里", {"gong", "li", ""}, true},   {"公斤", {"gong", "jin", ""}, true},
    {"分钟", {"fen", "zhong", ""}, true}, {"多斤", {"duo", "jin", ""}, true},   {"多块", {"duo", "kuai", ""}, true},
    {"多岁", {"duo", "sui", ""}, true},   {"多分", {"duo", "fen", ""}, false},  {"多天", {"duo", "tian", ""}, false},
    {"岁", {"sui", "", ""}, false},       {"斤", {"jin", "", ""}, false},       {"分", {"fen", "", ""}, false},
    {"块", {"kuai", "", ""}, false},      {"天", {"tian", "", ""}, false},      {"度", {"du", "", ""}, false},
    {"秒", {"miao", "", ""}, false}};
// What may come right after a unit: 九十分以上, 九十块钱的油. Not 就是天气, 就是分手了.
inline bool UnitEnds(const std::string& rest) {
  return rest.empty() || AnyOf(rest, {"了", "的", "吗", "吧", "左右", "以上", "以下", "以内", "钱", "放假", "没"});
}

// How many characters from `at` on are those of a number: 三十八, 两百五, 五零二.
inline std::size_t NumberSize(const std::vector<std::string>& characters, std::size_t at) {
  std::size_t size = 0;
  while (at + size < characters.size() && AnyOf(characters[at + size], {"一", "二", "两", "三", "四", "五", "六", "七", "八", "九", "十", "百", "千", "万", "零"})) ++size;
  return size;
}

// `characters` of a sentence and the reading of each, without tones. Each kind says which characters it may take the place of:
// a first version that left it to the sentence model (2026-12-28, not released) was right on the made-up numbers and made
// 八点起 八点七, 打车就是快 打车九十块 and 有三十八度吧 有三十八度八.
inline std::vector<Span> Find(const std::vector<std::string>& characters, const std::vector<std::string>& readings) {
  std::vector<Span> found;
  const std::size_t count = characters.size();
  if (readings.size() != count) return found;
  const auto between = [&](std::size_t at, std::size_t end) {
    std::string text;
    for (; at < end && at < count; ++at) text += characters[at];
    return text;
  };
  const auto reads = [&](std::size_t at, const char* reading) { return at < count && readings[at] == reading; };
  const auto ends = [&](std::size_t at) { return at >= count || AnyOf(between(at, count), {"了", "的", "吗", "左右", "以上", "以下"}); };
  const auto add = [&](std::size_t at, const std::string& text, double pull) {
    const std::string was = between(at, at + text.size() / 3);
    if (was != text) found.push_back({at, text, pull});
  };
  for (std::size_t at = 0; at < count; ++at) {
    const std::string before = between(0, at);
    // 考了就是八分, 体重就是斤, 高度就是厘米: 九十八分, 九十斤, 九十厘米 (2026-12-29). With a digit behind it 就是 may well be
    // meant: 走过去就是六分钟, 我等的就是八分钟, 一口价就是五块 came out as ninety when the model was left to choose (35 made-up sentences: 8
    // wrong, for 4 of 26 with a ninety put right), so only what is measured before it counts. Without a digit hardly anything else
    // can stand there.
    // 奶奶就十二岁: nor is an old man twelve.
    const bool old = AnyEnd(before, {"爷爷", "奶奶", "外公", "外婆", "姥姥", "姥爷", "太爷", "太奶", "老人", "老太太", "老爷子"});
    const bool only_ten = old && between(at, at + 2) == "就十";
    if (reads(at, "jiu") && reads(at + 1, "shi") && (between(at, at + 2) == "就是" || characters[at] == "酒" || only_ten)) {
      const bool points = AnyEnd(before, {"那", "这", "也", "不", "还", "都", "只", "可", "要", "说的", "要的", "答案", "其实", "原来"});
      // 数学就是三分, 体重就是八斤, 爷爷就是一岁了: somebody who says so means the larger number.
      const bool measured = AnyEnd(before, {"考了", "得了", "打了", "语文", "数学", "英语", "物理", "化学", "平均分", "总分", "体重",
                                            "时速", "水温", "气温", "室温", "倒计时", "还剩", "只剩"}) || old ||
                            (before.size() > 6 && AnyEnd(before, {"还有"}));  // 离高考还有; 还有就是三天没来了 says what else there is
      // Not 一共, 总共, 打折后, 这件, 全程, 平均, 最高, 最低: 一共就是三天, 打折后就是五块钱 are said as often as 一共九十三天, and a wrong number
      // is worse than none (2026-12-29, made-up sentences, 26 keys: with these the ones with 就是 fell from 16 to 6 of 22).
      for (const std::size_t digits : {1, 0}) {
        const char* digit = digits && at + 2 < count ? Digit(readings[at + 2]) : nullptr;
        if (digits && !digit) continue;
        const std::string number = std::string("九十") + (digit ? digit : "");
        const bool meant = digits && characters[at + 2] == digit;  // 就是八, not 就是吧
        if (points || (meant && !measured)) continue;
        for (const auto& unit : kUnits) {
          std::size_t end = at + 2 + digits;
          bool same = true;
          for (const char* reading : unit.readings)
            if (*reading) same = same && reads(end, reading), ++end;
          if (only_ten && std::strcmp(unit.text, "岁")) continue;
          if (!same || end > count || (!unit.clear && !UnitEnds(between(end, count)))) continue;
          if (!unit.clear && std::strcmp(unit.text, "块") && AnyOf(between(end, count), {"钱"})) continue;  // 就是金钱
          // 打车就是快, 西瓜就是甜 are what people say of things; 杯子就是碎了 the model tells from 奶奶九十岁了.
          if (!digits && !unit.clear && AnyOf(between(at + 2, count), {"快", "甜", "紧", "近", "进", "妙", "分了"})) continue;
          if (meant && std::strcmp(unit.text, "分钟") == 0) continue;  // 语文就是八分钟的听力
          add(at, number + unit.text, !meant && AnyOf(between(at + 2, count), {"碎"}) ? 1 : 3);
        }
      }
    }
    // 月薪八千就, 这双鞋四百无, 花了一万而: 八千九, 四百五, 一万二 (2026-12-29). A digit behind a round number, where the sentence ends.
    // 八千起, 一百吧, 一百亿 are said as well: they stay. 彩礼要留万一, 报价就万一: the whole number is written otherwise.
    if (at + 1 < count && Digit(readings[at + 1]) && at > 0 && ends(at + 2) && (characters[at] == "百" || characters[at] == "千" || characters[at] == "万")) {
      const std::string digit = Digit(readings[at + 1]), &round = characters[at - 1];
      const char* count_of = reads(at - 1, "liang") ? "两" : Digit(readings[at - 1]);
      const bool number = round == "十" || (count_of && round == count_of);
      if (number && AnyOf(characters[at + 1], {"无", "物", "务", "而", "死", "似", "就", "久", "酒", "其", "气"}))
        add(at - 1, round + characters[at] + digit, 4);
      if (!number && count_of && characters[at] == "万" && AnyOf(round, {"留", "流", "就", "久"}))
        add(at - 1, count_of + characters[at] + digit, 1);
    }
    // 尾号三五七吧, 工号零零无: digits read one by one. 一三五七吧 may be the days somebody comes.
    if (at >= 2 && ends(at + 1) && Digit(readings[at])) {
      std::size_t run = 0;
      while (run < at && (characters[at - run - 1] == "零" || (Digit(readings[at - run - 1]) && characters[at - run - 1] == Digit(readings[at - run - 1])))) ++run;
      if ((run >= 2 && AnyOf(characters[at], {"无", "物", "务", "而", "死", "似", "就", "久", "酒", "其", "气"})) || (run >= 3 && characters[at] == "吧" && AnyEnd(between(0, at - run), {"号", "号是", "码", "码是"})))
        add(at, Digit(readings[at]), characters[at] == "吧" ? 2 : 4);
    }
    // A word whose number is right but which is written as another that reads the same (2026-12-31, r7-pro, 26 keys: 41 of 252 sentences
    // of numbers were wrong). The other word is said with a number as well (给他美金五块, 首富五千万), so each only where a price can stand.
    const std::string two = between(at, at + 2);
    if (two == "美金") {
      const std::size_t size = NumberSize(characters, at + 2), end = at + 2 + size;
      if (size && size <= 3 && between(at + 2, end).find("百") == std::string::npos && end < count && AnyOf(characters[end], {"块", "毛"}) &&
          ((before.empty() && end + 1 < count && Digit(readings[end + 1]) && ends(end + 2)) || AnyEnd(before, {"肉", "菜", "瓜", "果", "鱼", "虾", "蟹", "米", "面", "蛋", "豆", "骨", "鸡", "鸭", "鹅", "蒜", "葱", "姜", "桃", "梨", "枣", "橘子", "橙子", "柚子",
                                             "葡萄", "草莓", "樱桃", "荔枝", "番茄", "茄子", "辣椒", "萝卜", "排骨", "五花"})))
        add(at, "每斤", 5);
    }
    if (two == "首富" || two == "首府") {
      const std::size_t from = at + 2 + (at + 2 < count && AnyOf(characters[at + 2], {"要", "才"})), upto = from + NumberSize(characters, from);
      const std::string much = between(from, upto);
      const std::size_t wan = much.find("万");
      if (wan != std::string::npos && wan > 0 && ((ends(upto) && !AnyOf(between(upto, count), {"的"})) || AnyOf(between(upto, count), {"贷", "月供", "够", "越共"})) &&
          !AnyEnd(before, {"国", "世界", "全球", "亚洲", "当", "成", "是", "省", "市", "县", "里", "个", "的", "前"}))
        add(at, "首付", 5);
    }
    // 六十万月供四千, for 六十万越共四千.
    if (two == "越共" && NumberSize(characters, at + 2) > 1 && ends(at + 2 + NumberSize(characters, at + 2)) && AnyEnd(before, {"万", "贷", "贷款"})) add(at, "月供", 5);
    // 订三张票, 订了两间房, 订一桌. Not 预定, 决定, 肯定.
    if (characters[at] == "定" && !AnyEnd(before, {"预", "决", "约", "肯", "一", "确", "规", "制", "指", "固", "否", "稳", "特", "必", "暂", "商", "拟", "设", "安", "内", "待",
                                                    "不", "未", "坚", "镇", "议", "判", "评", "选", "说", "搞", "鉴", "奠", "假", "限", "法", "锁", "铁", "淡", "笃", "认", "保", "敲", "正", "真", "谈", "嘉", "康", "罗", "签", "测", "断", "注", "价", "价格", "价钱",
                                                    "标准", "平", "武", "既", "审", "核", "鼎", "永", "安"})) {
      const std::size_t from = at + (at + 1 < count && AnyOf(characters[at + 1], {"了", "到", "好"}) ? 2 : 1), end = from + NumberSize(characters, from);
      const std::string rest = between(end, count);
      if (end > from && (AnyOf(rest, {"张票", "张机票", "张车票", "张火车票", "张高铁票", "张电影票", "张门票", "张飞机票", "张船票", "间房", "间客房", "间标间", "间大床房",
                                      "桌", "个包间", "个包厢", "个房间", "个蛋糕", "个民宿", "份外卖", "份蛋糕", "束花"})))
        add(at, "订", 3);
    }
    // 坐九十二路公交, for 做就是二路公交; 做五零二路到医院.
    if (at > 0 && (characters[at - 1] == "坐" || characters[at - 1] == "做" || characters[at - 1] == "左")) {
      const std::size_t size = NumberSize(characters, at);
      if (characters[at - 1] != "坐" && size > 1 && reads(at + size, "lu") && (at + size + 1 == count || AnyOf(between(at + size + 1, count), {"公交", "车", "到", "去", "就到", "回"}))) add(at - 1, "坐", 4);
      for (const auto& number : Numbers(readings, at)) {
        const std::size_t place = at + number.size() / 3;
        if (number.size() > 3 && reads(place, "lu") && AnyOf(between(place + 1, count), {"公交", "车"})) add(at - 1, "坐" + number, 4);
      }
    }
    // 视力零点八, for 实力零点吧.
    if (reads(at, "shi") && reads(at + 1, "li") && AnyOf(two, {"实力", "视力", "势力", "市里", "十里"}) && (reads(at + 2, "ling") || Digit(at + 2 < count ? readings[at + 2] : "")) &&
        reads(at + 3, "dian") && at + 4 < count && Digit(readings[at + 4]) && ends(at + 5))
      add(at, std::string("视力") + (reads(at + 2, "ling") ? "零" : Digit(readings[at + 2])) + "点" + Digit(readings[at + 4]), characters[at + 4] == "儿" ? 6.5 : 4);
    // 一共四位, for 以公司为.
    if (reads(at, "yi") && reads(at + 1, "gong") && at + 3 < count && Digit(readings[at + 2]) && reads(at + 3, "wei") && ends(at + 4) && AnyOf(two, {"以公", "以工", "义工", "一共", "一工"}))
      add(at, std::string("一共") + Digit(readings[at + 2]) + "位", 4);
    // 要九份, for 要纠纷. 要气氛 is something to ask for.
    if (at > 0 && characters[at - 1] == "要" && ends(at + 2) && AnyOf(two, {"纠纷", "就分", "就份", "是分", "是份", "留份", "留分", "无份"}))
      add(at, (reads(at, "shi") ? "十" : std::string(Digit(readings[at]) ? Digit(readings[at]) : "五")) + "份", 3);
    // 十二点一刻见.
    if (at + 1 == count && reads(at, "jian") && AnyOf(characters[at], {"间", "件", "建", "减"}) &&
        before.find("到") == std::string::npos && before.find("点") != std::string::npos &&
        (AnyEnd(before, {"点一刻", "点三刻", "点半"}) || (AnyEnd(before, {"分"}) && NumberSize({before.substr(before.size() - 6, 3)}, 0))))
      add(at, "见", 4);
    // 来了十九个人, for 来了是九个人. 来了是一位老师, 来了是三个男的 are said.
    if (characters[at] == "是" && at + 1 < count && Digit(readings[at + 1]) && !reads(at + 1, "yi") && AnyEnd(before, {"来了", "去了", "请了", "招了", "报了"}))
      for (const std::string people : {"个人", "位"})
        if (AnyOf(between(at + 2, count), {people.c_str()}) && ends(at + 2 + people.size() / 3)) add(at, std::string("十") + Digit(readings[at + 1]), 2);
    // 四车厢十二排, for 四车厢是二排.
    if (characters[at] == "是" && at + 2 < count && Digit(readings[at + 1]) && characters[at + 2] == "排" && ends(at + 3) && at >= 3 && between(at - 2, at) == "车厢" && NumberSize({characters[at - 3]}, 0))
      add(at, std::string("十") + Digit(readings[at + 1]), 3);
    // 数学九十八, for 数学就是吧.
    if (two == "就是" && at + 3 == count && Digit(readings[at + 2]) && AnyOf(characters[at + 2], {"吧", "把", "无", "儿", "起", "久", "酒", "就"}) &&
        (before == "语文" || before == "数学" || before == "英语" || before == "物理" || before == "化学"))  // 你不想学数学就是吧
      add(at, std::string("九十") + Digit(readings[at + 2]), 4);
    // 鞋子三十七码, for 鞋子三十七吗.
    if (at + 1 == count && reads(at, "ma") && characters[at] != "码" && AnyOf(before, {"鞋", "裤", "裙", "腰围", "他穿", "她穿", "我穿"})) {
      std::size_t run = 0;
      while (run < at && NumberSize({characters[at - run - 1]}, 0)) ++run;
      const std::string worn = between(at - run, at);
      if ((run == 2 || (run == 3 && Digit(readings[at - 1]))) && AnyOf(worn, {"二十", "三十", "四十"})) add(at, "码", 3);
    }
    // 月薪八千一, for 月薪八千亿; 市值八千亿 stays.
    if (at > 1 && AnyOf(characters[at], {"亿", "以"}) && ends(at + 1) && AnyOf(characters[at - 1], {"百", "千", "万"})) {
      std::size_t from = at;
      while (from > 0 && NumberSize({characters[from - 1]}, 0)) --from;
      const std::string paid = between(0, from);
      for (const char* pay : {"月薪", "工资", "底薪", "房租", "月租", "学费", "生活费", "彩礼", "首付", "押金"}) {
        const std::size_t place = paid.rfind(pay);
        if (place == std::string::npos || paid.find("全国") != std::string::npos || (paid.size() != place + std::strlen(pay) && !AnyEnd(paid, {"要", "才", "是", "有", "给", "到手", "涨到", "就", "都", "交", "交了", "发了", "一个月"}))) continue;
        add(at, "一", 6);
        break;
      }
    }
    // 体重九十二斤, for 体重就十二斤.
    if (two == "就十" && AnyEnd(before, {"体重"})) {
      const char* digit = at + 2 < count ? Digit(readings[at + 2]) : nullptr;
      const std::size_t end = at + 2 + (digit && characters[at + 2] == digit);
      if (between(end, end + 1) == "斤" && ends(end + 1)) add(at, end > at + 2 ? std::string("九十") + digit : "九十", 2);
    }
    for (const auto& number : Numbers(readings, at)) {
      const std::size_t size = number.size() / 3, place = at + size;
      const std::string was = between(at, place), unit = place < count ? characters[place] : std::string();
      // The digit behind a number and a unit that are there already: 三十八度无, 十九块死了.
      if (was == number && place + 1 < count && ends(place + 2)) {
        const std::string& last = characters[place + 1];
        const char* digit = Digit(readings[place + 1]);
        const bool fever = AnyEnd(before, {"发烧", "烧到", "高烧", "低烧", "体温", "体温是", "烧到了"});
        if (digit && unit == "度" && (AnyOf(last, {"无", "物", "务", "而", "死", "似"}) || (fever && AnyOf(last, {"吧", "起", "气", "就", "久", "酒", "儿", "以", "已", "意", "亿"}))))
          add(at, number + unit + digit, fever && digit == std::string("九") ? 5 : 4);
        // 要死一块死, 咱俩一块儿: together.
        if (digit && (unit == "块" || unit == "米") && number != "一" && AnyOf(last, {"无", "物", "务", "而", "死", "似"}))
          add(at, number + unit + digit, 3);
      }
      // 无尽无量: 五斤五两.
      if (size == 1 && reads(place, "jin") && place + 1 < count && Digit(readings[place + 1]) && reads(place + 2, "liang"))
        add(at, number + "斤" + Digit(readings[place + 1]) + "两", 2);
      // 空调开始一度: 开十一度.
      if (size == 2 && AnyEnd(before, {"开"}) && unit == "度" && characters[at] == "始" && characters[at + 1] == number.substr(3))
        add(at, number + unit, 3);
      // 涨到就快死了: 九块四. Behind a price only, 我就快死了 is one.
      if (size == 1 && reads(place, "kuai") && was != number && AnyEnd(before, {"涨到", "降到", "跌到", "卖到", "买到", "涨到了", "降到了", "跌到了"})) {
        add(at, number + "块", 1);
        if (place + 1 < count && Digit(readings[place + 1]) && ends(place + 2)) add(at, number + "块" + Digit(readings[place + 1]), 3);
      }
      // 买吧瓶水, 抢了吧毛: no 吧 stands there.
      if (size == 1 && was == "吧" && !before.empty() &&
          ((unit == "瓶" && AnyOf(between(place + 1, count), {"水", "酒", "啤", "白", "红", "奶", "牛", "可", "饮", "矿", "果", "油", "药"})) ||
           (unit == "毛" && (place + 1 == count || AnyOf(characters[place + 1], {"钱", "了"})))))
        add(at, number + unit, unit == "毛" ? 4 : 1);  // 抢了吧毛 is nothing at all
    }
  }
  return found;
}

}  // namespace cyime::numeral
