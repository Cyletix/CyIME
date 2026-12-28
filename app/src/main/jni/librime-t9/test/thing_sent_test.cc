#include <gtest/gtest.h>

#include "thing_sent.h"

using cyime::SaysThingSent;

TEST(ThingSent, AThingAndSomebody) {
  for (const char* text : {"收款码发我", "链接发你了", "会议纪要发我", "地址先发我一下", "把简历发他", "资料都发你邮箱", "照片赶紧发我看看", "快递单号发我"})
    EXPECT_TRUE(SaysThingSent(text)) << text;
}

TEST(ThingSent, NothingElse) {
  for (const char* text : {"", "发", "发我", "收款码打我", "电话打我", "手机发我", "他老是发我脾气", "链接发出来", "照片发布了", "照片", "我发你", "先发我",
                           "没写作业发我", "他因为照片发我", "看到信息发我电话", "抢红包发他", "对着视频发他的脸", "结果发我一顿"})
    EXPECT_FALSE(SaysThingSent(text)) << text;
}
