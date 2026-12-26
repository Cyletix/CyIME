// 注音按打的声调拼整句（cyime_rime/tone_table.h）。No librime.
#include "../../cyime_rime/tone_table.h"
#include <cstdio>
#include <fstream>

static int failures = 0;
static void Check(bool ok, const char* what) {
  std::printf("%s %s\n", ok ? "ok  " : "FAIL", what);
  if (!ok) ++failures;
}

int main() {
  const char* path = "tone_table_test.txt";
  {
    std::ofstream out(path);
    out << "# comment\nni\t2\t尼泥\r\nni\t3\t你妳\nle\t4\t乐樂\nle\t5\t了\nle\t6\t饹\nbroken\nni\t9\t你\n\t3\t你\nna\t3\n=\t0\t溜达 照片\r\n";
  }
  const auto table = cyime::ToneTable::Load(path);
  Check(table != nullptr, "loads, broken lines passed over");
  if (!table) return 1;
  using T = cyime::ToneTable;
  const auto* ni = table->Find("ni");
  Check(ni && T::Allows(ni, U'你', 3), "你 ㄋㄧˇ");
  Check(ni && !T::Allows(ni, U'你', 2), "你 is not ㄋㄧˊ");
  Check(ni && T::Allows(ni, U'尼', 2), "尼 ㄋㄧˊ, the line ends in CR");
  Check(ni && T::Allows(ni, U'你', 0), "no tone typed rules nothing out");
  Check(ni && T::Allows(ni, U'你', 4), "a tone no character of the syllable takes rules nothing out");
  Check(ni && T::Allows(ni, U'泞', 3), "a reading the table lacks is let through");
  Check(T::Allows(nullptr, U'你', 2), "a syllable the table lacks is let through");
  const auto* le = table->Find("le");
  Check(le && T::Allows(le, U'了', 5) && !T::Allows(le, U'乐', 5), "ㄌㄜ˙ is 了, not 乐");
  Check(le && !T::Allows(le, U'饹', 5, false) && T::Allows(le, U'饹', 5, true), "neutral only behind another character");
  Check(table->InWord("溜达", 1) && table->InWord("去溜达一下", 1) && table->InWord("去溜达一下", 2) && table->InWord("照片", 1) &&
        !table->InWord("去溜达一下", 0) && !table->InWord("去溜达一下", 3) && !table->InWord("达", 0) && !table->InWord("", 0) &&
        !table->InWord("溜达", 2), "words that fit any tone, in a sentence too");
  Check(T::ToneOf(' ') == 1 && T::ToneOf('6') == 2 && T::ToneOf('3') == 3 && T::ToneOf('4') == 4 && T::ToneOf('7') == 5 &&
        !T::ToneOf('5') && !T::ToneOf('a') && !T::ToneOf('\''), "tone keys");
  Check(!T::Load("no_such_file.txt"), "no file: no table");
  std::remove(path);
  return failures ? 1 : 0;
}
