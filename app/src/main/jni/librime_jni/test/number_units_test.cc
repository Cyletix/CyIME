// 数字后面打量词（25 + 岁、12 + 件、第5 + 章）：哪些地方算数着东西，词表里有没有写重、写错（number_units.h，不用数据）。
// number_units.h: where something is counted or numbered, and the list of what is.
#include <number_before.h>
#include <number_units.h>

#include <cmath>
#include <cstdio>
#include <map>
#include <string>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

using cyime::Numbered;
// As the engine asks: the text with its numbers as they are said, without the mark behind the last one.
static Numbered At(const std::string& text) {
  std::string read = cyime::ReadNumbers("\x1e" + text);
  if (!cyime::EndsInNumber(read)) return Numbered::kNothing;
  read.pop_back();
  return cyime::NumberedAt(read);
}

int main() {
  for (const char* text : {"25", "今年25", "一共12", "4.5", "12月3", "2026", "涨了100", "3 ", "2"}) CHECK(At(text) == Numbered::kAmount);
  for (const char* text : {"第5", "我看到第12", "第2"}) CHECK(At(text) == Numbered::kOrdinal);
  // 周2见, 8:30见: a day and a time, nothing is counted. And no number at all.
  for (const char* text : {"周2", "星期3", "礼拜5", "明天8:30", "8:05", "8:00", "你好", "", "K60", "第5章"}) CHECK(At(text) == Numbered::kNothing);
  // Bytes that are no text, and a number alone: no reading outside the text.
  CHECK(cyime::NumberedAt("") == Numbered::kNothing);
  CHECK(cyime::NumberedAt("\xe4\xba") == Numbered::kNothing);
  CHECK(cyime::NumberedAt("五") == Numbered::kAmount);

  for (const auto kind : {Numbered::kAmount, Numbered::kOrdinal}) {
    std::map<std::string, double> units;
    double sum = 0;
    cyime::ForUnits(kind, [&](const std::string& word, double value) {
      CHECK(word.size() % 3 == 0 && value < 0);
      if (!units.emplace(word, value).second) { std::printf("twice: %s\n", word.c_str()); ++failures; }
      sum += std::exp(value);
    });
    CHECK(units.size() > 30);
    CHECK(sum > 0.8 && sum < 1.5);   // chances: not far from one in all
    std::printf("%zu words, %.2f in all\n", units.size(), sum);
  }
  int none = 0;
  cyime::ForUnits(Numbered::kNothing, [&](const std::string&, double) { ++none; });
  CHECK(!none);
  if (!failures) std::puts("number_units_test passed");
  return failures != 0;
}
