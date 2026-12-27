#include <gtest/gtest.h>

#include <limits>
#include <string>
#include <vector>

#include "clause_opener.h"

using cyime::ClauseBegins;
using cyime::ClauseOpeners;

TEST(ClauseOpener, TheOpenersOfASentence) {
  EXPECT_EQ(ClauseOpeners("妈你吃了吗"), (std::vector<size_t>{3}));
  EXPECT_EQ(ClauseOpeners("行了快睡"), (std::vector<size_t>{3, 6})) << "行 and 行了";
  EXPECT_EQ(ClauseOpeners("行行行可以了"), (std::vector<size_t>{3, 9}));
  EXPECT_EQ(ClauseOpeners("不好意思打扰了"), (std::vector<size_t>{12}));
  EXPECT_TRUE(ClauseOpeners("吗你吃了吗").empty());
  EXPECT_TRUE(ClauseOpeners("今天吃什么").empty());
}

TEST(ClauseOpener, SomethingFollows) {
  EXPECT_TRUE(ClauseOpeners("妈你").empty());
  EXPECT_TRUE(ClauseOpeners("妈").empty());
  EXPECT_TRUE(ClauseOpeners("").empty());
  EXPECT_TRUE(ClauseOpeners("\xE5\xA6").empty()) << "half a character";
}

TEST(ClauseOpener, ANumeralAfterShiIsNoClause) {
  EXPECT_TRUE(ClauseOpeners("是二月二十八号").empty());
  EXPECT_EQ(ClauseOpeners("是我妈说的"), (std::vector<size_t>{3}));
}

TEST(ClauseOpener, WhereAClauseBegins) {
  for (const char* before : {"", "\x1e", "\x1e好的，", "\x1e好的 ", "\x1e好的\n", "\x1e上一条消息\x1d"}) EXPECT_TRUE(ClauseBegins(before)) << before;
  for (const char* before : {"\x1e告诉", "告诉", "\x1eiPhone", "\x1e""12", "\x1e八\x1c", "\x1e\xE5\xA6"}) EXPECT_FALSE(ClauseBegins(before)) << before;
}

TEST(ClauseOpener, BothReadingsTogether) {
  EXPECT_NEAR(cyime::ReadBothWays(-10, -10), -10 + std::log(2.0), 1e-12);
  EXPECT_NEAR(cyime::ReadBothWays(-20, -10), -10, 1e-4);
  EXPECT_EQ(cyime::ReadBothWays(-10, std::numeric_limits<double>::quiet_NaN()), -10);
  EXPECT_TRUE(std::isnan(cyime::ReadBothWays(std::numeric_limits<double>::quiet_NaN(), -10))) << "too short to be read";
}

TEST(ClauseOpener, SaidMoreThanOnce) {
  EXPECT_EQ(cyime::OpenerGain("行行行"), cyime::kOpenerGain + cyime::kRepeatedGain);
  EXPECT_EQ(cyime::OpenerGain("嗯嗯"), cyime::kOpenerGain + cyime::kRepeatedGain);
  for (const char* once : {"妈", "行了", "可以可以", "姐姐", "谢谢"}) EXPECT_EQ(cyime::OpenerGain(once), cyime::kOpenerGain) << once;
}
