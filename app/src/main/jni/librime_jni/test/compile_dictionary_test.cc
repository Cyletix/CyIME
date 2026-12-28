// 编词库（#980：换了版本第一次弹键盘，词库要重编，手机上半分钟）改快以后，编出来的和原来的办法逐字节一样。
// 原来的办法照抄在这里当对照：每条拼写规则把整张表重建一遍；每个词一个对象，再放进一层套一层的表。argv[1]：还不存在的目录。
#include <compact_entries.h>
#include <pattern_hint.h>
#include <rime/algo/algebra.h>
#include <rime/algo/calculus.h>
#include <rime/algo/encoder.h>
#include <rime/dict/dict_settings.h>
#include <rime/dict/entry_collector.h>
#include <rime/dict/preset_vocabulary.h>
#include <rime/dict/table.h>
#include <sys/resource.h>
#include <cfloat>
#include <cmath>
#include <csignal>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <random>

using namespace rime;

namespace {
int failures = 0;
void Check(bool ok, const string& what) {
  if (!ok) {
    ++failures;
    std::printf("没过：%s\n", what.c_str());
  }
}
std::mt19937 random_source(980);
int Pick(int count) { return static_cast<int>(random_source() % count); }

const vector<string> kRules = {
    "erase/^hm$/", "abbrev/^([a-z]).+$/$1/", "abbrev/^([zcs]h).+$/$1/", "derive/^([jqxy])u/$1v/", "fuzz/^zh/z/",
    "fuzz/^z(?!h)/zh/", "derive/ang$/an/", "derive/([aeiou])ng$/$1gn/", "xform/^shuang$/uu/", "derive/^shi$/si/",
    "fuzz/^ren$/len/", "fuzz/^len$/ren/", "xlit/abcde/bcdea/", "derive/(?<!z)h/g/", "derive/\\./dian/",
    "derive/♯/sharp/", "derive/[^a-z]//", "derive/^.{2,}$/\\U$0/", "derive/a|e/o/", "derive/x+y*/q/",
    "derive/-/hyphen/", "xform/^ta$/de/", "derive/^de$/ta/correction", "abbrev/^(.).*$/$1/", "derive/o{1,2}/u/",
    "erase/^ng$/", "xform/^le$//", "derive/^A$/a/", "derive/(sh|zh)/$1$1/", "derive/n/ne/", "derive/\\d/N/",
    "xform/'//", "derive/^(ge|ta)$/te/", "derive/[.]//", "erase/^[^a-z].*$/", "xform/^(.*)i$/i$1/", "derive/[]x]/y/",
    "derive/[[:upper:]]/z/", "derive/(?i)SH/x/", "derive/u?a/w/", "derive/\\bn/m/", "derive/^/v/", "derive/^a$/q\\nr/", "derive/^q$/w/",
    "derive/^y[\\c]q]/x/"};
const vector<string> kSyllables = {"de", "yi", "shi", "le", "wo", "bu", "ren", "zai", "ta", "you", "zhe", "ge", "shang",
    "men", "lai", "dao", "A", "B1", "x-y", "e'r", "ang", "1", "2.0", "♯", "ng", "hm", "zhuang", "shuang", "nü", "x]", "a", "a\rb", "yq"};

an<ConfigList> SomeRules() {
  auto rules = New<ConfigList>();
  for (int n = Pick(12) + 1; n > 0; --n) rules->Append(New<ConfigValue>(kRules[Pick(kRules.size())]));
  return rules;
}

// Projection::Apply(Script*) 原来的样子。
bool RebuildForEachRule(const vector<an<Calculation>>& rules, Script* value) {
  bool modified = false;
  for (const auto& rule : rules) {
    Script temp;
    for (const auto& v : *value) {
      Spelling s(v.first);
      if (rule->Apply(&s)) {
        modified = true;
        if (!rule->deletion()) temp.Merge(v.first, SpellingProperties(), v.second);
        if (rule->addition() && !s.str.empty()) temp.Merge(s.str, s.properties, v.second);
      } else {
        temp.Merge(v.first, SpellingProperties(), v.second);
      }
    }
    value->swap(temp);
  }
  return modified;
}

string Print(const Script& script) {
  string text;
  for (const auto& v : script) {
    text += v.first + ":";
    for (const auto& s : v.second)
      text += s.str + "," + std::to_string(s.properties.type) + "," + std::to_string(s.properties.credibility) + "," +
              s.properties.tips + "," + std::to_string(s.properties.is_correction) + ";";
    text += "\n";
  }
  return text;
}

void Algebra() {
  Calculus calculus;
  int spelled = 0;
  for (int round = 0; round < 3000; ++round) {
    auto list = SomeRules();
    vector<an<Calculation>> rules;
    string shown;
    for (size_t i = 0; i < list->size(); ++i) {
      rules.emplace_back(calculus.Parse(list->GetValueAt(i)->str()));
      shown += " " + list->GetValueAt(i)->str();
    }
    Script before, after;
    for (const auto& s : kSyllables)
      if (Pick(3)) before.AddSyllable(s), after.AddSyllable(s);
    Projection projection;
    projection.Load(list);
    const bool a = RebuildForEachRule(rules, &before), b = projection.Apply(&after);
    spelled += after.size();
    if (a != b || Print(before) != Print(after)) {
      Check(false, "拼写规则" + shown);
      return;
    }
  }
  std::printf("拼写规则：3000 组，共 %d 种拼法，一样\n", spelled);
}

void Hints() {
  int ruled_out = 0;
  vector<string> patterns = {"^abc$", "a.c", "^a\\.b$", "ab*c", "ab+c", "a(b|c)d", "[ab]c", "a\\|b", "x{2}y", "(?:ab)c", "a\\db",
                             "^a$|^b$", "[^]]a", "[a\\]]b", "^\\$a$", "a??b", "a$b", "^ab?$", "(a)", "a{0,1}b", "\\x41", "\\Qa.b\\E", "é",
                             "a[\\c]b]", "(\\Q)a(\\E)*b"};
  for (const auto& rule : kRules)
    if (const size_t start = rule.find('/'); rule.compare(0, 4, "xlit")) patterns.push_back(rule.substr(start + 1, rule.find('/', start + 1) - start - 1));
  const string letters = "aabbccxxyzhnghAS.|]$1- ";
  for (const auto& pattern : patterns) {
    const cyime::PatternHint hint(pattern);
    const boost::regex regex(pattern);
    for (int n = 0; n < 4000; ++n) {
      string text;
      if (n < static_cast<int>(kSyllables.size())) text = kSyllables[n];
      else for (int i = Pick(6); i >= 0; --i) text += letters[Pick(letters.size())];
      if (n % 50 == 49) text = hint.literal();
      const bool matches = boost::regex_search(text, regex);
      ruled_out += hint.RulesOut(text);
      if (matches && hint.RulesOut(text)) return Check(false, "说不会配上，其实配得上：" + pattern + " " + text);
      if (hint.is_literal() && !cyime::PatternHint::HasLineBreak(text) && matches != (text == hint.literal())) return Check(false, "不只配一个：" + pattern + " " + text);
    }
  }
  Check(cyime::PatternHint("^bang$").literal() == "bang" && cyime::PatternHint("\\+").needed() == "+", "认得出只配一个的、要有某个字符的");
  std::printf("看规则先排除：%d 次，没有排错的\n", ruled_out);
}

// EntryCollector 原来的样子。
struct OldEntry {
  RawCode raw_code;
  string text;
  double weight;
};
class OldCollector : public PhraseCollector {
 public:
  Syllabary syllabary;
  vector<OldEntry> entries;
  void Collect(const path& file) {
    std::ifstream in(file.c_str());
    DictSettings settings;
    settings.LoadDictHeader(in);
    const int text = settings.GetColumnIndex("text"), code = settings.GetColumnIndex("code"), weight = settings.GetColumnIndex("weight");
    vector<pair<string, string>> queue;
    bool comments = true;
    for (string line; std::getline(in, line);) {
      line.erase(line.find_last_not_of(" \t\r\n\f\v") + 1);
      if (line.empty()) continue;
      if (comments && line[0] == '#') {
        if (line == "# no comment") comments = false;
        continue;
      }
      vector<string> row(1);
      for (char c : line)
        if (c == '\t') row.emplace_back();
        else row.back().push_back(c);
      auto at = [&](int column) { return column >= 0 && column < static_cast<int>(row.size()) ? row[column] : string(); };
      if (at(text).empty()) continue;
      if (at(code).empty()) queue.emplace_back(at(text), at(weight));
      else CreateEntry(at(text), at(code), at(weight));
    }
    ScriptEncoder encoder(this);
    for (const auto& phrase : queue) encoder.EncodePhrase(phrase.first, phrase.second);
  }
  void CreateEntry(const string& word, const string& code_str, const string& weight_str) override {
    OldEntry e;
    e.raw_code.FromString(code_str);
    e.text = word;
    e.weight = 0.0;
    if (!weight_str.empty() && weight_str.back() != '%') {
      try {
        e.weight = std::stod(weight_str);
      } catch (...) {
      }
    }
    for (const string& s : e.raw_code) syllabary.insert(s);
    if (e.raw_code.size() == 1) {
      auto& codes = words_[word];
      for (const auto& p : codes)
        if (p.first == code_str) return;
      codes.emplace_back(code_str, e.weight);
      total_[word] += e.weight;
    }
    entries.push_back(e);
  }
  bool TranslateWord(const string& word, vector<string>* result) override {
    auto w = words_.find(word);
    if (w == words_.end()) return false;
    std::sort(w->second.begin(), w->second.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
    for (const auto& v : w->second)
      if (!(v.second < total_[word] * 0.05)) result->push_back(v.first);
    return true;
  }

 private:
  map<string, vector<pair<string, double>>> words_;
  map<string, double> total_;
};

string ReadFile(const path& file) {
  std::ifstream in(file.c_str(), std::ios::binary);
  return string(std::istreambuf_iterator<char>(in), {});
}

void WriteDictionary(const path& file, bool by_weight) {
  const vector<string> characters = {"的", "一", "是", "了", "我", "不", "人", "在", "他", "有", "这", "个", "上", "们", "来", "到"};
  const vector<string> weights = {"", "", "7", "1200", "65536", "0", "3.25", "1e5", "-3", "abc", "007", "x%", "99999999999999999999", " 5"};
  auto syllable = [&] { return kSyllables[Pick(kSyllables.size())]; };
  auto weight = [&] { return weights[Pick(weights.size())]; };
  std::ofstream out(file.c_str(), std::ios::binary);
  out << "# 测试\n---\nname: t\nversion: '1'\nsort: " << (by_weight ? "by_weight" : "original") << "\n...\n";
  vector<string> rows;
  for (const auto& c : characters)
    for (int n = Pick(3); n >= 0; --n) rows.push_back(c + "\t" + (Pick(12) ? syllable() : " " + syllable() + " ") + "\t" + weight());
  for (int n = 200 + Pick(1500); n > 0; --n) {
    string text, code;
    const int length = 1 + Pick(Pick(9) + 1);
    for (int i = 0; i < length; ++i) {
      text += characters[Pick(characters.size())];
      code += (i ? Pick(9) ? " " : "  " : "") + syllable();
    }
    if (!Pick(60)) for (int i = 0; i < 33; ++i) text += "的";
    rows.push_back(text + "\t" + (Pick(2) ? code : "") + "\t" + weight() + (Pick(30) ? "" : " \r"));
  }
  for (const char* odd : {"", "#注", "\t", "\tde\t1", "的", "的\t", "   ", "# no comment", "iPhone\tA B1\t3", "Ab"}) rows.insert(rows.begin() + Pick(rows.size()), odd);
  for (const auto& row : rows) out << row << "\n";
}

void Dictionaries(const std::filesystem::path& root) {
  size_t words = 0;
  for (int round = 0; round < 60; ++round) {
    const bool by_weight = round % 4 != 3;
    const path source(root / "t.dict.yaml"), old_file(root / "old.table.bin"), new_file(root / "new.table.bin");
    WriteDictionary(source, by_weight);

    OldCollector old;
    old.Collect(source);
    map<string, SyllableId> ids;
    for (const auto& s : old.syllabary) ids.emplace(s, static_cast<SyllableId>(ids.size()));
    Vocabulary vocabulary;
    for (const auto& r : old.entries) {
      auto e = New<ShortDictEntry>();
      for (const auto& s : r.raw_code) e->code.push_back(ids[s]);
      e->text = r.text;
      e->weight = std::log(r.weight > 0 ? r.weight : DBL_EPSILON);
      if (auto* list = vocabulary.LocateEntries(e->code)) list->push_back(e);
    }
    if (by_weight) vocabulary.SortHomophones();
    Table old_table(old_file);
    Check(old_table.Build(old.syllabary, vocabulary, old.entries.size(), 7) && old_table.Save(), "原来的办法编得出");

    DictSettings settings;
    {
      std::ifstream in(source.c_str());
      settings.LoadDictHeader(in);
    }
    EntryCollector collector;
    collector.Configure(&settings);
    collector.Collect(vector<path>{source});
    vector<SyllableId> numbers;
    for (const auto& s : collector.syllable_names) numbers.push_back(ids[s]);
    collector.entries.Renumber(numbers);
    for (size_t i = 0; i < collector.entries.size(); ++i) {
      const double weight = collector.entries.weight(i);
      collector.entries.set_weight(i, std::log(weight > 0 ? weight : DBL_EPSILON));
    }
    cyime::SortedEntries sorted(std::move(collector.entries), by_weight);
    Table new_table(new_file);
    Check(new_table.Build(collector.syllabary, &sorted, collector.num_entries, 7) && new_table.Save(), "现在的办法编得出");
    words += old.entries.size();
    if (collector.syllabary != old.syllabary || collector.num_entries != old.entries.size() || ReadFile(old_file) != ReadFile(new_file))
      return Check(false, "第 " + std::to_string(round) + " 份词库编出来不一样");
  }
  std::printf("词库：60 份、%zu 条，逐字节一样\n", words);
}
// 每个字读音都多、最后一个字没人认得：以前所有组合都试一遍，看着像卡死。
void DeadEnds(const std::filesystem::path& root) {
  const path source(root / "dead.dict.yaml");
  {
    std::ofstream out(source.c_str());
    out << "---\nname: d\nversion: '1'\n...\n";
    for (char c = 'a'; c < 'i'; ++c) out << "的\t" << c << "\t1\n";
    for (int n = 0; n < 30; ++n) out << "的";
    out << "龘\t\t1\n的的\t\t1\n";
  }
  DictSettings settings;
  std::ifstream in(source.c_str());
  settings.LoadDictHeader(in);
  EntryCollector collector;
  collector.Configure(&settings);
  collector.Collect(vector<path>{source});
  Check(collector.num_entries == 8 + 32, "拼不通的词条马上放弃，别的照常");
}
// 写不下（这里用文件大小上限代替磁盘满）：报失败，不许把进程带走。以前是没人接的异常，或者写到一半被系统杀掉。
void NoSpace(const std::filesystem::path& root) {
  std::signal(SIGXFSZ, SIG_IGN);
  rlimit before;
  getrlimit(RLIMIT_FSIZE, &before);
  const rlimit small{64 << 10, before.rlim_max};
  Syllabary syllabary = {"a", "b"};
  auto entries = [] {
    cyime::CompactEntries words;
    const SyllableId code[] = {0, 1, 0, 1, 1};
    for (int i = 0; i < 40000; ++i) {
      const string text = "词" + std::to_string(i);
      words.Add(text.data(), text.size(), code, 1 + i % 5, i);
    }
    return words;
  };
  for (const bool full : {true, false}) {
    cyime::SortedEntries sorted(entries(), true);
    setrlimit(RLIMIT_FSIZE, full ? &small : &before);
    Table table(path(root / "full.table.bin"));
    const bool built = table.Build(syllabary, &sorted, 40000, 7) && table.Save();
    setrlimit(RLIMIT_FSIZE, &before);
    Check(built == !full, full ? "写不下时报失败" : "写得下时照常");
    table.Remove();
  }
  { std::ofstream(root / "empty.table.bin"); }
  Table empty(path(root / "empty.table.bin"));
  Check(!empty.Load(), "空文件读不了，不抛异常");
}
}  // namespace

int main(int argc, char** argv) {
  if (argc != 2 || !std::filesystem::create_directory(argv[1])) return 1;
  Hints();
  Algebra();
  Dictionaries(argv[1]);
  DeadEnds(argv[1]);
  NoSpace(argv[1]);
  return failures ? 2 : 0;
}
