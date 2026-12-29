// still_short.h: which sentences say that so much is still missing (还差两个人), and which only look like it.
#include "still_short.h"

#include <gtest/gtest.h>

TEST(StillShort, AnAmountRightBehind) {
  for (const char* text : {"还差两个人", "还差一百三", "还差半小时", "还差好几千", "还差多少", "还差最后一步", "还差几块钱凑满减", "还差一百五十块钱", "还差三个人没到", "还差十分钟到家", "还差十分钟就下班了", "还差一个快递没拿到"})
    EXPECT_TRUE(cyime::SaysStillShort(text)) << text;
}

TEST(StillShort, OthersAreLeftAlone) {
  for (const char* text : {"哈哈哈两个人", "还差你一个", "还差什么", "还差得远", "还差", "他还差两个人", "还有两个人", "",
                           "还差一只狗在追他", "还差两个人都睡着了", "还差几个意思"})
    EXPECT_FALSE(cyime::SaysStillShort(text)) << text;
}
