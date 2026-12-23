#include <gtest/gtest.h>

#include <string>
#include <vector>

#include "utf8_safe.h"

using cyime::SafeDistance;
using cyime::SafeNext;

namespace {

std::vector<uint32_t> Codes(const std::string& text) {
  std::vector<uint32_t> out;
  for (auto p = text.begin(); p != text.end();) out.push_back(SafeNext(p, text.end()));
  return out;
}

}  // namespace

TEST(Utf8Safe, WellFormedAsTheCheckedOnes) {
  for (const std::string text : {"", "a", "中文", "S形😀，ok", "\xF0\x9F\x98\x80\xE4\xB8\xAD"}) {
    EXPECT_EQ(SafeDistance(text), utf8::distance(text.begin(), text.end())) << text;
    std::vector<uint32_t> checked;
    for (auto p = text.begin(); p != text.end();) checked.push_back(utf8::next(p, text.end()));
    EXPECT_EQ(Codes(text), checked) << text;
  }
}

TEST(Utf8Safe, MalformedNeitherThrowsNorStepsPastTheEnd) {
  const std::string lone_surrogate = "\xED\xA0\x80";        // unicode.lua for Ud800
  const std::string gbk = "\xD6\xD0\xCE\xC4";               // 中文 in GBK: no byte continues another
  const std::string cut = "\xE4\xB8\xAD\xE6\x96";            // 中 and half of 文
  const std::string stray = "\x80\x80\xE4\xB8\xAD";          // continuation bytes first
  const std::string lead_at_end = "\xE4\xB8\xAD\xF0";
  EXPECT_THROW(utf8::distance(lone_surrogate.begin(), lone_surrogate.end()), utf8::exception);
  EXPECT_EQ(SafeDistance(lone_surrogate), 1);
  EXPECT_EQ(Codes(lone_surrogate), std::vector<uint32_t>{0xFFFD});
  EXPECT_EQ(SafeDistance(gbk), 4);
  EXPECT_EQ(Codes(gbk), std::vector<uint32_t>(4, 0xFFFD));
  EXPECT_EQ(SafeDistance(cut), 2);
  EXPECT_EQ(Codes(cut), (std::vector<uint32_t>{0x4E2D, 0xFFFD}));
  EXPECT_EQ(SafeDistance(stray), 2);
  EXPECT_EQ(Codes(stray), (std::vector<uint32_t>{0xFFFD, 0x4E2D}));
  EXPECT_EQ(Codes(lead_at_end), (std::vector<uint32_t>{0x4E2D, 0xFFFD}));
  for (const auto& text : {lone_surrogate, gbk, cut, stray, lead_at_end})
    EXPECT_EQ(SafeDistance(text), static_cast<std::ptrdiff_t>(Codes(text).size())) << "as many as the steps";
}
