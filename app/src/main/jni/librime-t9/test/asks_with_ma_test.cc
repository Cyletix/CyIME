// asks_with_ma.h: which sentences in 嘛 may well be questions in 吗, and which plead or explain.
#include "asks_with_ma.h"

#include <gtest/gtest.h>

TEST(AsksWithMa, QuestionsWrittenWithTheOtherMa) {
  for (const char* text : {"这不是挺干净的嘛", "那你现在不也挺好的嘛", "你不就是想要钱嘛", "就不能想我点好嘛", "你比我小嘛", "你到家了嘛", "你知道他在哪嘛",
                           "难道是因为我嘛", "他是你爸爸嘛"})
    EXPECT_TRUE(cyime::MaMayAsk(text)) << text;
}

TEST(AsksWithMa, PleasAndReasonsAreLeftAlone) {
  for (const char* text : {"你陪陪我嘛", "你就去嘛", "大家都是朋友嘛", "你在干嘛", "他怎么这样嘛", "这算什么嘛", "毕竟有过感情嘛", "别这样嘛", "快点嘛", "让我试试嘛",
                           "我再看看嘛", "洗一个嘛", "只是开玩笑而已嘛", "他是个喇嘛"})
    EXPECT_FALSE(cyime::MaMayAsk(text)) << text;
}

TEST(AsksWithMa, NothingElse) {
  for (const char* text : {"", "嘛", "好嘛", "这不是挺干净的吗", "嘛呢你", "a嘛", "ok嘛"}) EXPECT_FALSE(cyime::MaMayAsk(text)) << text;
}
