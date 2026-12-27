// homophone_slips.h: where a character another one is often written for is asked about, and how much the models are helped.
#include "../homophone_slips.h"

#include <cstdio>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

using cyime::homophone::Ahead;
using cyime::homophone::Find;
using cyime::homophone::Pairs;
using cyime::homophone::Written;

// The pull towards `to`, or -1 when `text` would not be asked about so written.
static double Pull(const std::string& text, const std::string& to) {
  for (const auto& slip : Find(text))
    if (Written(text, slip) == to) return slip.pull;
  return -1;
}

int main() {
  for (const auto& pair : Pairs()) CHECK(std::string(pair.from).size() == std::string(pair.to).size() && pair.reading[0]);
  // Before 很, 太, 怎么样 a 的 is hardly ever one; after a verb and before a noun it nearly always is.
  CHECK(Pull("写的太潦草了", "写得太潦草了") == 2.5);
  CHECK(Pull("累的走不动了", "累得走不动了") == 2.5);
  CHECK(Pull("你打的电话", "你打得电话") == 0.75);
  CHECK(Pull("好的很", "好得很") == 4);
  // 说的: the models alone, both ways, unless it is said how.
  CHECK(Pull("你说的都对", "你说得都对") == 0 && Pull("你说得都对", "你说的都对") == 0);
  CHECK(Pull("他说的很多话", "他说得很多话") == 0 && Pull("说的真是太好了", "说得真是太好了") == 0);
  CHECK(Pull("他讲的很清楚", "他讲得很清楚") == 2.5 && Pull("他讲得很清楚", "他讲的很清楚") == -1);
  CHECK(Pull("跑得快", "跑的快") == -1);  // no 得 is taken back elsewhere
  // 地: words that say how, and nouns that are verbs too.
  CHECK(Pull("不停的打电话", "不停地打电话") == 3.5 && Pull("认真的听课", "认真地听课") == 1.5);
  CHECK(Pull("快乐的生活", "快乐地生活") == 0 && Pull("偷偷的学习", "偷偷地学习") == 3.5);
  // Never at either end, nor before what follows neither.
  CHECK(Find("的确").empty() && Find("我的").empty() && Find("他买的是").empty() && Find("喜欢的人").empty());
  // Words.
  CHECK(Pull("重新登陆一下", "重新登录一下") == 1.7 && Find("重新登录一下").empty());
  CHECK(Pull("他带着眼镜", "他戴着眼镜") == 1.3 && Pull("把帐号给我", "把账号给我") == 1.0);
  // Every place is asked about.
  size_t places = 0;
  for (const auto& slip : Find("我们认真的听了然后开心的回家了")) places += std::string(slip.pair->to) == "地";
  CHECK(places == 2);
  const auto slips = Find("他带着眼镜");
  CHECK(slips.size() == 1 && Ahead(slips[0], -2, -1) > -0.001 && Ahead(slips[0], -2, -1.1) < 0);
  if (!failures) std::puts("homophone_slips_test passed");
  return failures != 0;
}
