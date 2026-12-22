// 删掉的现算整句不再排第一（sentence_block.h）。No librime: g++ -std=c++17 -I.. sentence_block_test.cc && ./a.out
// The menu loop below is the one SentenceBlockTranslation (candidate_pins.cc) runs over Rime's candidates.
#include "../sentence_block.h"
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>

using namespace cyime::sentence_block;

// A candidate and the code it covers: the whole input or the start of it.
struct Item { std::string text; std::string code; };

static std::vector<std::string> Menu(const std::vector<Item>& source, const Blocked& blocked) {
  std::vector<bool> flags;
  std::size_t others = 0, next = 0;
  while (others < kKeep && next < source.size()) {
    const auto& item = source[next++];
    const bool hit = Hit(blocked, item.code, item.text);
    if (!hit) ++others;
    flags.push_back(hit);
  }
  std::vector<std::string> shown;
  for (const auto index : Demote(flags)) shown.push_back(source[index].text);
  for (; next < source.size(); ++next) shown.push_back(source[next].text);
  return shown;
}

static int failures = 0;
static void Expect(bool ok, const char* what) {
  if (!ok) { std::printf("FAIL: %s\n", what); ++failures; }
}

int main() {
  const auto parsed = Parse("# comment\nni'hao\t你好吗\r\nnihao\t拟好\n\nbad line\n\tempty code\nx\t\nab\tc\td\n");
  Expect(parsed.size() == 1 && parsed.at("nihao").size() == 2, "delimiters normalized, bad lines skipped");
  Expect(NormalizeCode("ni hao'ma") == "nihaoma", "spaces and quotes dropped");

  const Blocked blocked{{"cuoju", {"错句"}}};
  std::vector<Item> many{{"错句", "cuoju"}, {"a", "cuoju"}, {"b", "cuoju"}, {"c", "cuo"}, {"d", "cuo"}, {"e", "cuo"},
                         {"f", "cuo"}, {"g", "cuo"}};
  auto shown = Menu(many, blocked);
  Expect(shown.size() == 8 && shown[0] == "a" && shown[6] == "错句" && shown[7] == "g", "goes to place 7");

  std::vector<Item> few{{"错句", "cuoju"}, {"a", "cuoju"}, {"b", "cuo"}};
  shown = Menu(few, blocked);
  Expect(shown == std::vector<std::string>({"a", "b", "错句"}), "fewer than six: last");

  // The same text for other keys is another candidate (a word forgotten where a slip brought it up still leads where
  // its own keys are typed).
  std::vector<Item> other{{"错句", "cuoji"}, {"a", "cuoji"}};
  shown = Menu(other, blocked);
  Expect(shown[0] == "错句", "the same text for another code stays");

  std::vector<Item> late{{"a", "cuoju"}, {"b", "cuoju"}, {"c", "cuo"}, {"d", "cuo"}, {"e", "cuo"}, {"f", "cuo"},
                         {"错句", "cuoju"}};
  shown = Menu(late, blocked);
  Expect(shown[6] == "错句", "already below place 6: unchanged");

  // 2026-12-20: a word with nothing learned (a dictionary word, a word a neighbour key brought up) is recorded like
  // a sentence, for the code it covered when it was forgotten, and moves wherever that code offers it: as the whole
  // input, and as the start of a longer one (gulie forgotten in the menu of gulide).
  const Blocked words{{"gulide", {"弗里德"}}, {"gulie", {"骨裂"}}};
  std::vector<Item> longer{{"鼓励的", "gulide"}, {"弗里德", "gulide"}, {"骨裂", "gulie"}, {"渔猎", "gulie"},
                           {"欲裂", "gulie"}, {"鼓励", "guli"}, {"孤立", "guli"}, {"故里", "guli"}, {"谷", "gu"}};
  shown = Menu(longer, words);
  Expect(shown == std::vector<std::string>({"鼓励的", "渔猎", "欲裂", "鼓励", "孤立", "故里", "弗里德", "骨裂", "谷"}),
         "forgotten words of the whole input and of its start go after six others, in their order");
  std::vector<Item> alone{{"骨裂", "gulie"}, {"渔猎", "gulie"}, {"欲裂", "gulie"}};
  shown = Menu(alone, words);
  Expect(shown == std::vector<std::string>({"渔猎", "欲裂", "骨裂"}), "the same word where its code is the whole input");
  Expect(!Hit(words, "fulide", "弗里德") && Hit(words, "gulide", "弗里德"), "typed with its own keys it is not moved");

  // The filter reads the file from the Rime user directory it was opened with (candidate_pins.cc Initialize), where
  // SentenceBlockList.kt writes it: File(userDataDir, FILE_NAME), the same directory the engine is started with.
  namespace fs = std::filesystem;
  const fs::path dir = fs::temp_directory_path() / "cyime_sentence_block_test";
  fs::remove_all(dir);
  fs::create_directories(dir);
  Expect(FilePath(dir.u8string()) == dir / "cyime_sentence_block.txt", "path = <user dir>/cyime_sentence_block.txt");
  {
    std::ifstream kotlin(fs::path(__FILE__).parent_path() /
                         "../../../java/com/kingzcheung/xime/settings/SentenceBlockList.kt");
    std::stringstream source;
    source << kotlin.rdbuf();
    if (source.str().empty()) std::printf("skip: SentenceBlockList.kt not found next to this test\n");
    else Expect(source.str().find(std::string("FILE_NAME = \"") + kFileName + "\"") != std::string::npos,
                "Kotlin writes the same file name");
  }
  const auto write = [&](const std::string& content) {
    std::ofstream out(dir / kFileName, std::ios::binary | std::ios::trunc);
    out << content;
  };
  BlockFile file;
  write("jintianwanshang\t今天完善\n");
  Expect(file.For("jintianwanshang").empty() && !file.All(), "not opened: nothing read");
  file.Open(dir.u8string());
  const auto read = file.For("jintianwanshang");
  Expect(read == std::set<std::string>{"今天完善"}, "opened with the user dir: the line Kotlin wrote is read");
  std::vector<Item> menu{{"今天完善", "jintianwanshang"}, {"今天晚上", "jintianwanshang"}, {"今天", "jintian"},
                         {"金田", "jintian"}, {"进", "jin"}, {"今", "jin"}, {"近", "jin"}, {"尽", "jin"}};
  const auto all = file.All();
  Expect(all && all->size() == 1, "everything blocked, for a menu that looks up each candidate's code");
  shown = Menu(menu, *all);
  Expect(shown[0] == "今天晚上" && shown[6] == "今天完善", "the sentence of that code goes after the sixth other");
  Expect(file.For("nihao").empty(), "another code: nothing");
  write("jintianwanshang\t今天完善\nnihao\t拟好\n");  // a line added (the size changes): read again
  Expect(file.For("nihao") == std::set<std::string>{"拟好"}, "file changed: read again");
  write("nihao\t拟好\n");  // picked by hand once: its line removed
  Expect(file.For("jintianwanshang").empty(), "line removed: no longer moved");
  Expect(all->count("jintianwanshang") == 1, "what a menu holds stays as it was read");
  fs::remove(dir / kFileName);  // last line removed (or undo with no file before): the file is deleted
  Expect(file.For("nihao").empty() && !file.All(), "no file: nothing");
  write("nihao\t拟好\n");  // undo puts the file back
  Expect(file.For("nihao") == std::set<std::string>{"拟好"}, "file back: read again");
  fs::remove_all(dir);

  if (failures) return 1;
  std::printf("sentence_block_test: all passed\n");
  return 0;
}
