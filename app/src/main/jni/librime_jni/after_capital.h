// A capital typed with one tap of Shift goes straight into the text when nothing is being spelled (1.16.14), so of Apple,
// Lisa, PayPal the letters after the capital are all that is spelled: pple gave 破了, isa 死啊, and the word was on no page
// (2026-12-29, #1340). The capital stands right before the cursor, so the word can still be told: what is offered is the
// rest of it, pple, which makes Apple of the text. Likewise 歌 after K, 恤 after T.
//
// No librime here; the look-ups are in mixed_input.cc (MixedOrder).
#ifndef CYIME_AFTER_CAPITAL_H_
#define CYIME_AFTER_CAPITAL_H_

#include <algorithm>
#include <string>
#include <string_view>

namespace cyime::after_capital {

inline bool Capital(char c) { return c >= 'A' && c <= 'Z'; }
inline bool Letter(char c) { return Capital(c) || (c >= 'a' && c <= 'z'); }
inline char Small(char c) { return Capital(c) ? static_cast<char>(c - 'A' + 'a') : c; }

// The capital a word may have begun with: the last thing in the text before the cursor, and no part of a longer run of
// letters or digits (GDP, 5G). 0: none. `before` is TextBefore's ("\x1e" + text).
inline char Before(std::string_view before) {
  if (before.empty() || !Capital(before.back())) return 0;
  if (before.size() > 1) {
    const char c = before[before.size() - 2];
    if (Letter(c) || (c >= '0' && c <= '9') || c == '\'' || c == '-' || c == '_' || c == '.' || c == '@' || c == '/') return 0;
  }
  return before.back();
}

inline bool Letters(std::string_view keys) { return !keys.empty() && std::all_of(keys.begin(), keys.end(), Letter); }

// What `keys` stand for when capital + keys spell `word` (a word of the English list); empty when they do not.
// The list's own capitals are taken (ayPal for paypal's aypal), except of a name that begins small (iPhone is not I + Phone).
inline std::string Rest(char capital, std::string_view keys, std::string_view word) {
  if (word.size() != keys.size() + 1 || Small(word[0]) != Small(capital)) return {};
  for (size_t i = 0; i < keys.size(); ++i)
    if (Small(word[i + 1]) != Small(keys[i])) return {};
  const auto rest = word.substr(1);
  // Capitals typed on purpose stay as typed.
  if (std::any_of(keys.begin(), keys.end(), Capital) || (!Capital(word[0]) && std::any_of(rest.begin(), rest.end(), Capital)))
    return std::string(keys);
  // An acronym (USA, NBA) is not what a capital and small letters were typed for, unless the list has nothing else.
  return std::string(rest);
}

}  // namespace cyime::after_capital

#endif  // CYIME_AFTER_CAPITAL_H_
