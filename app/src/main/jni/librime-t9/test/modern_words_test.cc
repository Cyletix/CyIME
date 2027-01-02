#include <gtest/gtest.h>

#include <cmath>
#include <set>
#include <sstream>
#include <string>
#include <vector>

#include "modern_words.h"

using cyime::ModernWord;

TEST(ModernWords, WhatTheyAreWorth) {
  EXPECT_DOUBLE_EQ(ModernWord("拼多多"), cyime::kEverydayWord);
  EXPECT_DOUBLE_EQ(ModernWord("表情包"), cyime::kEverydayWord) << "the last of the first list";
  EXPECT_DOUBLE_EQ(ModernWord("企微"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("春招"), cyime::kKnownWord) << "the last of the second";
  EXPECT_DOUBLE_EQ(ModernWord("抄送"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("长牙"), cyime::kKnownWord) << "the last of the third";
  EXPECT_DOUBLE_EQ(ModernWord("候补"), cyime::kDeskWord);
  EXPECT_DOUBLE_EQ(ModernWord("定投"), cyime::kDeskWord);
  EXPECT_DOUBLE_EQ(ModernWord("事假"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("继母"), cyime::kHouseWord);
  EXPECT_DOUBLE_EQ(ModernWord("报表"), cyime::kDeskWord);
  EXPECT_DOUBLE_EQ(ModernWord("油价"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("发我"), cyime::kSentWord);
  EXPECT_DOUBLE_EQ(ModernWord("打你"), cyime::kHitWord);
  EXPECT_DOUBLE_EQ(ModernWord("赚我"), cyime::kEarnedWord) << "the last of these five";
  EXPECT_DOUBLE_EQ(ModernWord("接你"), cyime::kToPerson[0].value);
  EXPECT_DOUBLE_EQ(ModernWord("放我们"), cyime::kToPerson[5].value);
  EXPECT_GT(ModernWord("还你"), ModernWord("换你")) << "the same letters, and owed more often than swapped";
  EXPECT_GT(ModernWord("还他"), ModernWord("换他"));
  for (const char* none : {"", "拼", "拼多", "拼多多 ", "饺子", "指甲", "思维", "上压力", "\xE6\x8B"}) EXPECT_FALSE(std::isfinite(ModernWord(none))) << none;
}

TEST(ModernWords, TheLists) {
  std::set<std::string> seen;
  std::vector<const char*> lists{cyime::kEverydayWords, cyime::kKnownWords, cyime::kErrandWords, cyime::kDeskWords, cyime::kDeskWordsSeldom,
                                 cyime::kHouseWords, cyime::kHouseWordsLess, cyime::kHouseWordsSeldom};
  for (const auto& one : cyime::kToSomebody) lists.push_back(one.words);
  double before = 0;
  for (const auto& one : cyime::kToPerson) {
    EXPECT_LT(one.value, before) << one.words;
    before = one.value;
    lists.push_back(one.words);
  }
  for (const char* list : lists) {
    const std::string text = list;
    ASSERT_FALSE(text.empty());
    EXPECT_EQ(text.back(), ' ') << "the last word would be lost";
    EXPECT_EQ(text.find("  "), std::string::npos);
    std::istringstream words(text);
    for (std::string word; words >> word;) {
      EXPECT_TRUE(seen.insert(word).second) << word << " twice";
      EXPECT_EQ(word.size() % 3, 0u) << word;
      EXPECT_GE(word.size(), 6u) << word;
      EXPECT_LE(word.size(), 24u) << word << ": the sentences are read in words of eight characters at most";
    }
  }
}
