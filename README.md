# 校园拼车

用 Java 17 编写的原生 Android 课程作业。配有两个演示账号，可在同一台安卓设备上离线体验路线比较、出行计划和拼车报名。最低支持 Android 9。

## 安装和登录

把 Android 手机连到电脑，或启动 Android 模拟器。用下方命令从源码构建并安装。

```powershell
.\gradlew.bat assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

| 界面名称 | 账号 | 演示密码 |
|---|---|---|
| 同学 A | `demo_a` | `campus123` |
| 同学 B | `demo_b` | `campus123` |

登录页的「同学 A」和「同学 B」按钮会填入相应账号和密码。切换账号时先在「我的」中点击「退出登录」。行程和报名保存在当前设备的应用数据库中，重启应用可以继续查看。

## 五分钟演示

1. 使用同学 A 登录。打开「发现地点 → 北京西站 → 比较交通方案」。
2. 看「地铁 + 打车」和「公共交通」两条路线。将人数从 1 人改为 3 人，「地铁 + 打车」从 ¥36.00/人降至 ¥16.00/人，其中地铁仍为 ¥6.00/人。
3. 选中「地铁 + 打车」，保留默认的次日 14:00，点击「保存计划」。在计划详情点击「发起拼车」，填写「丰台校区东门」，招募人数设为 1 人，点击「发布拼车」。
4. 退出并以同学 B 登录。「我的计划」看不到同学 A 的计划。进入「找拼车」，筛选北京西站与次日日期，打开帖子并申请。页面显示「待确认」，仍剩 1 人。
5. 切回同学 A，从「我的 → 我的发布」打开帖子并确认申请。帖子显示「已满」，剩 0 人。再以同学 B 查看「我的申请」，状态为「已确认」。可关闭应用重开核对记录。

路线、耗时和票价是演示数据。应用按北京时间处理出发日期。路线比价中的人数用于分摊费用，发起拼车时填写的是可以再招募的人数。

## 构建与开发

团队协作和提交流程见 [参与开发](CONTRIBUTING.md)。

安装 JDK 17 和 Android SDK Platform 35，使用 Android Studio 打开项目根目录。Gradle Wrapper 固定为 9.6.0，Android Gradle Plugin 为 9.4.0。命令行环境请设置 `JAVA_HOME` 和 `ANDROID_HOME`，并将 SDK 的 `platform-tools` 加入 PATH。首次构建由 Gradle 解析构建及测试依赖。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat connectedDebugAndroidTest
```

- 应用 APK 默认生成在 `app/build/outputs/apk/debug/app-debug.apk`。
- `app/src/main/res/layout` 放置原生 XML 布局。Java 的 `ui` 包负责页面和导航，`domain` 包负责价格、时间与报名规则，`data` 包负责 SQLite 和本机会话。
- Java 单测检查人均计价。Android 设备测试使用独立测试数据库，检查用户归属、报名状态、满员和重启持久化。
- 可在装好 APK 的干净测试模拟器运行 `python scripts/verify_ui.py --serial emulator-5554 --mode smoke`。完整模式使用 `--mode full`，运行前在专用测试模拟器开启飞行模式。脚本会通过页面操作创建演示记录，可选 `--screenshots` 保存截图。

验收结果见 [验收记录](docs/acceptance.md)。
