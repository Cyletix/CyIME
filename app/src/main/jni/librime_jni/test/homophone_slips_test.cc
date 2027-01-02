// homophone_slips.h: where a character another one is often written for is asked about, and how much the models are helped.
#include "../homophone_slips.h"

#include <cstdio>

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::printf("%s:%d: %s\n", __FILE__, __LINE__, #x); ++failures; } } while (0)

using cyime::homophone::Ahead;
using cyime::homophone::Find;
using cyime::homophone::FindFirst;
using cyime::homophone::Pairs;
using cyime::homophone::Written;

// The pull towards `to`, or -1 when `text` would not be asked about so written.
static double Pull(const std::string& text, const std::string& to) {
  for (const auto& slip : Find(text))
    if (Written(text, slip) == to) return slip.pull;
  return -1;
}

int main() {
  for (const auto& pair : Pairs()) CHECK(std::string(pair.from).size() == std::string(pair.to).size() && pair.reading[0]);
  // Before 很, 太, 怎么样 a 的 is less often one; before a noun it is not asked about at all.
  CHECK(Pull("写的太潦草了", "写得太潦草了") == 2.25);
  CHECK(Pull("累的走不动了", "累得走不动了") == 2.25);
  CHECK(Pull("你打的电话", "你打得电话") == -1 && Pull("今天的菜做的好吃吗", "今天的菜做得好吃吗") == 1.5 && Pull("我跑的快", "我跑得快") == 1.5 && Pull("玩的高兴吗", "玩得高兴吗") == 1.5);
  CHECK(Pull("气的我睡不着", "气得我睡不着") == 1.5 && Pull("考的不错", "考得不错") == 1.5 && Pull("玩的又开心又累", "玩得又开心又累") == 1.5);
  for (const char* text : {"餐馆的营业时间", "这家餐馆的评分多少", "很多的名演员", "他们的分手", "要的强迫症", "开的快车", "买的漂亮衣服"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == -1);
  CHECK(Pull("好的很", "好得很") == 4 && Pull("心里闷的慌", "心里闷得慌") == 4 && Pull("他的慌张", "他得慌张") == -1);
  // Four characters that say how, up to the end; whether it can be done; what it made of somebody; what it is like (2026-12-28).
  for (const char* text : {"路上堵的一动不动", "字写的歪歪扭扭的", "这雨下的没完没了", "屋里收拾的干干净净", "我憋的住", "弄的我很烦躁",
                           "搞的人家措手不及", "瘦的跟猴似的", "拍照把我拍的好胖", "日子过的踏实", "她长的可漂亮了", "时间过的还行", "破的不能再破了"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == 1.5);
  CHECK(Pull("头晕的厉害想吐", "头晕得厉害想吐") == 2.25 && Pull("太阳晒的头疼", "太阳晒得头疼") == 1.5 && Pull("她长的还挺漂亮", "她长得还挺漂亮") == 1.5);
  CHECK(Pull("该说的我都说了", "该说得我都说了") == 0 && Pull("干什么吃的你", "干什么吃得你") == 0);
  for (const char* text : {"我的也很好", "别人的一模一样", "真的跟新的一样", "买的一模一样的手链", "这么多的男男女女", "你的下来了", "磕磕绊绊的也很正常", "他的厉害之处", "做的可以了", "都是你害的你逼的", "那你说的跟财政大权有什么关系", "电话铃铃铃的响了起来", "我打的回来的", "买的到了"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == -1);
  CHECK(Pull("最近头发掉的厉害", "最近头发掉得厉害") == 2.25 && Pull("手机卡的厉害", "手机卡得厉害") == 2.25 && Pull("不知道高热的厉害", "不知道高热得厉害") == 1.5 && Pull("知道台风的厉害", "知道台风得厉害") == 1.5);
  // Not asked about: 上一个, 下一个, 开头, 对比的, what was done to it (independent review, 2026-12-30).
  for (const char* text : {"我用的上一个版本没问题", "我们住的下一个酒店在哪", "跟对比的上一个版本相比", "我只看的开头", "他打的开头是什么",
                           "老板催的我都做完了", "你骂的我都听见了", "他举的手都放下了", "她洗的手也很干净"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == -1);
  CHECK(Pull("这我看的出来", "这我看得出来") > 0 && Pull("我用的上", "我用得上") > 0 && Pull("想的开吗", "想得开吗") > 0 &&
        Pull("催的我都烦了", "催得我都烦了") == 1.5 && Pull("举的手都酸了", "举得手都酸了") > 0 && Pull("比的上他吗", "比得上他吗") > 0);
  // 说的, 有想的那么难: the models alone.
  CHECK(Pull("整的跟真的一样", "整得跟真的一样") == 3 && Pull("说的跟真的似的", "说得跟真的似的") == 3);  // r7-pro leans further to 的
  CHECK(Pull("没写完的起来", "没写完得起来") == -1 && Pull("排队的进去吧", "排队得进去吧") == 0.75 && Pull("我用的跟你一样", "我用得跟你一样") == 0.75 && Pull("路边长的花花草草", "路边长得花花草草") == -1 && Pull("现摘的真甜", "现摘得真甜") == 0 && Pull("屋里收拾的干干净净", "屋里收拾得干干净净") == 1.5);
  CHECK(Pull("便宜的太差了", "便宜得太差了") == -1 && Pull("热的真舒服", "热得真舒服") == -1 && Pull("热的受不了", "热得受不了") == 2.25 && Pull("他要的太多了", "他要得太多了") == 0 && Pull("头发白的很快", "头发白得很快") == 2.25);
  CHECK(Pull("孩子们笑的声音", "孩子们笑得声音") == -1 && Pull("你们的高多了", "你们得高多了") == 0.75 && Pull("客观的历史存在吗", "客观地历史存在吗") == -1);
  CHECK(Pull("你说的都对", "你说得都对") == -1 && Pull("他说的很多话", "他说得很多话") == -1);
  CHECK(Pull("说的真是太好了", "说得真是太好了") == -1 && Pull("他讲的很清楚", "他讲得很清楚") == 2.25);
  CHECK(Pull("有你说的那么严重吗", "有你说得那么严重吗") == 0 && Pull("没有想的那么难", "没有想得那么难") == 0);
  CHECK(Pull("穿的那么漂亮", "穿得那么漂亮") == 2.25);
  CHECK(Pull("你选的挺好看", "你选得挺好看") == 0 && Pull("我带的不够", "我带得不够") == 0 && Pull("他拍的挺好看", "他拍得挺好看") == 2.25);
  // What came of it, a clause (2026-12-29).
  CHECK(Pull("开学典礼站的我腿都麻了", "开学典礼站得我腿都麻了") == 3 && Pull("眼镜压的鼻子疼", "眼镜压得鼻子疼") == 2.5 && Pull("甜的我牙疼", "甜得我牙疼") == 3);
  CHECK(Pull("掉毛掉的满屋子飞", "掉毛掉得满屋子飞") == 2.5 && Pull("油烟呛的直咳嗽", "油烟呛得直咳嗽") == 2.25 && Pull("皮肤干的起皮", "皮肤干得起皮") == 2.5);
  CHECK(Pull("喷的桌面都是水", "喷得桌面都是水") == 1.75 && Pull("忙的饭都没吃", "忙得饭都没吃") == 1.5 && Pull("名字背的比我都熟", "名字背得比我都熟") == 1.5 && Pull("我背的比你重", "我背得比你重") == -1);
  CHECK(Pull("静的能听见心跳", "静得能听见心跳") == 1.5 && Pull("吃饭吃的一头汗", "吃饭吃得一头汗") == 1.75);
  // Somebody's, or things.
  for (const char* text : {"奶奶的腿都肿了", "我的头疼", "你的比我贵", "晒的被子都收了", "打球打的都是新手", "洗衣服洗的手套", "走的比来的多", "大的能塞进去吗", "公司的直属领导", "脸上的发亮的东西",
                           "刚洗的头发都干了", "教练的嗓子都哑了", "校长的比老师早到", "看门的直打盹", "好的我头疼先睡了", "爱跳的腿都细", "你切的我不想吃", "帮忙的连水都没喝"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == -1);
  // Said as one word (was 1.5 at the end, 0.75 behind another word, not asked before more), and how it is at length (2026-12-30).
  for (const char* text : {"你也做的出来", "我扛的起吗", "这我看的出来", "哪条用的上", "你对的起我吗", "时间来的及", "还用的着我养", "买的起房", "说的过去"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == 3);
  CHECK(Pull("变的确实不太好", "变得确实不太好") == 2.25 && Pull("事情做的确实不对", "事情做得确实不对") == 1.5 && Pull("最近穷的没钱网购", "最近穷得没钱网购") == 1.5 && Pull("孩子来的突然", "孩子来得突然") == 1.5);
  for (const char* text : {"他看的出版社不同", "买的起重机", "配的上衣", "听的清华讲座", "我说的上海那家", "用的上好的木料", "比的上一届", "我吃的完了", "买的到了", "忍的住院了", "活的都卖了", "丑的不想要", "学的都忘了", "很穷的没钱"})
    CHECK(Pull(text, std::string(text).replace(std::string(text).find("的"), 3, "得")) == -1);
  // What is 得 or 地 already stays.
  CHECK(Find("说得有道理").empty() && Find("时不时地看一眼").empty());
  // 地, and nouns that are verbs too.
  CHECK(Pull("他认真的听课", "他认真地听课") == 2.0 && Pull("认真的听老师讲", "认真地听老师讲") == 2.0 && Pull("慢慢的靠近", "慢慢地靠近") == 2.0 && Pull("成功的合作", "成功地合作") == 0 && Pull("拼命的赚钱", "拼命地赚钱") == 2.0 && Pull("快乐的生活", "快乐地生活") == 0);
  // Only behind what says how something is done, or, where the words are known, a word of four characters or more.
  const auto Asked = [](const std::string& text) {
    for (const auto& slip : Find(text))
      if (std::string(slip.pair->to) == "地") return slip.after_long ? 1 : 2;
    return 0;
  };
  CHECK(Asked("悄悄的走了") == 2 && Asked("一个个的数") == 2 && Asked("一遍一遍的听") == 2 && Asked("笑嘻嘻的说") == 2 && Asked("主动的打招呼") == 2);
  CHECK(Asked("名正言顺的回来") == 1 && Asked("站内的短信") == 1 && Asked("妈妈的做法") == 1 && Asked("我的看法") == 1);
  CHECK(Asked("找个地方的吃饭") == 0 && Asked("都是有头有脸的有身份的人") == 0 && Asked("感谢你们一如既往的支持") == 0 && Asked("我会尽量的来") == 2);
  // Never at either end, nor before what follows neither.
  CHECK(Find("的确").empty() && Find("我的").empty() && Find("他买的是").empty() && Find("喜欢的人").empty());
  // One 的 too many.
  CHECK(Find("可供您选择的的酒店").empty() && Find("这家餐馆的的地址").empty());
  // Words.
  CHECK(Pull("重新登陆一下", "重新登录一下") == 1.15 && Find("重新登录一下").empty());
  CHECK(Pull("他带着眼镜", "他戴着眼镜") == 0 && Pull("把帐号给我", "把账号给我") == 1.0);
  // 带 that ends a word.
  CHECK(Pull("他把子弹带挂在胸前", "他把子弹戴挂在胸前") == -1 && Find("系好安全带再走").empty() && Find("这一带都是海鲜店").empty());
  CHECK(Pull("带上你的外套以防下雨", "戴上你的外套以防下雨") == -1 && Pull("多带一件厚毛衣", "多戴一件厚毛衣") == -1);
  CHECK(Pull("带上你的帽子", "戴上你的帽子") == 0 && Pull("带上帽子换衣服", "戴上帽子换衣服") == 0);
  CHECK(Find("出门别忘了带口罩").size() == 1 && Find("耳机一带谁也不理").size() == 1 && Find("注意安全带好头盔").size() == 1);
  // 妈, 爸 in the middle of a sentence, if it is one; at the end 吗, 吧 are what they are.
  const auto One = [](const std::string& text) {
    const auto found = Find(text);
    return found.size() == 1 && found[0].one;
  };
  CHECK(One("我吗对你说了") && One("就说是你吗不让去") && One("找我吗什么事") && !One("他带着眼镜"));
  CHECK(Find("还记得我吗").empty() && Find("你爱我吗亲").empty() && Find("睡了吗睡不着").empty() && Find("他吧挺不容易的").empty() && Find("给吗多少钱").empty() && Find("不要他吗孩子怎么办").empty() && Find("忘了我吗我们见过").empty() && Find("我妈说了").empty());
  CHECK(cyime::homophone::IsOne(-20, -9, -14, false) && !cyime::homophone::IsOne(-20, -9, -12, false) && cyime::homophone::IsOne(-20, -9, -12.5, true) && !cyime::homophone::IsOne(-20, -9, -12, true));
  // 事 behind 这, 那: the models decide, helped more where no 是 is said.
  CHECK(Pull("这是你怎么能忘了他", "这事你怎么能忘了他") == 0.75 && Pull("那是就算了吧", "那事就算了吧") == 0.75);
  CHECK(Pull("那是后来怎么样了", "那事后来怎么样了") == 5 && Pull("这是怎么跟他说", "这事怎么跟他说") == 3);
  CHECK(Pull("你问他这是了吗", "你问他这事了吗") == 1 && Pull("我早知道这是", "我早知道这事") == 1.5 && Pull("我不知道这是", "我不知道这事") == 0);
  CHECK(Pull("都是我的是", "都是我的事") == 0.5 && Pull("还有一件重要的是", "还有一件重要的事") == 0.5);
  CHECK(Pull("你这是急不可耐啊", "你这事急不可耐啊") == -1.25 && Pull("这是有点离谱了", "这事有点离谱了") == -1);
  // 爸 only where 把 cannot stand.
  CHECK(Pull("只要把高兴就好", "只要爸高兴就好") == 5 && Pull("怎么给把养老", "怎么给爸养老") == 2.5 && Pull("你把贵姓", "你爸贵姓") == 2.5);
  CHECK(Pull("然后把也没说什么", "然后爸也没说什么") == 2.5 && Pull("先把把的事搞定", "先把爸的事搞定") == 2.5);
  for (const char* text : {"然后他把", "是他把", "把结婚告诉他", "你把这路线说一遍", "我把爸爸送的表丢了", "把我爸我妈接过来", "先给我把奶喝了", "给把椅子坐", "再给把勺子", "你给把把关吧",
                           "你给把门关上", "玩一把高兴就好", "卖拖把的", "把高兴的事说出来", "把"})
    for (const auto& slip : Find(text)) CHECK(std::string(slip.pair->to) != "爸");
  CHECK(Pull("跟马回家", "跟妈回家") == 1.5 && Pull("马先走", "妈先走") == 0.6 && Pull("累得跟马一样", "累得跟妈一样") == 0.6);
  CHECK(Pull("我去送你吧", "我去送你爸") == -1 && cyime::homophone::WhoseWord("你马") && !cyime::homophone::WhoseWord("老马"));
  // Never 是 before these.
  for (const char* rest : {"没那么简单", "没那么严重啊", "别告诉别人", "谁说了算", "听我的", "听我的吧", "我听说了", "谁负责", "要紧吗", "挺急的", "解决了吗", "你别放心上",
                           "你跟他说了没", "过去很久了", "都过去了", "先别提", "改天再聊"})
    CHECK(Pull((std::string("那是") + rest).c_str(), (std::string("那事") + rest).c_str()) == 5);
  CHECK(Pull("这是我知道", "这事我知道") == 5);
  // These go on, or somebody is doing it.
  for (const char* rest : {"我知道的", "谁负责的", "要紧的事", "听你的建议", "你别墅吗", "你别有用心", "你跟他的事", "你跟他说的", "没那么难", "不急的", "解决办法", "我听说的", "我听说了以后才去的",
                           "过去很久的事了", "都过去了的事", "改天的事", "谁说了算的"})
    CHECK(Pull((std::string("这是") + rest).c_str(), (std::string("这事") + rest).c_str()) < 1);
  CHECK(Pull("那是我不知道啊", "那事我不知道啊") < 1 && Pull("我这是听你的", "我这事听你的") < 1 && Pull("你这是不急啊", "你这事不急啊") < 1);
  for (const char* text : {"这是", "那是", "更重要的是", "没想到的是", "但是重要的是", "价格是很亲民的是", "有的是", "可是不行", "是不是", "吵架了这是",
                           "我就说这是吧", "谁说那是了", "都怪你嘛讨厌", "陪陪我嘛", "都怪他嘛非要去"})
    CHECK(Find(text).empty());
  CHECK(Pull("地址再发我一边", "地址再发我一遍") == 2 && Pull("你再说一边", "你再说一遍") == 2 && Pull("我重新检查一边吧", "我重新检查一遍吧") == 2);
  for (const char* text : {"放在一边", "他站我一边", "你在我这一边", "一边说一边笑", "再看那一边", "边", "一边", "发我一边去", "再往前走一边"}) CHECK(Find(text).empty());
  // Every place is asked about.
  size_t places = 0;
  for (const auto& slip : Find("我们认真的听了然后开心的回家了")) places += std::string(slip.pair->to) == "地";
  CHECK(places == 2);
  const auto slips = Find("他带着眼镜");
  CHECK(slips.size() == 1 && Ahead(slips[0], -2, 0.31) > 0 && Ahead(slips[0], -2, 0.29) < 0);
  // 做｜得很好: the text before is there already.
  const auto first = [](const std::string& before, const std::string& text, const std::string& to) {
    for (const auto& slip : FindFirst(before, text))
      if (slip.at == 0 && slip.pair->to == to) return slip.pull;
    return -1.0;
  };
  CHECK(first("做", "的很好", "得") == 2.25 && first("头发掉", "的厉害", "得") == 2.25 && first("慢慢", "的走过来", "地") == 2);
  CHECK(first("你说", "的对", "得") == 0);          // 你说的对 is as good: no more help than in one sentence
  CHECK(first("弄", "的还真不错", "得") == 1.5 && first("你说", "的没错", "得") == -1);  // no rule knows them
  // Nothing was done there, or a noun or another clause begins: not asked about (independent review, 2027-01-02).
  const char* const plain[][2] = {{"我", "的电话"}, {"昨天买", "的是"}, {"防范措施", "的落实"}, {"睡", "的床太软"}, {"最近忙", "的项目"}, {"门口站", "的都是人"},
                                  {"昨天吵", "的都是小事"}, {"写完", "的先回家"}, {"有空", "的来帮忙"}, {"刚才聊", "的还算数吗"}, {"他说", "的很多话"}, {"便宜", "的太差了"},
                                  {"他笑", "的样子"}};
  for (const auto& one : plain) CHECK(first(one[0], one[1], "得") == -1);
  CHECK(first("昨天买", "的还不错", "得") == 0 && first("气", "的我睡不着", "得") == 1.5 && first("累", "的走不动了", "得") == 2.25);
  for (const auto& one : {"感情", "伤害", "等待", "欢迎", "判断"}) CHECK(first("深深", std::string("的") + one, "地") == -1);
  CHECK(first("我們買", "的很便宜", "得") == first("我们买", "的很便宜", "得") && first("我們買", "的很便宜", "得") == 0);
  CHECK(first("昨天看", "的很好看", "得") == 1);
  CHECK(first("他们家卖", "的很便宜", "得") == 0 && first("我妈做", "的还挺好吃", "得") == 0);
  CHECK(FindFirst("", "的很好").empty() && FindFirst("做", "的").empty() && FindFirst("做", "做的很好").empty());
  if (!failures) std::puts("homophone_slips_test passed");
  return failures != 0;
}
