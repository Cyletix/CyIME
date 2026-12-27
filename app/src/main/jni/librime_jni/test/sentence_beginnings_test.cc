// sentence_beginnings.h: the first words of the other sentences, up to and with the one the first candidate has otherwise.
#include "../../cyime_rime/sentence_beginnings.h"

#include <cstdio>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

using cyime::Beginning;
using cyime::ChooseBeginnings;
using cyime::WeighedLine;

static std::string Text(const std::vector<WeighedLine>& lines, const Beginning& one) {
  std::string text;
  for (size_t i = 0; i < one.words; ++i) text += lines[one.line].words[i];
  return text;
}

int main() {
  // One word in the middle is another: up to and with it, not the whole sentence.
  std::vector<WeighedLine> lines = {{{"头疼", "盈利", "的", "问题"}, 0.0}, {{"头疼", "行李", "的", "问题"}, -2.0}};
  auto chosen = ChooseBeginnings(lines, 0, 3);
  CHECK(chosen.size() == 1 && Text(lines, chosen[0]) == "头疼行李");
  // Sentences that begin so count together, and are listed once.
  lines.push_back({{"头疼", "行李", "的", "文体"}, -3.0});
  lines.push_back({{"偷", "疼", "盈利", "的", "问题"}, -2.0});
  chosen = ChooseBeginnings(lines, 0, 3);
  CHECK(chosen.size() == 2 && Text(lines, chosen[0]) == "头疼行李" && Text(lines, chosen[1]) == "偷");
  CHECK(chosen[0].share > chosen[1].share);
  CHECK(ChooseBeginnings(lines, 0, 1).size() == 1 && ChooseBeginnings(lines, 0, 0).empty());
  // Of a sentence the menu has nothing is listed, however likely it is.
  lines[1].listed = lines[2].listed = true;
  chosen = ChooseBeginnings(lines, 0, 3);
  CHECK(chosen.size() == 1 && Text(lines, chosen[0]) == "偷");
  // The last word is another: what is before it, so that it is picked among the words of its own keys.
  lines = {{{"酒店", "周边", "呢"}, 0.0}, {{"酒店", "周边", "么"}, -1.0}, {{"酒店", "周边", "嘛"}, -1.0}};
  chosen = ChooseBeginnings(lines, 0, 3);
  CHECK(chosen.size() == 1 && Text(lines, chosen[0]) == "酒店周边");
  // One word over all the keys has no beginning; nor has a sentence far less likely than the first.
  lines = {{{"转", "移"}, 0.0}, {{"转椅"}, -1.0}, {{"专", "一"}, -30.0}};
  CHECK(ChooseBeginnings(lines, 0, 3).empty());
  // The same text cut otherwise is no other sentence. A character is never cut in two (行 and 衍 begin with the same byte).
  lines = {{{"我们", "行"}, 0.0}, {{"我", "们", "行"}, -0.1}, {{"我", "们", "衍", "生"}, -1.0}};
  chosen = ChooseBeginnings(lines, 0, 3);
  CHECK(chosen.size() == 1 && Text(lines, chosen[0]) == "我们衍");
  // What has no worth (the model could not read it) is left out, and a lead that is not among them lists nothing.
  lines = {{{"他", "来"}, 0.0}, {{"她", "来"}, -std::numeric_limits<double>::infinity()}};
  CHECK(ChooseBeginnings(lines, 0, 3).empty() && ChooseBeginnings(lines, 2, 3).empty());
  if (!failures) std::printf("sentence_beginnings_test: ok\n");
  return failures != 0;
}
