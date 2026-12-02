#!/usr/bin/env python3
"""核对 AndroidManifest.xml 是否注册了代码里要启动的每一个 Activity。

为什么需要这个脚本：
    0.1.14~0.1.17 连着加了 5 个游戏（记忆翻牌/华容道/数独/推箱子/连连看），
    CI 全绿、212 条测试全过 —— **但真机一打开就闪退**。
    原因：这 5 个 Activity 都没写进 AndroidManifest.xml，
    `startActivity` 直接抛 ActivityNotFoundException。

    单元测试只跑规则层（纯 Kotlin，不碰 Android），清单文件在测试里根本不存在，
    所以这类错误永远测不出来。静态核对也只查 Kotlin 语法和符号。

    这是"CI 绿 = 没问题"这个假设最危险的破口：
    一个没人执行的检查，和一个不存在的检查一样糟。

这个脚本查什么：
    1. `Games.kt` 里每个 `startActivity(...XxxActivity::class.java)` 的实现类
    2. 代码树里所有 `class Xxx : AppCompatActivity()` / `ThemedActivity()` 的类
       （`open class` / `abstract class` 是中间层基类，不需要注册，跳过）
    3. 两者都必须能在 AndroidManifest.xml 里找到对应 `<activity android:name=...>`
    4. 每个 `<activity>` 引用的 `@string/xxx` 必须在 strings.xml 里存在
       （少一个就是编译期报错，但早点发现总比等 CI 好）

用法：
    python3 tools/check_manifest.py            # 检查，有问题退出码 1
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN = os.path.join(ROOT, "app/src/main")
JAVA = os.path.join(MAIN, "java/com/qr2017/game")
MANIFEST = os.path.join(MAIN, "AndroidManifest.xml")
STRINGS = os.path.join(MAIN, "res/values/strings.xml")

PKG = "com.qr2017.game"


def rel_class_path(path):
    """把文件路径转成清单里用的相对类名，例如 .link.LinkActivity"""
    rel = os.path.relpath(path, JAVA)[:-3]  # 去掉 .kt
    parts = rel.split(os.sep)
    return "." + ".".join(parts)


def main():
    problems = []

    manifest = open(MANIFEST, encoding="utf-8").read()
    declared = set(re.findall(r'android:name\s*=\s*"\.([\w.]+)"', manifest))
    # 全限定名的写法也认一下
    for full in re.findall(r'android:name\s*=\s*"([\w.]+)"', manifest):
        if full.startswith(PKG + "."):
            declared.add(full[len(PKG) + 1:])

    # ---- 1. 所有 Activity 子类 ----
    activities = []
    for dirpath, _, files in os.walk(JAVA):
        for f in files:
            if not f.endswith(".kt"):
                continue
            p = os.path.join(dirpath, f)
            src = open(p, encoding="utf-8").read()
            # 基类不需要注册进清单：它是给人继承的，不会被 startActivity 调到。
            # 这个应用的颜色主题靠 ThemedActivity 统一注入，17 个页面全继承它，
            # 不排掉的话每加一个页面就会误报"基类未注册"。
            if re.search(r"\b(open|abstract)\s+class\s+\w+", src):
                continue
            if re.search(
                r"class\s+\w+\s*:\s*(AppCompatActivity|ComponentActivity|ThemedActivity)\b",
                src,
            ):
                activities.append(rel_class_path(p))

    # ---- 2. 每个都必须注册 ----
    for a in sorted(activities):
        name = a.lstrip(".")
        if name not in declared:
            problems.append(
                f"Activity 未注册：{a}\n"
                f"    → 在 AndroidManifest.xml 加 <activity android:name=\"{a}\" "
                f"android:exported=\"false\" />\n"
                f"    → 不注册的话 startActivity 会抛 ActivityNotFoundException，真机直接闪退"
            )

    # ---- 3. 清单里引用的 string 必须存在 ----
    strings = open(STRINGS, encoding="utf-8").read()
    have = set(re.findall(r'<string name="([\w]+)"', strings))
    for ref in sorted(set(re.findall(r'"@string/(\w+)"', manifest))):
        if ref not in have:
            problems.append(f"清单引用了不存在的字符串：@string/{ref}（strings.xml 里没有）")

    # ---- 4. Games.kt 里注册的游戏必须真有对应 Activity 类 ----
    games_kt = os.path.join(JAVA, "Games.kt")
    gsrc = open(games_kt, encoding="utf-8").read()
    launched = set(re.findall(r"startActivity\(Intent\(host,\s*([\w.]+)::class\.java\)\)", gsrc))
    for full in sorted(launched):
        cls = full.split(".")[-1]
        hit = [a for a in activities if a.endswith("." + cls)]
        if not hit:
            problems.append(f"Games.kt 要启动 {cls}，但代码树里找不到这个 Activity 类")

    print(f"清单已注册 {len(declared)} 个 activity，代码里 {len(activities)} 个 Activity 类，"
          f"Games.kt 启动 {len(launched)} 个")
    if problems:
        print(f"\n❌ 发现 {len(problems)} 个问题：")
        for p in problems:
            print(f"  - {p}")
        return 1
    print("✅ 清单核对通过：每个 Activity 都注册了，引用的字符串都在")
    return 0


if __name__ == "__main__":
    sys.exit(main())
