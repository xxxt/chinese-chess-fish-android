# 象棋鱼墨水屏

基于开源项目 [象棋鱼（chinese-chess-fish-android）](https://github.com/zfdang/chinese-chess-fish-android) 的黑白墨水屏优化分支。

功能与上游一致：Pikafish 人机对弈、局面分析、XQF 打谱、FEN 导入导出。本仓库只改界面与刷新策略，**不做各厂商局部刷新 SDK 适配**。

应用包名：`com.zfdang.chess.eink`（可与原版象棋鱼并存安装）。

## 墨水屏改动

- **按需重绘**：棋盘不再每 100ms 全刷；仅在走子、选子、提示等状态变化时 `requestRender()`。
- **矢量黑白棋盘**：白底黑线，去掉木纹位图，减少灰阶抖动。
- **红黑线型区分**：红方单圈空心棋子，黑方双圈；着法箭头实心黑线，候选着法虚线 + 数字。
- **纯黑白主题**：去掉纸色/红色强调，按钮描边加粗，触控热区加大到 56dp。
- **局势曲线**：单色黑线，无红色填充。

## 从源码构建

当前构建配置与上游相同：

- JDK 17
- Android SDK 36（compileSdk / targetSdk 36，minSdk 26）
- Android NDK `27.0.12077973`，通过 ndk-build 编译
- 使用仓库内的 Gradle Wrapper

配置 `ANDROID_HOME` 或在 `local.properties` 中设置 `sdk.dir`，然后执行：

```sh
./gradlew assembleArmv8-Debug
./gradlew assembleArmv8-dotprod-Debug
./gradlew testArmv8-DebugUnitTest lintArmv8-Debug
```

APK 位于 `app/build/outputs/apk/`。

推荐先装 **armv8-dotprod**；无法运行再换 **armv8** 通用版。适用于 Android 8.0+ ARM64 墨水屏设备（文石 / 海信 / 大我等系统自带刷新即可）。

## 上游致谢

引擎、棋谱与对局逻辑来自 [zfdang/chinese-chess-fish-android](https://github.com/zfdang/chinese-chess-fish-android)（MIT）。本分支仅在其之上做墨水屏显示优化。

## 使用帮助

对弈、打谱与引擎设置说明可参考上游帮助页：https://fish.zfdang.com/help.html
