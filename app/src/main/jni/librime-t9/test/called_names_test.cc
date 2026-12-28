#include <gtest/gtest.h>

#include <filesystem>
#include <fstream>
#include <memory>
#include <string>
#include <vector>

#include "called_names.h"

namespace {

std::string Found(const cyime::PersonNames& names, const std::string& text) {
  std::string out;
  for (const auto& name : cyime::CalledNames(text, names)) out += text.substr(name.at, name.bytes) + "@" + std::to_string(name.at / 3) + " ";
  return out;
}

}  // namespace

TEST(CalledNames, SurnamesPeopleAreCalledBy) {
  const auto table = std::filesystem::temp_directory_path() / "called_names_test.txt";
  std::ofstream(table, std::ios::binary) << "S\t王\t7.17\nS\t张\t6.74\nS\t陆\t0.6\nS\t欧阳\t0.07\nS\t欧\t0.05\nG\t欣怡\t8\nT\t姐\t270\nT\t总\t500\nT\t老师\t2400\n";
  cyime::PersonNames names;
  ASSERT_TRUE(names.Load(table.string(), [](const std::string& text) { return text == "张" ? 1 : text == "小" ? 2 : text == "王" ? 3 : text == "陆" ? 4 : text == "欧阳" ? 5 : text == "欧" ? 6 : -1; },
                         [](int32_t word) { return word == 2 ? -6.0 : -12.0; }));
  EXPECT_EQ("张@0 ", Found(names, "张姐在吗"));
  EXPECT_EQ("张@1 ", Found(names, "跟张老师说一声"));
  EXPECT_EQ("陆@2 ", Found(names, "让小陆来接你")) << "after 小";
  EXPECT_EQ("王@1 ", Found(names, "老王"));
  EXPECT_EQ("欧阳@0 ", Found(names, "欧阳老师好")) << "the longer surname";
  EXPECT_EQ("王@0 张@3 ", Found(names, "王总和张总都来"));
  EXPECT_EQ("陆@1 ", Found(names, "小陆总到了")) << "once, not again before 总";
  for (const char* none : {"", "姐", "张", "张欣怡在吗", "章节发我", "小说", "老师好", "\xE5\xBC", "abc张", "姐姐在吗"}) EXPECT_EQ("", Found(names, none)) << none;
  EXPECT_NEAR(6.74, cyime::CalledNames("张姐在吗", names).front().share, 1e-9);

  // The word model's half: 姐 after 张, 张 after 小, and nothing else.
  const auto said = [&](const char* text) { return names.Of(text); };
  EXPECT_TRUE(std::isfinite(names.Next(1, said("姐"))));
  EXPECT_NEAR(std::log(cyime::PersonNames::kPrefixed) + 6 + std::log(0.0674), names.Next(2, said("张")), 1e-9);
  EXPECT_GT(names.Next(2, said("张")), names.Next(2, said("陆"))) << "the commoner surname";
  EXPECT_FALSE(std::isfinite(names.Next(2, said("姐"))));
  EXPECT_FALSE(std::isfinite(names.Next(2, said("欣怡")))) << "小欣怡 is no surname after 小";
  EXPECT_FALSE(std::isfinite(names.Next(1, said("张"))));
  EXPECT_FALSE(std::isfinite(names.Next(-1, said("张"))));
  EXPECT_FALSE(names.Of("章节").Any());
  std::filesystem::remove(table);
}

TEST(CalledNames, PeopleTheUserKnows) {
  const auto table = std::filesystem::temp_directory_path() / "called_names_known.txt";
  std::ofstream(table, std::ios::binary) << "S\t许\t0.66\nS\t师\t0.03\nS\t和\t0.03\nS\t邱\t0.25\nT\t老师\t2400\nG\t欣怡\t8\n";
  auto names = std::make_shared<cyime::PersonNames>();
  // 许 and 邱 are hardly ever anything but surnames, 和 stands everywhere.
  ASSERT_TRUE(names->Load(table.string(), [](const std::string& text) { return text == "许" ? 1 : text == "邱" ? 2 : text == "和" ? 3 : text == "师" ? 4 : -1; },
                          [](int32_t word) { return word == 3 ? -4.0 : -13.0; }));
  std::filesystem::remove(table);
  cyime::KnownCalled::Forget();
  cyime::KnownCalled::Note("许老师");
  EXPECT_FALSE(cyime::KnownCalled::Has("许老师")) << "no table read yet";
  cyime::PersonNames::Share(names);
  for (const char* text : {"许老师", "小邱", "和老师", "许欣怡", "谢谢许老师", "许", ""}) cyime::KnownCalled::Note(text);
  EXPECT_TRUE(cyime::KnownCalled::Has("许老师"));
  EXPECT_TRUE(cyime::KnownCalled::Has("小邱"));
  for (const char* none : {"和老师", "许欣怡", "谢谢许老师", "许", ""}) EXPECT_FALSE(cyime::KnownCalled::Has(none)) << none;
  EXPECT_EQ("许@2 ", Found(*names, "谢谢许老师")) << "and not 师 after 老";
  EXPECT_TRUE(cyime::CalledNames("老师好", *names).empty());
  EXPECT_TRUE(cyime::CalledNames("我和老师说", *names).empty()) << "和 is hardly a surname";
  cyime::KnownCalled::Forget();
  EXPECT_FALSE(cyime::KnownCalled::Has("许老师"));
  cyime::PersonNames::Share(nullptr);
}
