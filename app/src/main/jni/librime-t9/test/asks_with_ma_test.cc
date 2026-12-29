// asks_with_ma.h: which sentences in 嘛 ask by saying no (then people write 吗), and which plead, explain or refuse.
#include "asks_with_ma.h"

#include <gtest/gtest.h>

TEST(AsksWithMa, AskedBySayingNo) {
  for (const char* text : {"这不是挺干净的嘛", "那你现在不也挺好的嘛", "你不就是想要钱嘛", "就不能想我点好嘛", "你就不能早点说嘛", "你不会问他嘛", "难道是因为我嘛",
                           "至于嘛", "你不觉得奇怪嘛", "他们不都来了嘛"})
    EXPECT_TRUE(cyime::AsksWithTheOtherMa(text)) << text;
}

TEST(AsksWithMa, OthersAreLeftAlone) {
  for (const char* text : {"你陪陪我嘛", "你就去嘛", "大家都是朋友嘛", "他怎么这样嘛", "别这样嘛", "有点意思嘛", "你很厉害嘛", "我想你了嘛", "你到家了嘛",
                           "是不是嘛", "好不好嘛", "你去不去嘛", "能不能嘛", "有没有嘛", "不至于嘛", "我不会嘛", "人家不能喝嘛", "不要这样嘛", "你不是在干嘛", "他不是喇嘛",
                           "", "嘛", "不嘛", "没嘛", "这不是挺干净的吗", "嘛不是", "a嘛",
                           "我又不是故意的嘛", "你又不是不知道嘛", "这不快过年了嘛", "这不是没办法嘛", "那不就得了嘛", "不会可以学嘛", "不能吃就别吃嘛"})
    EXPECT_FALSE(cyime::AsksWithTheOtherMa(text)) << text;
}
