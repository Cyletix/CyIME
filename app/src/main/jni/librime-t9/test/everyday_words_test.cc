// everyday_words.h: which words count more, and by how much.
#include <gtest/gtest.h>

#include <cmath>
#include <map>
#include <string>

#include "everyday_words.h"

namespace {
struct Lists {
  std::map<std::string, double> listed, small;
  int twice = 0;
};
Lists Read() {
  Lists out;
  cyime::ForEverydayWords([&](const std::string& word, double said) { out.twice += !out.listed.emplace(word, said).second; },
                          [&](const std::string& word, double gain) { out.twice += !out.small.emplace(word, gain).second; });
  return out;
}
}  // namespace

TEST(EverydayWords, WhatIsShort) {
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-10.1, -11.7), -10.1 + 11.7) << "发货";
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-10.1, -14.0), cyime::kMostGain);
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-9.3, -9.4), 0) << "too little to look up";
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-9.3, -8.0), 0) << "never less than the model has";
}

TEST(EverydayWords, TheLists) {
  const auto lists = Read();
  EXPECT_EQ(lists.twice, 0);
  EXPECT_DOUBLE_EQ(lists.listed.at("开会"), cyime::kOftenSaid);
  EXPECT_DOUBLE_EQ(lists.listed.at("发货"), cyime::kNowAndThenSaid);
  EXPECT_DOUBLE_EQ(lists.listed.at("提货"), cyime::kSeldomSaid);
  // The last word of each list is read too.
  const auto last = [](std::string list) {
    list.pop_back();
    return list.substr(list.rfind(' ') + 1);
  };
  EXPECT_DOUBLE_EQ(lists.listed.at(last(cyime::kOftenSaidWords)), cyime::kOftenSaid);
  EXPECT_DOUBLE_EQ(lists.listed.at(last(cyime::kNowAndThenSaidWords)), cyime::kNowAndThenSaid);
  EXPECT_DOUBLE_EQ(lists.listed.at(last(cyime::kSeldomSaidWords)), cyime::kSeldomSaid);
  EXPECT_GT(lists.small.at("妈"), 0);
  // What two kinds of talk disagreed about stays as the model has it.
  for (const char* left : {"再", "在", "又", "有", "哪", "那", "坐", "做", "的", "得", "地", "她俩", "啊"}) {
    EXPECT_FALSE(lists.listed.count(left) || lists.small.count(left)) << left;
  }
  for (const auto& list : {lists.listed, lists.small}) {
    for (const auto& word : list) {
      EXPECT_EQ(word.first.size() % 3, 0u) << word.first;
      EXPECT_LE(word.first.size(), 12u) << word.first;
      EXPECT_FALSE(word.first.empty());
    }
  }
  for (const auto& word : lists.small) EXPECT_LE(std::abs(word.second), cyime::kMostGain) << word.first;
}
