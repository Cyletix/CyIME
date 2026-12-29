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
  // The digit behind a number and its unit, at the end or before a word that may follow it.
  CHECK(Pull("三十八度无", "san shi ba du wu", "三十八度五") == 4 && Pull("十九块死了", "shi jiu kuai si le", "十九块四了") == 3);
  CHECK(Quiet("三十八度无所谓", "san shi ba du wu suo wei") && Quiet("十九度死人了", "shi jiu du si ren le"));
  // What may well stand there stays, but for a fever.
  CHECK(Quiet("明天八点起", "ming tian ba dian qi") && Quiet("水果五斤起", "shui guo wu jin qi") && Quiet("给你三块吧", "gei ni san kuai ba"));
  CHECK(Quiet("有三十八度吧", "you san shi ba du ba") && Quiet("体温有三十八度吧", "ti wen you san shi ba du ba") && Quiet("两块儿", "liang kuai er"));
  CHECK(Pull("发烧三十八度吧", "fa shao san shi ba du ba", "发烧三十八度八") == 4 && Pull("烧到三十六度起", "shao dao san shi liu du qi", "烧到三十六度七") == 4);
  CHECK(Pull("孩子无尽无量", "hai zi wu jin wu liang", "孩子五斤五两") == 2);
  CHECK(Pull("空调开始一度", "kong tiao kai shi yi du", "空调开十一度") == 3 && Quiet("开始一段", "kai shi yi duan"));
  // Prices only behind what a price does.
  CHECK(Pull("涨到就快死了", "zhang dao jiu kuai si le", "涨到九块四了") == 3 && Quiet("我就快死了", "wo jiu kuai si le"));
  CHECK(Quiet("打车就是快", "da che jiu shi kuai") && Quiet("其实快好了", "qi shi kuai hao le") && Quiet("也就是三块钱", "ye jiu shi san kuai qian"));
  CHECK(Pull("买吧瓶水", "mai ba ping shui", "买八瓶水") == 1 && Quiet("把瓶水喝了", "ba ping shui he le") && Pull("抢了吧毛", "qiang le ba mao", "抢了八毛") == 1);
  CHECK(Quiet("起毛了", "qi mao le") && Quiet("我的旧毛衣", "wo de jiu mao yi"));
  CHECK(Quiet("要死一块死", "yao si yi kuai si"));
  // 九十 and 就是: with a digit the model alone decides, without one nothing else can stand there.
  CHECK(Pull("考了就是八分", "kao le jiu shi ba fen", "考了九十八分") == 3 && Pull("他就是六斤", "ta jiu shi liu jin", "他九十六斤") == 0 && Pull("得了就是无分", "de le jiu shi wu fen", "得了九十五分") == 3);
  CHECK(Pull("体重就是斤", "ti zhong jiu shi jin", "体重九十斤") == 3 && Pull("高度就是厘米", "gao du jiu shi li mi", "高度九十厘米") == 3);
  CHECK(Pull("一杯酒十毫升", "yi bei jiu shi hao sheng", "一杯九十毫升") == 3 && Pull("奶奶就是碎了", "nai nai jiu shi sui le", "奶奶九十岁了") == 1);
  CHECK(Pull("语文就是八分", "yu wen jiu shi ba fen", "语文九十八分") == 3 && Pull("语文就是八分钟的听力", "yu wen jiu shi ba fen zhong de ting li", "语文九十八分钟的听力") == 0);
  CHECK(Quiet("那就是五分", "na jiu shi wu fen") && Quiet("重点就是天气", "zhong dian jiu shi tian qi") && Quiet("理由就是分手了", "li you jiu shi fen shou le"));
  CHECK(Quiet("就是块石头", "jiu shi kuai shi tou") && Quiet("一共就十块", "yi gong jiu shi kuai") && Quiet("说了就是说了", "shuo le jiu shi shuo le"));
  // A number already, readings that do not go with the characters, nothing at all.
  CHECK(Quiet("三十八度五", "san shi ba du wu") && Quiet("十四个人", "shi si ge ren") && Quiet("三十八度无", "san shi ba du") && Quiet("", ""));
  if (!failures) std::puts("numeral_spans_test passed");
  return failures != 0;
}
