// 学过的词怎么查（user_dictionary.cc 的 DfsLookup，2026-12-27）。直接运行：./user_lookup_test <还不存在的目录>
// 1. 随机造词、随机造「哪几个键读成哪个音节」，查出来的和一条一条比出来的一样；学了新词、删了词以后也一样。
// 2. cyime_unmixed_words：只要整个打全、整个打首字母、打全只差最后一个键的词，和 table.cc 一样。
// 3. 记着的次数（UserDbValue）照原样读，读不懂的照旧处理。
// 4. 不逐个音节去库里找：九键一个键是几十个音节的首字母，词库大了，停一下要找十几万次，几百次里才有一次找得到。
#include <rime/algo/syllabifier.h>
#include <rime/dict/level_db.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/dict/user_dictionary.h>
#include <cstdio>
#include <filesystem>
#include <functional>
#include <map>
#include <random>
#include <set>

using namespace rime;

namespace {
size_t jumps = 0;

// 数一数在库里找了多少次。
class CountingAccessor : public DbAccessor {
 public:
  explicit CountingAccessor(an<DbAccessor> real) : real_(std::move(real)) {}
  bool Reset() override { return real_->Reset(); }
  bool Jump(const string& key) override { ++jumps; return real_->Jump(key); }
  bool GetNextRecord(string* key, string* value) override { return real_->GetNextRecord(key, value); }
  bool exhausted() override { return real_->exhausted(); }
 private:
  an<DbAccessor> real_;
};

class CountingDb : public LevelDb {
 public:
  using LevelDb::LevelDb;
  an<DbAccessor> Query(const string& key) override {
    auto real = LevelDb::Query(key);
    return real ? New<CountingAccessor>(real) : nullptr;
  }
};

using Found = std::set<std::pair<size_t, string>>;
using Words = std::map<string, vector<int>>;  // 词 → 音节

// 照定义一条一条比：这些键从头能不能读成这个词，读到哪里为止。
Found OneByOne(const SyllableGraph& graph, const Words& words, size_t start = 0) {
  Found found;
  for (const auto& [text, code] : words) {
    // how：1 整个打全，2 整个首字母，3 打全只差最后一个键；0 不管怎么打。
    const std::function<void(size_t, size_t, int)> read = [&, &text = text, &code = code](size_t depth, size_t from, int how) {
      if (depth == code.size()) {
        if (how == 3 && from != graph.interpreted_length) return;
        if (how == 2 && code.size() == 1 && from != graph.interpreted_length) return;
        found.insert({from, text});
        return;
      }
      const auto row = graph.edges.find(from);
      if (row == graph.edges.end()) return;
      const bool initial = how == 2 || (how == 3 && depth + 1 == code.size());
      for (const auto& end : row->second) {
        const auto edge = end.second.find(code[depth]);
        if (edge == end.second.end()) continue;
        if (how && (edge->second.type == kAbbreviation) != initial) continue;
        read(depth + 1, end.first, how);
      }
    };
    if (graph.cyime_unmixed_words) for (int how = 1; how <= 3; ++how) read(0, start, how);
    else read(0, start, 0);
  }
  return found;
}

Found ByLookup(UserDictionary& user, const SyllableGraph& graph, size_t start = 0) {
  Found found;
  if (const auto result = user.Lookup(graph, start))
    for (auto& end : *result)
      for (auto& entries = end.second; !entries.exhausted(); entries.Next())
        found.insert({static_cast<size_t>(end.first), entries.Peek()->text});
  return found;
}
}  // namespace

