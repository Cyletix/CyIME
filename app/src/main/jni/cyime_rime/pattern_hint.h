#pragma once

#include <cstring>
#include <string>

namespace cyime {

// What a spelling must contain for a regular expression to match it, read off the expression once.
// Deploying runs every rule of speller/algebra on every spelling (74 rules on a few hundred thousand spellings of the
// English dictionary, 2867 on the nine-key ones) and most of them cannot match: derive/\+/plus/ needs a '+',
// fuzz/^bang$/~3264/ is about one spelling. Never says no to a spelling the expression matches: whatever is not
// understood here (alternatives, inline flags, unusual escapes) leaves the hint empty.
class PatternHint {
 public:
  PatternHint() = default;
  explicit PatternHint(const std::string& pattern) { Read(pattern); }

  // The expression cannot match `text`.
  bool RulesOut(const std::string& text) const {
    for (char c : needed_) {
      if (!std::memchr(text.data(), c, text.size()))
        return true;
    }
    return false;
  }
  // The expression is ^literal$: it matches `literal` alone (in a text without line breaks, see HasLineBreak).
  bool is_literal() const { return is_literal_; }
  const std::string& literal() const { return literal_; }
  const std::string& needed() const { return needed_; }
  // ^ and $ match beside these too.
  static bool HasLineBreak(const std::string& text) { return text.find_first_of("\n\r\f") != std::string::npos; }

 private:
  // The end of the group or the set of characters that starts at `at`, or npos.
  static size_t SetEnd(const std::string& p, size_t at) {
    size_t i = at + 1;
    if (i < p.size() && p[i] == '^')
      ++i;
    if (i < p.size() && p[i] == ']')
      ++i;
    for (; i < p.size(); ++i) {
      if (p[i] == '\\') {
        ++i;
      } else if (p[i] == '[' && i + 1 < p.size() && std::strchr(":.=", p[i + 1])) {
        const size_t close = p.find(std::string(1, p[i + 1]) + "]", i + 2);
        if (close == std::string::npos)
          return close;
        i = close + 1;
      } else if (p[i] == ']') {
        return i + 1;
      }
    }
    return std::string::npos;
  }
  static size_t GroupEnd(const std::string& p, size_t at) {
    int depth = 0;
    for (size_t i = at; i < p.size();) {
      if (p[i] == '\\') {
        i += 2;
      } else if (p[i] == '[') {
        i = SetEnd(p, i);
        if (i == std::string::npos)
          return i;
      } else {
        if (p[i] == '(')
          ++depth;
        else if (p[i] == ')' && --depth == 0)
          return i + 1;
        ++i;
      }
    }
    return std::string::npos;
  }

  void Read(const std::string& p) {
    std::string needed, literal;
    bool only_literals = p.size() > 2 && p.front() == '^';
    bool closed = false;
    if (p.find("(?") != std::string::npos) {
      // Look-around and unnamed groups only; (?i) and the like change what the rest means.
      for (size_t at = p.find("(?"); at != std::string::npos; at = p.find("(?", at + 1)) {
        if (at + 2 >= p.size() || !std::strchr("=!:<", p[at + 2]))
          return;
      }
    }
    // Verbs, and escapes that change how what follows is read, a set or a group included: [\c]b], (\Q)a(\E).
    for (const char* unusual : {"(*", "\\c", "\\Q", "\\E"}) {
      if (p.find(unusual) != std::string::npos)
        return;
    }
    for (size_t i = 0; i < p.size();) {
      if (closed)
        only_literals = false;
      const char c = p[i];
      bool is_text = false;
      char text = 0;
      if (c == '|' || c == '\0' || c == '\n' || std::strchr("*+?{)", c)) {
        return;
      } else if (c == '^') {
        only_literals = only_literals && i == 0;
        ++i;
        continue;
      } else if (c == '$') {
        closed = true;
        ++i;
        continue;
      } else if (c == '(') {
        i = GroupEnd(p, i);
        only_literals = false;
      } else if (c == '[') {
        i = SetEnd(p, i);
        only_literals = false;
      } else if (c == '\\') {
        if (i + 1 >= p.size())
          return;
        const char next = p[i + 1];
        if (std::strchr(".*+?()[]{}^$|\\/-", next)) {
          is_text = true;
          text = next;
        } else if (std::strchr("dDwWsSbB123456789", next)) {
          only_literals = false;
        } else {
          return;
        }
        i += 2;
      } else {
        is_text = c != '.';
        text = c;
        only_literals = only_literals && is_text;
        ++i;
      }
      if (i == std::string::npos)
        return;
      // How often it is repeated.
      bool at_least_once = true;
      if (i < p.size() && std::strchr("*+?{", p[i])) {
        only_literals = false;
        at_least_once = p[i] == '+';
        if (p[i] == '{') {
          i = p.find_first_not_of("0123456789,", i + 1);
          if (i == std::string::npos || p[i] != '}')
            return;
        }
        ++i;
        if (i < p.size() && (p[i] == '?' || p[i] == '+'))
          ++i;
      }
      if (is_text) {
        literal += text;
        if (at_least_once && needed.find(text) == std::string::npos)
          needed += text;
      }
    }
    needed_.swap(needed);
    is_literal_ = only_literals && closed;
    if (is_literal_)
      literal_.swap(literal);
  }

  std::string needed_;
  std::string literal_;
  bool is_literal_ = false;
};

}  // namespace cyime
