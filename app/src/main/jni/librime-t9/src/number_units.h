// What is counted or numbered right after a number in figures: 25 + 岁, 12 + 件, 第5 + 章 (2027-01-02).
//
// The texts of the word model were cut at every figure. number_before.h lets it read on from the numeral and from the beginning of a
// sentence, but both know little of these words: nobody writes 二十五岁 there, and no sentence begins with 岁, 件 or 章. 25 sui gave 随, 12 jian
// 间, 第5 zhang 张, 5 ye 爷. So the third reading, beside those two, is this list: about how often each word follows a number. Read off
// what follows figures in half of two public collections of dialogues (KdConv, CrossWOZ) and numerals in the subtitles of CPED, then
// put by hand into steps, as their subjects (films, sights, a detective series) are not everybody's. 到, 多 and 左右 belong to numbers
// as much, and so do the small words that go on after one that stands by itself (他今年18了吧): without them 500 dao gave 道, 18 ba 把. Only how likely the first word is;
// what follows it is the model's (岁|的|孩子). A word that is not listed has the two other readings as before.
//
// Header only, no Rime types. Tested in test/number_units_test.cc.
#ifndef CYIME_NUMBER_UNITS_H_
#define CYIME_NUMBER_UNITS_H_

#include <cstddef>
#include <cstdlib>
#include <string>

namespace cyime {

enum class Numbered { kNothing, kAmount, kOrdinal };

struct UnitStep { double value; const char* words; };  // ln P(word | a number), and the words

// 3, 25, 4.5
constexpr UnitStep kAmountUnits[] = {
    {-3.3, "个 年 月 日 号 点 天 块 元 分 岁 人 次 "},
    {-4.5, "楼 层 晚 米 家 位 件 条 斤 集 秒 度 句 只 本 包 瓶 杯 遍 套 种 份 页 级 节 袋 折 克 万 亿 张 分钟 小时 块钱 公里 周 路 辆 届 倍 到 多 了 的 吗 吧 不 也 就 都 "
           "点半 点钟 个月 万块 "},
    {-5.5, "栋 间 双 章 首 部 座 名 室 片 盒 箱 碗 粒 颗 根 把 台 棵 支 道 口 课 题 组 班 排 线 星 街 项 场 代 圈 串 批 期 秒钟 "
           "公斤 厘米 毫米 毫升 平 平米 平方 平方米 年级 单元 月份 点多 分半 周岁 周年 年代 星级 万元 亿元 美元 美金 块多 左右 以上 以下 以内 至 呢 是 很 还 太 够 步 毛 毛钱 成 寸 尺 吨 升 瓦 "
           "号楼 号线 号院 号店 "},
    {-7.0, "码 幢 亩 辑 曲 番 幅 扇 顶 匹 桌 桶 罐 听 股 枝 朵 户 轮 卷 篇 段 行 列 栏 磅 档 格 局 则 笔 门 顿 滴 帧 匙 勺 针 剂 餐 人份 英寸 千米 千克 "
           "平方公里 世纪 日元 欧元 英镑 港币 "},
};
// 第5, 第12
constexpr UnitStep kOrdinalUnits[] = {
    {-2.5, "个 次 天 名 章 集 届 "},
    {-3.5, "页 题 期 条 步 "},
    {-4.5, "了 的 是 种 关 节 课 句 段 层 轮 位 遍 年 行 组 代 张 家 篇 卷 件 排 周 部 季 场 站 首 号 栋 针 杯 级 格 版 块 "
           "个月 小节 单元 小时 分钟 "},
};

// How the text before the composition ends, its numbers read as they are said (ReadNumbers) and a number last.
inline Numbered NumberedAt(const std::string& read) {
  static const char* const kNumerals[] = {"零", "一", "二", "两", "三", "四", "五", "六", "七", "八", "九", "十", "百", "千", "万", "点"};
  constexpr size_t kHan = 3;
  const auto ends = [&](size_t end, const char* word) {
    const std::string w(word);
    return end >= w.size() && !read.compare(end - w.size(), w.size(), w);
  };
  size_t start = read.size();
  size_t point = std::string::npos;
  for (bool on = true; on && start >= kHan;) {
    on = false;
    for (const char* numeral : kNumerals)
      if (ends(start, numeral)) {
        start -= kHan;
        if (numeral == kNumerals[15]) point = start;
        on = true;
        break;
      }
  }
  if (start == read.size()) return Numbered::kNothing;
  for (const char* before : {"周", "星期", "礼拜"}) if (ends(start, before)) return Numbered::kNothing;  // 周2 + 见, not 件
  if (point != std::string::npos) {  // 8:30 is a time (八点三十), 4.5 an amount (四点五)
    const std::string behind = read.substr(point + kHan);
    if (behind.empty() || behind.find("十") != std::string::npos || behind.find("零") != std::string::npos) return Numbered::kNothing;
  }
  return ends(start, "第") ? Numbered::kOrdinal : Numbered::kAmount;
}

// The share of this reading beside the two others. CYIME_NUMBER_UNITS, host comparisons: 0 = without it.
inline double UnitShare() {
  static const double share = [] { const char* v = std::getenv("CYIME_NUMBER_UNITS"); return v && *v ? std::atof(v) : 0.3; }();
  return share;
}

// Calls `each(word, ln P)` for every word of the list, the likelier place first where one stands twice.
template <class Each>
void ForUnits(Numbered kind, Each each) {
  const auto read = [&](const UnitStep& step) {
    std::string word;
    for (const char* c = step.words; *c; ++c)
      if (*c != ' ') word += *c;
      else if (!word.empty()) { each(word, step.value); word.clear(); }
  };
  if (kind == Numbered::kAmount) for (const auto& step : kAmountUnits) read(step);
  if (kind == Numbered::kOrdinal) for (const auto& step : kOrdinalUnits) read(step);
}

}  // namespace cyime

#endif  // CYIME_NUMBER_UNITS_H_
