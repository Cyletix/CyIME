// numeral_spans.h: where the reading of a sentence says a number with its unit, and how much the sentence model is helped.
#include "../numeral_spans.h"

#include <cstdio>
#include <sstream>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

// The pull towards `to`, or -9 when `text` would not be asked about so written.
static double Pull(const std::string& text, const std::string& readings, const std::string& to) {
  std::vector<std::string> characters, syllables;
  for (std::size_t i = 0; i < text.size(); i += 3) characters.push_back(text.substr(i, 3));
  std::istringstream in(readings);
  for (std::string one; in >> one;) syllables.push_back(one);
  for (const auto& span : cyime::numeral::Find(characters, syllables))
    if (std::string(text).replace(3 * span.at, span.text.size(), span.text) == to) return span.pull;
  return -9;
}
static bool Quiet(const std::string& text, const std::string& readings) {
  std::vector<std::string> characters, syllables;
  for (std::size_t i = 0; i < text.size(); i += 3) characters.push_back(text.substr(i, 3));
  std::istringstream in(readings);
  for (std::string one; in >> one;) syllables.push_back(one);
  return cyime::numeral::Find(characters, syllables).empty();
}

int main() {
  // The digit behind the unit, at the end or before a word that may follow it.
  CHECK(Pull("发烧三十八度无", "fa shao san shi ba du wu", "发烧三十八度五") == 4);
  CHECK(Pull("涨到就快死了", "zhang dao jiu kuai si le", "涨到九块四了") == 3);
  CHECK(Pull("三十八度无所谓", "san shi ba du wu suo wei", "三十八度五所谓") == -9);
  CHECK(Pull("孩子无尽无量", "hai zi wu jin wu liang", "孩子五斤五两") == 2);
  // A number of two characters or more in front of it.
  CHECK(Pull("空调开始一度", "kong tiao kai shi yi du", "空调开十一度") == 3);
  CHECK(Pull("坐骑十九路公交", "zuo qi shi jiu lu gong jiao", "坐七十九路公交") == 3);
  CHECK(Pull("住吧是吧东", "zhu ba shi ba dong", "住八十八栋") == 3);
  CHECK(Pull("花了吧白五十块", "hua le ba bai wu shi kuai", "花了八百五十块") == 3);
  // 是 may be meant: the model alone. 个, 人 are held back.
  CHECK(Pull("一共是一块六", "yi gong shi yi kuai liu", "一共十一块六") == 0);
  CHECK(Pull("来了是四个人", "lai le shi si ge ren", "来了十四个人") == -1);
  // One digit alone only where nothing else goes.
  CHECK(Pull("买吧瓶水", "mai ba ping shui", "买八瓶水") == 0 && Quiet("把瓶子扔了", "ba ping zi reng le"));
  CHECK(Quiet("骑楼老街", "qi lou lao jie") && Quiet("无号码", "wu hao ma") && Quiet("就位了", "jiu wei le") == false);
  // A proposal, a piece, and what is a number already.
  CHECK(Quiet("二十六度吧", "er shi liu du ba") && Pull("三十八度吧", "san shi ba du ba", "三十八度八") == 4);
  CHECK(Quiet("一块儿", "yi kuai er") && Quiet("两块儿", "liang kuai er") && Quiet("三块吧", "san kuai ba"));
  CHECK(Quiet("三十八度五", "san shi ba du wu") && Quiet("十四个人", "shi si ge ren") && Quiet("两百四十块", "liang bai si shi kuai"));
  // Readings and characters that do not go together, and nothing at all.
  CHECK(Quiet("三十八度无", "san shi ba du") && Quiet("", ""));
  if (!failures) std::puts("numeral_spans_test passed");
  return failures != 0;
}
