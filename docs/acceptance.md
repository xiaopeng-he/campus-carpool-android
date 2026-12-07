# 校园拼车 Android 版验收记录

## 1.5 课程版验收

2026 年 12 月 7 日验证 1.5（版本号 6）。Android API 37 模拟器上的双账号流程覆盖直接发布、出发时段取交集、待确认、确认后满员及重启后查看结果。Java 单测通过 11 项，设备测试通过 16 项。

新版界面脚本和运行命令见 [README](../README.md#源码与测试)。

## 1.1 回归验收

2026 年 12 月 1 日验证 1.1（版本号 2）。首页右上角的账号按钮可打开切换确认框，原来的个人页退出入口仍可使用。日期、时间选择器以简体中文显示。

| 场景 | 实测结果 |
|---|---|
| 覆盖安装 | Android 15 上用 1.1 覆盖安装 1.0，升级前保存的私人计划仍可读取。 |
| Android 15 | 飞行模式下通过完整双账号流程。快速切换账号后可以发布、筛选、申请和确认。名额从 1 减至 0，重启后 A、B 的记录仍可查到。 |
| Android 9 | 通过安装、切换账号对话框、中文日期和时间选择及路线比价检查。 |
| 构建和测试 | Java 单测、Lint、APK 构建完成，Lint 为 0 错误、3 条既有警告。Android 9 和 15 的 SQLite 设备测试各通过 3 项。 |

本地演示包为 `delivery/campus-carpool-v1.1-demo.apk`，SHA-256 为 `cad710e8c03b10b29bebc984275b22586e7b0c4de2ae7619e97c0b6277e5e769`。签名验证通过，最终源码重新构建出的 APK 内容与已测试包一致。

## 1.0 初版验收

验收日期为 2026 年 11 月 30 日。应用包名为 `com.hexp.campuscarpool`。验收使用同一份签名 APK 安装在 Android 15（API 35）和 Android 9（API 28）模拟器。

## 实测结果

| 项目 | 实测结果 |
|---|---|
| 构建和签名 | Gradle 的 `testDebugUnitTest`、`lintDebug`、`assembleDebug`、`assembleDebugAndroidTest` 完成。Lint 为 0 错误、3 条警告。两条涉及固定的编译和目标 API 35，一条建议增加 Android 11 及以下备份规则。应用已关闭常规备份。APK 通过 `apksigner verify --verbose`，确认使用 v2 签名。 |
| Java 测试 | 3 项通过，覆盖公交地铁固定单人票价、打车分摊、逐段四舍五入及人数范围。 |
| SQLite 设备测试 | Android 15 和 Android 9 各通过 3 项。覆盖计划归属、筛选、同一计划重复发布、自己报名、重复报名、越权确认、重复确认、最后一个名额和其他申请的处理、过期帖子和数据库重开。 |
| Android 15 界面 | 飞行模式开启且 Wi-Fi 关闭。实测两套账号切换、错误登录提示、两条路线对比、按目的地和日期查找、发布、报名和确认。同学 A 保存的计划在同学 B 的个人页不可见。B 申请后显示「待确认」，剩 1 人。A 确认后显示「已满」，剩 0 人。B 查到「已确认」。强制结束应用后重新启动，两套账号的记录和名额仍可查到。 |
| Android 9 界面 | APK 安装、启动和登录通过。打开北京西站路线，1 人时报价 ¥36.00/人，3 人时为 ¥16.00/人，公共交通票价仍为 ¥6.00/人。在 360 × 640 dp 的小屏布局另测改时、软键盘输入、保存计划和发起拼车。计划保存为 15:00，发布时改为 16:00，帖子显示实际出发时间。 |
| 设备范围 | 使用本机 Android 模拟器，涵盖最低支持版本和目标版本。 |

APK 的 SHA-256 为 `1e514ae3d64c686e2053a2b2af7ca8cc4d901d28ac62804965062ef8321243ca`。

## 复现入口

下方签名命令中的 `delivery/campus-carpool-demo.apk` 是验收使用的本地交付包。克隆后自行构建的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest
.\gradlew.bat connectedDebugAndroidTest
apksigner verify --verbose .\delivery\campus-carpool-demo.apk
```

在独立测试模拟器上安装交付 APK，进入飞行模式后运行以下命令。把设备编号换成 `adb devices` 显示的实际编号。

```powershell
python scripts/verify_ui.py --serial emulator-5580 --mode full --screenshots delivery/screenshots
python scripts/verify_ui.py --serial emulator-5582 --mode smoke --screenshots delivery/android9
```

关键页面截图随交付保存于 `delivery/screenshots`，包括登录、路线对比、待确认和确认后满员状态。Java 测试报告和 Lint 报告由 Gradle 生成于 `app/build/reports`。
