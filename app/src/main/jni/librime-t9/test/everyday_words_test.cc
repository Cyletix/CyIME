// everyday_words.h: which words count more, and by how much.
#include <gtest/gtest.h>

#include <cmath>
#include <map>
#include <string>
#include <vector>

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
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-9.7, -11.7), -9.7 + 11.7) << "发货";
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-10.1, -14.0), cyime::kMostGain);
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-9.0, -9.1), 0) << "too little to look up";
  EXPECT_DOUBLE_EQ(cyime::EverydayGain(-9.0, -8.0), 0) << "never less than the model has";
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

TEST(EverydayWords, InASentence) {
  const std::map<std::string, double> gains{{"家长", 1.0}, {"下单", 2.0}, {"挂号", 3.0}, {"妈", 0.9}, {"妈妈", 1.5}};
  const auto gain = [&](const char* text, std::size_t bytes) {
    const auto found = gains.find(std::string(text, bytes));
    return found == gains.end() ? 0.0 : found->second;
  };
  const auto lacks = [&](const std::string& text, const std::vector<std::string>& words) { return cyime::EverydayInSentence(text, words, gain); };
  const double word = cyime::kEverydayToModel, small = cyime::kSmallToModel;
  EXPECT_DOUBLE_EQ(lacks("大家长大了", {"大家", "长大", "了"}), 0) << "no 家长 there";
  EXPECT_DOUBLE_EQ(lacks("昨天下单了", {"昨天", "下单", "了"}), word * 2);
  EXPECT_DOUBLE_EQ(lacks("昨天下单了", {"昨天", "下", "单", "了"}), word * 2) << "the same text, however it is cut";
  EXPECT_DOUBLE_EQ(lacks("去医院挂号", {"去医院挂号"}), word * 3) << "inside a longer word";
  EXPECT_DOUBLE_EQ(lacks("妈等你", {"妈", "等你"}), small * 0.9);
  EXPECT_DOUBLE_EQ(lacks("你妈妈", {"你", "妈妈"}), word * 1.5) << "each character once";
  EXPECT_DOUBLE_EQ(lacks("姑妈来了", {"姑妈", "来了"}), 0) << "a small word only by itself";
  EXPECT_DOUBLE_EQ(lacks("昨天下单了", {"了", "下单", "昨天"}), 0) << "from the last word to the first";
  EXPECT_DOUBLE_EQ(lacks("下单", {}), 0);
  EXPECT_DOUBLE_EQ(lacks("", {}), 0);
}
