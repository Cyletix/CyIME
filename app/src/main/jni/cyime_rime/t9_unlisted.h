// Sentences that read all the keys and are not in the menu, for the word choice after a pause (candidate_policy.cc,
// ChooseWord): it weighs them with the words of the menu. One that wins is listed when the menu is made again, the rest
// never are, so the candidate bar does not fill with sentences. Two or three characters: what people type of a sentence
// at a time. 2026-12-24, implemented in t9_joint_decoder.cc.
//   Nine keys list one sentence of short input and two of longer (t9/more_sentences_min_keys, t9/display_sentences):
//     餐馆吗 behind 参观吗, 例子吗 behind 记忆吗 were made and could be seen by nobody.
//   Letters make no sentence at all where a dictionary word reads the keys: 14 keys had 辅助式 福州市 for 地址是 and
//     评分数 for 评分是. After a pause they are made for the word choice (T9PieceSentences).
#ifndef CYIME_T9_UNLISTED_H_
#define CYIME_T9_UNLISTED_H_

#include <functional>
#include <map>
#include <memory>
#include <rime/common.h>

namespace rime {

class Sentence;

struct T9Unlisted {
  string input, before;  // the keys not picked yet, and the text before them as the models read it (cyime::TextRead)
  vector<an<Sentence>> sentences;  // best first
  // Nine keys: the user's choices on these keys of the lines put together from several words, listed or not (餐馆吗 picked
  // before: the decoder knows it, the words of the line do not).
  std::map<string, double> choices;
  // Gives one that is listed after all its pinyin and its keys, as Rime gives those it lists (ScriptTranslation::Peek):
  // the letters slid out on nine keys are matched against the pinyin.
  std::function<void(const an<Sentence>&)> describe = [](const an<Sentence>&) {};
};
std::shared_ptr<const T9Unlisted> T9UnlistedSentences();

// The sentences over all the keys not picked yet that the pause weighed by both models, for ListBeginnings
// (sentence_beginnings.h): in any order, with what they were weighed at.
struct T9Weighed {
  string input, before;  // as in T9Unlisted
  vector<std::pair<an<Sentence>, double>> sentences;
  double weight = 0;  // what the sentence model counts for in that
  // By the text of each that has a word read as people misread it (data/cyime_misread.tsv: 暂停 zhan ting), the best one with
  // the same pinyin and the same characters everywhere else that has the word read right: 它有三层展厅 for 它有三层暂停. Which of the two was meant the
  // models cannot tell (暂时回去 is as far ahead of 战士回去), and a margin wide enough for the ones typed right costs
  // ten times as many typed with the misreading, so where the misread one leads the other stands right behind it, unless
  // it is far behind or the user picked the word read so before
  // (PolicyTranslation::PutReadRightNext, 2026-12-27).
  struct ReadRight {
    an<Sentence> sentence;
    double behind;  // the misread one, in what the sentence model gives (ln units, before its weight)
    // Each word read right there is a common one of the dictionary (展厅), not pieces put together (却长 for 怯场) and not a
    // rare word or a misspelling of the one misread (捉急 for 着急, 一摸一样).
    bool words;
  };
  std::map<string, ReadRight> read_right;
  std::function<void(const an<Sentence>&)> describe = [](const an<Sentence>&) {};
};
std::shared_ptr<const T9Weighed> T9WeighedSentences();
void T9ForgetWeighed();  // until the next pause

// Drop them: their sentences point at the translator that made them (the syllabifier of a correction reads its
// dictionary), and that one goes when the engine or its schema does (CandidatePolicy's destructor, 2026-12-24 review).
void T9ForgetUnlisted();

// From now on the sentence `text` of these keys after this text is listed too; an empty text: none is.
void T9ListSentence(const string& input, const string& before, const string& text);

// While one lives, letters make the sentences too (the menu made again right before the word choice).
class T9PiecesWanted {
 public:
  T9PiecesWanted();
  ~T9PiecesWanted();
  T9PiecesWanted(const T9PiecesWanted&) = delete;
};

}  // namespace rime

#endif  // CYIME_T9_UNLISTED_H_
