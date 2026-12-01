# 校园拼车

校园拼车是一个用 Java 17 编写的原生 Android 课程项目，支持 Android 9 及以上版本。应用以丰台校区为统一出发点，在同一台手机上切换两个演示账号，离线完成路线比价、发布拼车和确认报名。计划、帖子和申请保存在本机 SQLite 数据库中。

## 功能

- **发现地点**：内置 5 个演示地点，支持按名称和类别筛选。每个地点可比较至少两条参考路线。
- **比价和保存计划**：查看分段交通方式、预计耗时和人均费用。调整人数时，公交地铁单人票价保持不变，打车段按同车人数重新分摊。
- **发布和查找拼车**：从自己的计划发帖，填写集合点、出发时间和招募人数。其他账号可按目的地和日期查找并申请。
- **管理报名**：申请先进入「待确认」。发起人确认后才扣减名额，招满时自动显示「已满」。在「我的」中可查看个人计划、发布和申请。

路线、耗时和费用均为演示参考。出发日期和时间按北京时间处理。

## 从源码运行

需要 **JDK 17**、**Android SDK Platform 35**、Android SDK Build-Tools 36.0.0 和 Platform-Tools。工程通过 Gradle Wrapper 固定 Gradle 9.6.0，使用 Android Gradle Plugin 9.4.0。

```bash
git clone https://github.com/xiaopeng-he/campus-carpool-android.git
cd campus-carpool-android
```

用 Android Studio 打开克隆后的根目录，选择 JDK 17，等待 Gradle 同步。启动模拟器或连接 Android 手机，然后运行 `app`。

也可以在 Windows PowerShell 中构建和安装。命令行环境需设置 `JAVA_HOME`、`ANDROID_HOME`，并将 SDK 的 `platform-tools` 加入 PATH。

```powershell
.\gradlew.bat assembleDebug
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

macOS 或 Linux 使用 `./gradlew`。首次构建会下载 Gradle 和项目依赖。

## 演示账号与验收流程

| 界面名称 | 账号 | 演示密码 |
|---|---|---|
| 同学 A | `demo_a` | `campus123` |
| 同学 B | `demo_b` | `campus123` |

点击登录页的「同学 A」或「同学 B」可自动填入。点击首页右上角的账号，再选择「切换账号」。也可以在「我的」中退出登录。

1. 用同学 A 登录，打开「发现地点 → 北京西站 → 比较交通方案」。将人数从 1 改为 3，观察「地铁 + 打车」从 ¥36.00/人变为 ¥16.00/人，其中地铁仍为 ¥6.00/人。
2. 保存路线，打开「发起拼车」。保留默认的次日 14:00，填写集合点，招募 1 人并发布。
3. 换同学 B 登录。在「找拼车」筛选北京西站和次日日期，打开帖子并申请。申请显示「待确认」，剩余 1 人。
4. 换回同学 A，在「我的 → 我的发布」中打开帖子并确认申请。帖子显示「已满」，剩余 0 人。
5. 换同学 B 查看「我的申请」，核对「已确认」。退出应用再打开，核对记录是否保存。

## 源码与测试

| 路径 | 内容 |
|---|---|
| `app/src/main/java` | `ui` 负责界面与导航，`domain` 负责计价、时间和业务规则，`data` 负责 SQLite 与本机会话 |
| `app/src/main/res` | Android XML 布局、主题与图标 |
| `app/src/test`、`app/src/androidTest` | Java 计价单测，以及账号归属、报名事务、数据库恢复的设备测试 |
| `scripts/verify_ui.py` | 在专用 Android 模拟器上复现界面流程的 ADB 脚本 |
| `docs/acceptance.md` | Android 9、15 的实测结果和复现命令 |

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat connectedDebugAndroidTest
```

第二条命令需要连接设备或启动模拟器。更多测试细节见 [验收记录](docs/acceptance.md)。

## 团队协作

用 Issue 记录待办和问题，从最新 `main` 开功能分支或 Fork，完成后向 `main` 提 PR。在 PR 中说明改动、测试结果和数据库影响。 [项目 Issues](https://github.com/xiaopeng-he/campus-carpool-android/issues) · [组员协作教程](docs/team-workflow.md) · [贡献指南](CONTRIBUTING.md)