int main(int argc, char** argv) {
  if (argc != 2 || !std::filesystem::create_directory(argv[1])) return 1;
  const auto root = rime::path(argv[1]);
  int failures = 0;
  const auto check = [&](bool ok, const char* what) { if (!ok) { ++failures; std::printf("不对：%s\n", what); } };
  // 有的音节是别的音节的开头（a、an、ang、xi、xian），字母的先后和库里带空格的先后要对得上。
  const Syllabary syllabary{"a", "ai", "an", "ang", "ba", "bai", "ban", "bang", "bi", "bian", "bie", "bin", "da", "dai", "dan",
                            "de", "di", "dian", "e", "en", "ga", "gai", "ge", "gen", "xi", "xia", "xian", "xiang", "xin", "yi"};
  const int syllables = static_cast<int>(syllabary.size());
  auto table = New<Table>(root / "test.table.bin");
  auto prism = New<Prism>(root / "test.prism.bin");
  if (!table->Build(syllabary, {}, 0) || !table->Save() || !table->Load() || !prism->Build(syllabary)) return 2;
  auto db = New<CountingDb>(root / "test.userdb", "test", "userdb");
  UserDictionary user("test", db);
  user.Attach(table, prism);
  if (!user.Load()) return 3;

  std::mt19937 random(20261227);
  const auto pick = [&](int n) { return static_cast<int>(random() % static_cast<unsigned>(n)); };
  Words words;
  const auto learn = [&](int count) {
    for (int i = 0; i < count; ++i) {
      DictEntry entry;
      for (int n = 1 + pick(5); n > 0; --n) entry.code.push_back(pick(syllables));
      entry.text = "w" + std::to_string(words.size());
      if (!user.UpdateEntry(entry, 1)) return false;
      words[entry.text] = {entry.code.begin(), entry.code.end()};
    }
    return true;
  };
  // mixed：每个键另外读成好几个音节的首字母，和九键一样。
  const auto graph_of = [&](size_t keys, bool mixed) {
    SyllableGraph graph;
    graph.input_length = graph.interpreted_length = keys;
    for (size_t at = 0; at < keys; ++at) {
      for (int i = 0; i < 6; ++i) {
        const size_t end = std::min(keys, at + 1 + (mixed ? 1 : 0) + static_cast<size_t>(pick(3)));
        auto& edge = graph.edges[at][end][pick(syllables)];
        edge.type = kNormalSpelling;
        edge.end_pos = end;
      }
      if (!mixed) continue;
      const int first = pick(syllables - 12);
      for (int id = first; id < first + 12; ++id) {
        auto& row = graph.edges[at][at + 1];
        if (row.count(id)) continue;
        row[id].type = kAbbreviation;
        row[id].end_pos = at + 1;
      }
    }
    for (auto& from : graph.edges)
      for (auto end = from.second.rbegin(); end != from.second.rend(); ++end)
        for (auto& edge : end->second) graph.indices[from.first][edge.first].push_back(&edge.second);
    graph.cyime_unmixed_words = mixed;
    return graph;
  };
  size_t found_words = 0;
  const auto compare = [&](int times, const char* when) {
    for (int i = 0; i < times && !failures; ++i) {
      const auto graph = graph_of(2 + static_cast<size_t>(pick(9)), i % 2);
      const size_t start = static_cast<size_t>(pick(2));
      const auto wanted = OneByOne(graph, words, start);
      Found found;
      if (pick(2)) {  // 一次按键里几个起点共用一个游标
        UserDictionary::Batch batch(&user);
        ByLookup(user, graph, 1 - start);
        found = ByLookup(user, graph, start);
      } else {
        found = ByLookup(user, graph, start);
      }
      found_words += wanted.size();
      if (wanted == found) continue;
      std::printf("%s，第 %d 次：应有 %zu 个，查出 %zu 个\n", when, i, wanted.size(), found.size());
      check(false, "查出来的词");
      return;
    }
  };
  compare(4, "一个词也没学过");
  check(learn(40), "学不进去");
  compare(300, "学了 40 个");
  // 一次上屏还没写进库的时候查（同一次上屏的后一段要看有没有别的词让位），查不到刚学的；写进去以后要查得到，不能一直当成没有。
  {
    DictEntry entry;
    entry.text = "w" + std::to_string(words.size());
    // 开头两个字别的词都没有
    const auto begins = [&](int a, int b) { return std::any_of(words.begin(), words.end(), [&](const auto& w) {
      return w.second.size() > 1 && w.second[0] == a && w.second[1] == b; }); };
    int second = 0;
    while (begins(3, second)) ++second;
    for (int id : {3, second, 5}) entry.code.push_back(id);
    SyllableGraph graph;
    graph.input_length = graph.interpreted_length = entry.code.size();
    for (size_t at = 0; at < entry.code.size(); ++at) {
      auto& edge = graph.edges[at][at + 1][entry.code[at]];
      edge.type = kNormalSpelling;
      edge.end_pos = at + 1;
      graph.indices[at][entry.code[at]].push_back(&edge);
    }
    check(user.NewTransaction() && user.UpdateEntry(entry, 1), "学不进去");
    ByLookup(user, graph);
    check(user.CommitPendingTransaction(), "写不进去");
    words[entry.text] = {entry.code.begin(), entry.code.end()};
    check(ByLookup(user, graph) == OneByOne(graph, words), "上屏途中查过一次，写进去以后就查不到了");
  }
  for (int i = 0; i < 60; ++i) { check(learn(1), "学不进去"); compare(4, "学一个查几次"); }
  check(learn(2500), "学不进去");
  compare(300, "学了两千多个");
  for (int i = 0; i < 40; ++i) {
    auto gone = words.begin();
    std::advance(gone, pick(static_cast<int>(words.size())));
    DictEntry entry;
    entry.text = gone->first;
    entry.code.assign(gone->second.begin(), gone->second.end());
    check(user.Forget(entry), "删不掉");
    words.erase(gone);
    compare(4, "删一个查几次");
  }
  check(failures || found_words > 20000, "题太少");

  // 库里有几千个词，八个键、每个键十来个首字母：以前一次查三万多次，现在和查得到的开头差不多多。
  size_t beginnings = 0, before = jumps;
  for (int i = 0; i < 20; ++i) {
    const auto graph = graph_of(8, true);
    std::set<vector<int>> seen;
    for (const auto& word : OneByOne(graph, words)) {
      const auto& code = words.at(word.second);
      for (size_t n = 1; n <= code.size(); ++n) seen.insert({code.begin(), code.begin() + static_cast<long>(n)});
    }
    beginnings += seen.size();
    ByLookup(user, graph);
  }
  std::printf("找了 %zu 次，查得到的开头 %zu 个\n", jumps - before, beginnings);
  check(jumps - before < beginnings * 4, "在库里找得太多");

  const auto read = [](const char* text, int commits, double dee, TickCount tick, double lee, double cee) {
    UserDbValue v;
    return v.Unpack(text) && v.commits == commits && v.dee == dee && v.tick == tick && v.lee == lee && v.cee == cee;
  };
  check(read("c=3 d=0.5 t=7 l=2.25 r=1.5", 3, 0.5, 7, 2.25, 1.5), "五样都有");
  check(read("c=1 d=1.60653 t=12", 1, 1.60653, 12, -1, -1), "旧版写的只有三样");
  check(read("c=-2 d=20000 t=9 l=0 r=0", -2, 10000, 9, 0, 0), "删掉的词；太大的数");
  check(read("x=1 c=4  d=2 t=9 r=abc", 4, 2, 9, -1, -1), "不认得的、读不出的跳过，词还在");
  check(!UserDbValue().Unpack("c=abc d=1 t=1") && !UserDbValue().Unpack("c=99999999999 d=1 t=1"), "次数坏了的不认");
  if (!failures) std::puts("学过的词怎么查：都对");
  return failures ? 4 : 0;
}
