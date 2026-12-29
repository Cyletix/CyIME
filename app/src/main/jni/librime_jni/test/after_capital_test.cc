// 前面有个刚上屏的大写字母时，接着打的是哪个词剩下的部分（after_capital.h）。No librime: g++ -std=c++17 -I.. after_capital_test.cc && ./a.out
#include "../after_capital.h"
#include <cstdio>

using namespace cyime::after_capital;

static int failures = 0;
static void Check(bool ok, const char* what) {
  if (!ok) { ++failures; std::printf("FAIL %s\n", what); }
}

int main() {
  Check(Before("\x1e" "A") == 'A' && Before("\x1e我用A") == 'A' && Before("\x1eHello, A") == 'A', "a capital by itself");
  Check(Before("A") == 'A', "nothing else in the text");
  Check(!Before("") && !Before("\x1e") && !Before("\x1e我用") && !Before("\x1e" "a") && !Before("\x1e" "A "), "no capital right there");
  Check(!Before("\x1ePPT") && !Before("\x1eiP") && !Before("\x1e" "5G") && !Before("\x1e-B") && !Before("\x1e@A") && !Before("\x1e/U"), "part of a longer run");
  Check(Letters("pple") && Letters("ayPal") && !Letters("") && !Letters("pp'le") && !Letters("96"), "letters only");
  Check(Rest('A', "pple", "apple") == "pple" && Rest('A', "pple", "Apple") == "pple", "either way the list writes it");
  Check(Rest('P', "aypal", "PayPal") == "ayPal" && Rest('P', "ayPal", "PayPal") == "ayPal", "capitals inside");
  Check(Rest('A', "pPLE", "apple") == "pPLE", "capitals typed on purpose stay");
  Check(Rest('I', "phone", "iPhone") == "phone", "a name that begins small does not become IPhone's Phone");
  Check(Rest('U', "sa", "USA") == "SA", "an acronym");
  Check(Rest('A', "ppl", "apple").empty() && Rest('B', "pple", "apple").empty() && Rest('A', "pplf", "apple").empty() &&
        Rest('A', "", "").empty(), "another word");
  std::printf(failures ? "%d failed\n" : "ok\n", failures);
  return failures ? 1 : 0;
}
