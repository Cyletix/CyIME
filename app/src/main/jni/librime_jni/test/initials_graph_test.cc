// 九键一句里夹着简拼时首字母的读法怎么留（syllabifier.cc）：
// 1. 长一点的输入里，能读成拼全音节的地方不再留首字母；只在混合词里出现的音节（P一 的 Pyi = 794）不算读成了拼全的音节，不然
//    「还是这个个」（4 7 943 43 43）的 7 就没有首字母可读，整句一句也拼不出来，以前候选里只剩「个」。
// 2. KeepInitials：每个键的首字母读法都留着（停一下另拼夹着简拼的句子）；带 settle 时照 1 去掉。
#include <rime/algo/algebra.h>
#include <rime/algo/syllabifier.h>
#include <rime/dict/prism.h>
#include <cstdio>
#include <filesystem>

int main() {
  int failures = 0;
  const auto check = [&](bool ok, const char* what) { if (!ok) { ++failures; std::printf("不对：%s\n", what); } };
  // 音节按名字排：Pyi 0，e 1，ge 2，hai 3，shi 4，zhe 5。
  const rime::Syllabary syllabary{"Pyi", "e", "ge", "hai", "shi", "zhe"};
  rime::Script script;
  const auto spell = [&](const char* keys, const char* syllable, rime::SpellingType type) {
    rime::Spelling spelling{std::string(syllable)};
    spelling.properties.type = type;
    script[keys].push_back(spelling);
  };
  for (const auto& [keys, syllable] : {std::pair{"794", "Pyi"}, {"3", "e"}, {"43", "ge"}, {"424", "hai"}, {"744", "shi"}, {"943", "zhe"}})
    spell(keys, syllable, rime::kNormalSpelling);
  for (const auto& [keys, syllable] : {std::pair{"4", "ge"}, {"4", "hai"}, {"7", "shi"}, {"9", "zhe"}})
    spell(keys, syllable, rime::kAbbreviation);
  const auto file = std::filesystem::temp_directory_path() / "cyime_initials_graph_test.prism.bin";
  rime::Prism prism{rime::path(file)};
  check(prism.Build(syllabary, &script), "建不出拼写表");

  const std::string input = "479434343";
  const auto reads = [](const rime::SyllableGraph& graph, size_t from, size_t to, rime::SyllableId id) {
    const auto row = graph.edges.find(from);
    if (row == graph.edges.end()) return false;
    const auto end = row->second.find(to);
    return end != row->second.end() && end->second.count(id) > 0;
  };
  const auto alone = [](rime::SyllableId id) { return id != 0; };
  {
    rime::Syllabifier syllabifier(" '");
    syllabifier.SetStandsAlone(alone);
    rime::SyllableGraph graph;
    check(syllabifier.BuildSyllableGraph(input, prism, &graph) == static_cast<int>(input.size()), "没读到底");
    check(reads(graph, 0, 1, 3) && reads(graph, 1, 2, 4) && reads(graph, 2, 5, 5), "还是这：两个首字母要读得出来");
    check(!reads(graph, 5, 6, 2), "拼得全的 43 不再留首字母");
  }
  {
    rime::Syllabifier syllabifier(" '");
    syllabifier.SetStandsAlone(alone);
    syllabifier.KeepInitials(false);
    rime::SyllableGraph graph;
    syllabifier.BuildSyllableGraph("43943", prism, &graph);
    check(reads(graph, 0, 1, 3) && reads(graph, 0, 2, 2) && reads(graph, 2, 5, 5), "拼得全的键也留着首字母");
  }
  {
    rime::Syllabifier syllabifier(" '");
    rime::SyllableGraph graph;
    syllabifier.BuildSyllableGraph("43943", prism, &graph);
    check(!reads(graph, 0, 1, 3) && reads(graph, 0, 2, 2), "平时拼得全就不读首字母");
  }
  {
    rime::Syllabifier syllabifier(" '");
    syllabifier.SetStandsAlone(alone);
    syllabifier.KeepInitials(true);
    rime::SyllableGraph graph;
    syllabifier.BuildSyllableGraph(input, prism, &graph);
    check(reads(graph, 1, 2, 4) && !reads(graph, 5, 6, 2), "settle：拼得全的地方照旧去掉");
  }
  std::error_code ignored;
  std::filesystem::remove(file, ignored);
  if (!failures) std::puts("首字母的读法：四种都对");
  return failures ? 2 : 0;
}
