#include <gtest/gtest.h>

#include "thing_sent.h"

using cyime::SaysThingSent;

TEST(ThingSent, AThingAndSomebody) {
  for (const char* text : {"收款码发我", "链接发你了", "会议纪要发我", "地址先发我一下", "把简历发他", "资料都发你邮箱", "照片赶紧发我看看", "快递单号发我",
                           "验证码发我手机", "拿手机拍张照片发我", "用微信把文件发我", "看到照片发我一张"})
    EXPECT_TRUE(SaysThingSent(text)) << text;
}

TEST(ThingSent, NothingElse) {
  for (const char* text : {"", "发", "发我", "收款码打我", "电话打我", "手机发我", "他老是发我脾气", "链接发出来", "照片发布了", "照片", "我发你", "先发我",
                           "没写作业发我", "他因为照片发我", "看到信息发我电话", "抢红包发他", "对着视频发他的脸", "结果发我一顿",
                           "看到信息发我手机", "有通知发我座机", "他用文件发我", "拿笔记发我", "我妈拿着成绩单发我"})
    EXPECT_FALSE(SaysThingSent(text)) << text;
}

TEST(ThingSent, OtherVerb) {
  EXPECT_EQ(cyime::OtherVerb("我马上发你"), "我马上打你");
  EXPECT_EQ(cyime::OtherVerb("让他打我一下"), "让他发我一下");
  EXPECT_EQ(cyime::OtherVerb("回头发你"), "回头打你");
  EXPECT_EQ(cyime::OtherVerb("沙发我发你"), "沙发我打你");
  for (const char* text : {"", "发", "发布了", "打开看看", "你我他", "掉头发你别管"}) EXPECT_EQ(cyime::OtherVerb(text), "") << text;
}
