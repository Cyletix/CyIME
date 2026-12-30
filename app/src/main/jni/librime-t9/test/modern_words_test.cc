#include <gtest/gtest.h>

#include <cmath>
#include <set>
#include <sstream>
#include <string>

#include "modern_words.h"

using cyime::ModernWord;

TEST(ModernWords, WhatTheyAreWorth) {
  EXPECT_DOUBLE_EQ(ModernWord("拼多多"), cyime::kEverydayWord);
  EXPECT_DOUBLE_EQ(ModernWord("表情包"), cyime::kEverydayWord) << "the last of the first list";
  EXPECT_DOUBLE_EQ(ModernWord("企微"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("春招"), cyime::kKnownWord) << "the last of the second";
  EXPECT_DOUBLE_EQ(ModernWord("抄送"), cyime::kKnownWord);
  EXPECT_DOUBLE_EQ(ModernWord("长牙"), cyime::kKnownWord) << "the last of the third";
  EXPECT_DOUBLE_EQ(ModernWord("发我"), cyime::kSentWord);
  EXPECT_DOUBLE_EQ(ModernWord("打你"), cyime::kHitWord);
  EXPECT_DOUBLE_EQ(ModernWord("赚我"), cyime::kEarnedWord) << "the last of all";
  for (const char* none : {"", "拼", "拼多", "拼多多 ", "饺子", "指甲", "思维", "上压力", "\xE6\x8B"}) EXPECT_FALSE(std::isfinite(ModernWord(none))) << none;
}

TEST(ModernWords, TheLists) {
  std::set<std::string> seen;
  for (const char* list : {cyime::kEverydayWords, cyime::kKnownWords, cyime::kErrandWords, cyime::kToSomebody[0].words, cyime::kToSomebody[1].words,
                           cyime::kToSomebody[2].words, cyime::kToSomebody[3].words, cyime::kToSomebody[4].words}) {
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
