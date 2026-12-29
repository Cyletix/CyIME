"""熟人之间天天说的词（发货、签收、转账、挂号、钥匙……）写在一句话里的固定检查：九键、14 键、26 键，真引擎，约两分钟（2026-12-29）。

词表在 app/src/main/jni/librime-t9/src/everyday_words.h：词组模型、整句模型都是公开评论训的，这些词在里面太少见，整句里输给同键的
发过、收获、牵手。看两件事：
  打得出      写着这些词的句子停一下首选就是它
  不碍事      写着和它们同键的常用词（收获很大、打过电话、洗完澡、是的没错）的句子不变

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/everyday_check.py 工作目录
加了新词、改了份量（kOftenSaid 几档、kEverydayToModel）以后跑一下。退出码 0 = 不碍事的一句没变，打得出的九成以上。
只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

WANTED = """zuotianxiadanjintianjiudaohuole 昨天下单今天就到货了
congxiadandaoshouhuozhiyongleyitian 从下单到收货只用了一天
yijingfahuole 已经发货了
zhegenengbunenghuanhuo 这个能不能换货
daohuoyihougenwoshuoyisheng 到货以后跟我说一声
wozuotiangangqianshou 我昨天刚签收
zhouyidaohuo 周一到货
kefushuosantianzhineifahuo 客服说三天之内发货
nidefujiandabukai 你的附件打不开
xiageyuelizhi 下个月离职
kuaididanhaofawokankan 快递单号发我看看
daozhangeiwodadianhua 到站给我打电话
yaoshifangzaichoutili 钥匙放在抽屉里
zhuanzhanggeiniba 转账给你吧
shuidianfeijiaolema 水电费交了吗
zhoubianyoushenmecanguan 周边有什么餐馆"""
KEPT = """zhejinianshouhuohenda 这几年收获很大
daguodianhuale 打过电话了
tazaifaguoshangxue 他在法国上学
woxiwanzaole 我洗完澡了
shidemeicuo 是的没错
bukenengdeshi 不可能的事
womencanguanlebowuguan 我们参观了博物馆
nashijingdiandianying 那是经典电影
daodongtianjiuganmao 到冬天就感冒
gongsiyaoshougouyijiagongchang 公司要收购一家工厂
zhegebeizihenhaokan 这个杯子很好看
fangzizhendehenda 房子真的很大
woheniyiqiqu 我和你一起去
tamendoujiaowoge 他们都叫我哥
zhebenshuxiedezhenhao 这本书写得真好
dajiazhangdale 大家长大了
wanfanzuohaole 晚饭做好了
wogangtijiaole 我刚提交了
houcheyizhianlaba 后车一直按喇叭
womenyijingruzhule 我们已经入住了
tourutaidale 投入太大了
womenwancanchishenme 我们晚餐吃什么
tajiejipaole 他借机跑了
mashangfachele 马上发车了"""


def rows(text: str) -> list[tuple[str, str]]:
    return [tuple(line.split()) for line in text.splitlines()]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, wanted, kept = Path(sys.argv[1]).resolve(), rows(WANTED), rows(KEPT)
    right = {True: 0, False: 0}
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            script = ["C\t"] + [f"M\t1\t{keys(code)}\t{text}" for code, text in wanted + kept]
            out = [r for r in probe.run(work, run_dir, schema, "\n".join(script) + "\n") if r[0] == "M"]
            for number, (_, _, _, text, _, first) in enumerate(out):
                ok = first.split(" | ")[0] == text
                right[number < len(wanted)] += ok
                if not ok:
                    print(f"{name} {'应是' if number < len(wanted) else '不该变，应是'}「{text}」：{first}")
    print(f"打得出 {right[True]} / {len(LAYOUTS) * len(wanted)}，不碍事 {right[False]} / {len(LAYOUTS) * len(kept)}")
    return int(right[False] < len(LAYOUTS) * len(kept) or right[True] < 0.9 * len(LAYOUTS) * len(wanted))


if __name__ == "__main__":
    raise SystemExit(main())
