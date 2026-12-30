// 收款码发我, 链接发你了, 会议纪要发他一份: something that is sent, and to whom.
//
// 打我 stands on the same keys as 发我 on nine and 14 keys, 罚我 sounds the same, and in the public replies both models learnt from people
// say 打我 far more often. After the name of a thing that is sent by phone it is hardly ever that (2026-12-29: of 43 such sentences
// 22 were right on nine keys, 28 on 14; what came first was 收款码打我, 菜单打我, 会议纪要罚我). So the sentence model's score of a sentence that
// says 发 right after such a thing gets this much on top. Only for ordering sentences made for the same keys.
//
// The things: written by hand. None that also hits or calls (电话打我, 手机), nor one a story goes on after (结果打我, 他因为成绩打我).
// A text needs the thing right before 发, or one of the few words that go between. A first version asked no more than that and made
// 没写作业打我 没写作业发我, 看到信息打我电话 …发我电话: not where somebody is called or slapped, nor behind a reason to be hit.
//
// Header only, no Rime types: tested in test/thing_sent_test.cc.
#ifndef CYIME_THING_SENT_H_
#define CYIME_THING_SENT_H_

#include <cstddef>
#include <cstdlib>
#include <string>
#include <string_view>

namespace cyime {

constexpr double kThingSentGain = 4.0;

inline double ThingSentGain() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_THING_SENT=0 is the engine without this.
  static const double gain = [] {
    const char* v = std::getenv("CYIME_THING_SENT");
    return v && *v ? std::atof(v) : kThingSentGain;
  }();
  return gain;
#else
  return kThingSentGain;
#endif
}

// How long the thing is at the end of `text`; 0: none is there.
inline std::size_t EndsWithThing(std::string_view text) {
  static constexpr std::string_view kThings[] = {
      "链接", "地址", "定位", "位置", "照片", "图片", "截图", "原图", "视频", "音频", "录音", "文件", "文档", "资料", "材料", "名单", "清单",
      "表格", "简历", "账号", "帐号", "密码", "款码", "二维码", "验证码", "邀请码", "取件码", "单号", "房间号", "会议号", "身份证", "证号", "卡号",
      "手机号", "微信号", "号码", "答案", "作业", "课件", "讲义", "笔记", "菜单", "歌单", "报价单", "订单", "发票", "合同", "图纸", "方案",
      "报告", "纪要", "通知", "行程", "攻略", "路线", "价格", "报价", "尺寸", "成绩单", "病历", "化验单", "网址", "教程",
      "代码", "日程", "时间表", "课表", "抬头", "模板", "稿子", "初稿", "论文", "红包", "消息", "信息", "邮件", "名片", "表情包", "明细", "账单", "数据",
  };
  for (const auto thing : kThings)
    if (text.size() >= thing.size() && text.substr(text.size() - thing.size()) == thing) return thing.size();
  return 0;
}

// 用文件打我, 拿笔记打我, 拿着成绩单打我: what is in the hand hits. (拿手机拍张照片发我: not the thing itself.)
inline bool InHand(std::string_view before_thing) {
  for (const std::string_view hand : {"用", "拿", "拿着", "拿了", "举着", "抄起"})
    if (before_thing.size() >= hand.size() && before_thing.substr(before_thing.size() - hand.size()) == hand) return true;
  return false;
}

// What comes before or behind says that somebody is hit or called.
inline bool SaysHit(std::string_view before, std::string_view behind) {
  for (const std::string_view reason : {"没写", "没交", "没做", "因为", "为了", "对着", "拿着", "占", "抢", "骂", "一看", "再不", "撕"})
    if (before.find(reason) != std::string_view::npos) return true;
  // 看到信息打我手机, 有通知打我座机: whoever sees it is to call. 验证码发我手机 has none of these.
  for (const std::string_view phone : {"手机", "座机", "手里", "坐骑"})  // the last two are read from the same keys
    if (behind.substr(0, phone.size()) == phone)
      for (const std::string_view seen : {"看到", "看见", "收到", "听到", "接到", "有", "找到", "找不到", "到了", "没"})
        if (before.find(seen) != std::string_view::npos) return true;
  for (const std::string_view what : {"电话", "一顿", "一巴掌", "耳光", "脸", "的脸", "手心", "的手", "屁股", "干嘛", "干什么"})
    if (behind.substr(0, what.size()) == what) return true;
  return false;
}

// Whether `text` says that a thing is sent to somebody.
inline bool SaysThingSent(std::string_view text) {
  constexpr std::string_view kSend = "发";
  for (size_t at = text.find(kSend); at != std::string_view::npos; at = text.find(kSend, at + kSend.size())) {
    const std::string_view behind = text.substr(at + kSend.size());
    bool whom = false;
    for (const std::string_view person : {"我", "你", "他", "她"}) whom = whom || behind.substr(0, person.size()) == person;
    if (!whom) continue;
    const std::string_view before = text.substr(0, at);
    if (SaysHit(before, behind.substr(kSend.size()))) continue;  // 我, 你 are as long as 发
    const auto sent = [](std::string_view upto) {
      const std::size_t thing = EndsWithThing(upto);
      return thing && !InHand(upto.substr(0, upto.size() - thing));
    };
    if (sent(before)) return true;
    for (const std::string_view between : {"都", "也", "先", "再", "快", "全", "重新", "直接", "赶紧", "马上", "一起", "已经"})
      if (before.size() > between.size() && before.substr(before.size() - between.size()) == between &&
          sent(before.substr(0, before.size() - between.size()))) return true;
  }
  return false;
}

// Where 发 in `text` at `at` is said to 你, 我, 他, 她 as a word of its own (not 头发你, 沙发我).
inline bool VerbToSomebody(std::string_view text, std::size_t at, std::string_view verb) {
  constexpr std::size_t kOne = 3;  // bytes of a Han character
  if (text.substr(at, kOne) != verb) return false;
  const std::string_view whom = text.substr(at + kOne, kOne), last = at >= kOne ? text.substr(at - kOne, kOne) : std::string_view();
  for (const std::string_view other : {"头", "沙", "爆", "批", "开", "出"})
    if (last == other && !(at >= 2 * kOne && text.substr(at - 2 * kOne, 2 * kOne) == "回头")) return false;
  return whom == "你" || whom == "我" || whom == "他" || whom == "她";
}

// `text` with the 发 of its first 发你, 发我, 发他, 发她 turned into 打, or the 打 of 打你 … into 发; empty: it says neither.
inline std::string OtherVerb(std::string_view text) {
  for (std::size_t at = 0; at < text.size(); ++at)
    for (const bool send : {true, false}) {
      const std::string_view verb = send ? "发" : "打", other = send ? "打" : "发";
      if (!VerbToSomebody(text, at, verb)) continue;
      std::string swapped(text);
      swapped.replace(at, verb.size(), other);
      return swapped;
    }
  return std::string();
}

}  // namespace cyime

#endif  // CYIME_THING_SENT_H_
