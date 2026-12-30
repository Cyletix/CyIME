// numeral_spans.h: where the reading of a sentence says a number with its unit, and how much the sentence model is helped.
#include "../numeral_spans.h"

#include <cstdio>
#include <sstream>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

// The pull towards `to`, or -9 when `text` would not be asked about so written.
static double Pull(const std::string& text, const std::string& readings, const std::string& to) {
  std::vector<std::string> characters, syllables;
  for (std::size_t i = 0; i < text.size(); i += 3) characters.push_back(text.substr(i, 3));
  std::istringstream in(readings);
  for (std::string one; in >> one;) syllables.push_back(one);
  for (const auto& span : cyime::numeral::Find(characters, syllables))
    if (std::string(text).replace(3 * span.at, span.text.size(), span.text) == to) return span.pull;
  return -9;
}
static bool Quiet(const std::string& text, const std::string& readings) {
  std::vector<std::string> characters, syllables;
  for (std::size_t i = 0; i < text.size(); i += 3) characters.push_back(text.substr(i, 3));
  std::istringstream in(readings);
  for (std::string one; in >> one;) syllables.push_back(one);
  return cyime::numeral::Find(characters, syllables).empty();
}

int main() {
  // The digit behind a number and its unit, at the end or before a word that may follow it.
  CHECK(Pull("三十八度无", "san shi ba du wu", "三十八度五") == 4 && Pull("十九块死了", "shi jiu kuai si le", "十九块四了") == 3);
  CHECK(Quiet("三十八度无所谓", "san shi ba du wu suo wei") && Quiet("十九度死人了", "shi jiu du si ren le"));
  // What may well stand there stays, but for a fever.
  CHECK(Quiet("明天八点起", "ming tian ba dian qi") && Quiet("水果五斤起", "shui guo wu jin qi") && Quiet("给你三块吧", "gei ni san kuai ba"));
  CHECK(Quiet("有三十八度吧", "you san shi ba du ba") && Quiet("体温有三十八度吧", "ti wen you san shi ba du ba") && Quiet("两块儿", "liang kuai er"));
  CHECK(Pull("发烧三十八度吧", "fa shao san shi ba du ba", "发烧三十八度八") == 4 && Pull("烧到三十六度起", "shao dao san shi liu du qi", "烧到三十六度七") == 4);
  CHECK(Pull("孩子无尽无量", "hai zi wu jin wu liang", "孩子五斤五两") == 2);
  CHECK(Pull("空调开始一度", "kong tiao kai shi yi du", "空调开十一度") == 3 && Quiet("开始一段", "kai shi yi duan"));
  // Prices only behind what a price does.
  CHECK(Pull("涨到就快死了", "zhang dao jiu kuai si le", "涨到九块四了") == 3 && Quiet("我就快死了", "wo jiu kuai si le"));
  CHECK(Quiet("打车就是快", "da che jiu shi kuai") && Quiet("其实快好了", "qi shi kuai hao le") && Quiet("也就是三块钱", "ye jiu shi san kuai qian"));
  CHECK(Pull("买吧瓶水", "mai ba ping shui", "买八瓶水") == 1 && Quiet("把瓶水喝了", "ba ping shui he le") && Pull("抢了吧毛", "qiang le ba mao", "抢了八毛") == 4);
  CHECK(Quiet("起毛了", "qi mao le") && Quiet("我的旧毛衣", "wo de jiu mao yi"));
  CHECK(Quiet("要死一块死", "yao si yi kuai si"));
  // 九十 and 就是: with a digit only behind what is measured, without one nothing else can stand there.
  CHECK(Pull("考了就是八分", "kao le jiu shi ba fen", "考了九十八分") == 3 && Quiet("他就是六斤", "ta jiu shi liu jin") && Pull("得了就是无分", "de le jiu shi wu fen", "得了九十五分") == 3);
  CHECK(Pull("体重就是斤", "ti zhong jiu shi jin", "体重九十斤") == 3 && Pull("高度就是厘米", "gao du jiu shi li mi", "高度九十厘米") == 3);
  CHECK(Pull("一杯酒十毫升", "yi bei jiu shi hao sheng", "一杯九十毫升") == 3 && Pull("奶奶就是碎了", "nai nai jiu shi sui le", "奶奶九十岁了") == 1);
  CHECK(Pull("语文就是八分", "yu wen jiu shi ba fen", "语文九十八分") == 3 && Quiet("语文就是八分钟的听力", "yu wen jiu shi ba fen zhong de ting li"));
  CHECK(Quiet("走过去就是六分钟", "zou guo qu jiu shi liu fen zhong") && Quiet("一口价就是五块", "yi kou jia jiu shi wu kuai") && Pull("水温就是五度", "shui wen jiu shi wu du", "水温九十五度") == 3);
  CHECK(Pull("奶奶就十二岁", "nai nai jiu shi er sui", "奶奶九十二岁") == 3 && Quiet("孩子就十二岁", "hai zi jiu shi er sui") && Quiet("奶奶就十二块钱", "nai nai jiu shi er kuai qian"));
  // 还有就是 at the beginning says what else there is; behind something it counts what is left.
  CHECK(Pull("高考还有就是五天", "gao kao hai you jiu shi wu tian", "高考还有九十五天") == 3 && Quiet("还有就是五天", "hai you jiu shi wu tian"));
  CHECK(Quiet("还有就是三块钱的差价", "hai you jiu shi san kuai qian de cha jia") && Pull("只剩就是八斤", "zhi sheng jiu shi ba jin", "只剩九十八斤") == 3);
  // Said both ways: left as it is.
  CHECK(Quiet("一共就是三天", "yi gong jiu shi san tian") && Quiet("打折后就是五块钱", "da zhe hou jiu shi wu kuai qian"));
  CHECK(Quiet("还有就是明天", "hai you jiu shi ming tian"));
  CHECK(Quiet("那就是五分", "na jiu shi wu fen") && Quiet("重点就是天气", "zhong dian jiu shi tian qi") && Quiet("理由就是分手了", "li you jiu shi fen shou le"));
  CHECK(Quiet("就是块石头", "jiu shi kuai shi tou") && Quiet("一共就十块", "yi gong jiu shi kuai") && Quiet("说了就是说了", "shuo le jiu shi shuo le"));
  // A digit behind a round number at the end; 起, 吧, 亿 and 就 with something behind it stay.
  CHECK(Pull("月薪八千就", "yue xin ba qian jiu", "月薪八千九") == 4 && Pull("才五千而", "cai wu qian er", "才五千二") == 4 && Pull("有三万死了", "you san wan si le", "有三万四了") == 4 && Pull("花了两百就", "hua le liang bai jiu", "花了两百九") == 4);
  CHECK(Pull("彩礼要留万一", "cai li yao liu wan yi", "彩礼要六万一") == 1 && Quiet("不怕一万就怕万一", "bu pa yi wan jiu pa wan yi") && Quiet("以防万一", "yi fang wan yi"));
  CHECK(Quiet("八千起", "ba qian qi") && Quiet("给你一百吧", "gei ni yi bai ba") && Quiet("一百就一百", "yi bai jiu yi bai") && Quiet("我出一千就行", "wo chu yi qian jiu xing") && Quiet("投资一百亿", "tou zi yi bai yi") && Quiet("第一百期", "di yi bai qi"));
  // Digits read one by one.
  CHECK(Pull("尾号三五七吧", "wei hao san wu qi ba", "尾号三五七八") == 2 && Pull("尾号七七就", "wei hao qi qi jiu", "尾号七七九") == 4 && Pull("工号零零无", "gong hao ling ling wu", "工号零零五") == 4 && Quiet("二零吧", "er ling ba") && Quiet("三五七吧", "san wu qi ba"));
  CHECK(Quiet("就是金钱崇拜", "jiu shi jin qian chong bai") && Pull("打车就是块钱", "da che jiu shi kuai qian", "打车九十块钱") == 3);
  // Written as another word that reads the same (2026-12-31).
  CHECK(Pull("美金四块五", "mei jin si kuai wu", "每斤四块五") == 5 && Quiet("换美金五块", "huan mei jin wu kuai") && Quiet("美金三万", "mei jin san wan") && Quiet("美金汇率", "mei jin hui lv"));
  CHECK(Pull("首富二十万二", "shou fu er shi wan er", "首付二十万二") == 5 && Pull("首富要三十万", "shou fu yao san shi wan", "首付要三十万") == 5);
  CHECK(Quiet("给他美金五块", "gei ta mei jin wu kuai") && Quiet("中国首富五千万", "zhong guo shou fu wu qian wan") && Quiet("首富万科老板", "shou fu wan ke lao ban") && Quiet("首富一万块钱都不捐", "shou fu yi wan kuai qian dou bu juan"));
  CHECK(Quiet("保定一桌菜多少钱", "bao ding yi zhuo cai duo shao qian") && Quiet("价格定一桌八百", "jia ge ding yi zhuo ba bai") && Quiet("做一百路的监控", "zuo yi bai lu de jian kong"));
  CHECK(Quiet("你不想学数学就是吧", "ni bu xiang xue shu xue jiu shi ba") && Quiet("你都考了就是吧", "ni dou kao le jiu shi ba") && Quiet("七点到八点间", "qi dian dao ba dian jian"));
  CHECK(Quiet("我们车厢是五排", "wo men che xiang shi wu pai") && Quiet("越共三千人", "yue gong san qian ren") && Quiet("春晚红包五百亿", "chun wan hong bao wu bai yi") && Quiet("鞋子二十万吗", "xie zi er shi wan ma"));
  CHECK(Quiet("语文就十分钟", "yu wen jiu shi fen zhong") && Quiet("高度就十厘米", "gao du jiu shi li mi") && Quiet("宽度就是五厘米", "kuan du jiu shi wu li mi"));
  CHECK(Quiet("首富排名第一", "shou fu pai ming di yi") && Quiet("首府二十万人口", "shou fu er shi wan ren kou") && Quiet("首富有几千亿", "shou fu you ji qian yi") && Quiet("首富三万亿", "shou fu san wan yi"));
  CHECK(Pull("定三张票", "ding san zhang piao", "订三张票") == 3 && Pull("我定了两间房", "wo ding le liang jian fang", "我订了两间房") == 3 && Pull("定一桌年夜饭", "ding yi zhuo nian ye fan", "订一桌年夜饭") == 3);
  CHECK(Quiet("定三个目标", "ding san ge mu biao") && Quiet("肯定一张票都没了", "ken ding yi zhang piao dou mei le") && Quiet("决定两桌", "jue ding liang zhuo") && Quiet("定金两百", "ding jin liang bai"));
  CHECK(Pull("做就是二路公交", "zuo jiu shi er lu gong jiao", "坐九十二路公交") == 4 && Pull("做五零二路到医院", "zuo wu ling er lu dao yi yuan", "坐五零二路到医院") == 4 && Quiet("做一路人", "zuo yi lu ren"));
  CHECK(Pull("实力零点吧", "shi li ling dian ba", "视力零点八") == 4 && Quiet("实力一点都不差", "shi li yi dian dou bu cha") && Quiet("实力有点强", "shi li you dian qiang"));
  CHECK(Pull("以公司为", "yi gong si wei", "一共四位") == 4 && Quiet("以公司为单位", "yi gong si wei dan wei") && Pull("要纠纷", "yao jiu fen", "要九份") == 3 && Quiet("要气氛", "yao qi fen"));
  CHECK(Pull("十二点一刻间", "shi er dian yi ke jian", "十二点一刻见") == 4 && Quiet("八点那间", "ba dian na jian") && Quiet("两点间", "liang dian jian") && Pull("八点十分间", "ba dian shi fen jian", "八点十分见") == 4 && Quiet("美金十块", "mei jin shi kuai") && Quiet("首富两千万的豪车", "shou fu liang qian wan de hao che"));
  CHECK(Pull("来了是九个人", "lai le shi jiu ge ren", "来了十九个人") == 2 && Quiet("来了是三个男的", "lai le shi san ge nan de") && Quiet("来了是一位老师", "lai le shi yi wei lao shi"));
  CHECK(Pull("四车厢是二排", "si che xiang shi er pai", "四车厢十二排") == 3 && Pull("六十万越共四千", "liu shi wan yue gong si qian", "六十万月供四千") == 5 && Quiet("越共中央", "yue gong zhong yang"));
  CHECK(Pull("月薪八千亿", "yue xin ba qian yi", "月薪八千一") == 6 && Quiet("市值八千亿", "shi zhi ba qian yi") && Quiet("工资亏了一百亿", "gong zi kui le yi bai yi") && Pull("工资才五千以", "gong zi cai wu qian yi", "工资才五千一") == 6);
  CHECK(Pull("数学就是吧", "shu xue jiu shi ba", "数学九十八") == 4 && Quiet("数学就是难", "shu xue jiu shi nan") && Pull("体重就十二斤", "ti zhong jiu shi er jin", "体重九十二斤") == 2 && Quiet("他就十厘米", "ta jiu shi li mi"));
  CHECK(Pull("鞋子三十七吗", "xie zi san shi qi ma", "鞋子三十七码") == 3 && Quiet("你今年三十七吗", "ni jin nian san shi qi ma") && Quiet("鞋子一百二吗", "xie zi yi bai er ma") && Quiet("美金五百块", "mei jin wu bai kuai"));
  CHECK(Pull("烧到三十八度以", "shao dao san shi ba du yi", "烧到三十八度一") == 4 && Quiet("烧到三十八度以上", "shao dao san shi ba du yi shang"));
  // A number already, readings that do not go with the characters, nothing at all.
  CHECK(Quiet("三十八度五", "san shi ba du wu") && Quiet("十四个人", "shi si ge ren") && Quiet("三十八度无", "san shi ba du") && Quiet("", ""));
  if (!failures) std::puts("numeral_spans_test passed");
  return failures != 0;
}
