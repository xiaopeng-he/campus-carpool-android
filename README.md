# 校园拼车

校园拼车是一个用 Java 17 编写的原生 Android 课程项目，支持 Android 9 及以上版本。第二阶段整合版包含「拼车」「路线规划」「地点笔记」「我的」四栏。同一台设备上切换两个演示账号，即可体验本机的拼车申请、地点分享和同行小群。

## 功能

- **地点笔记**：发布图文、搜索和分类筛选、评论、点赞、收藏。从详情点「查看路线」会切到路线规划并带上目的地。
- **路线规划**：出发地默认丰台校区，可更改起终点或一键交换，然后点「查询路线」比较和保存方案。预置路线覆盖丰台校区与五个热门目的地之间的往返。含打车段的方案可按该段起终点筛选拼车。北京西站返校的「打车 + 地铁」方案会筛选北京西站到六里桥地铁站的拼车。
- **发布和查找拼车**：可直接选择出发地、目的地、日期和出发时段发布。其他账号可按路线、日期、重叠时段和所需空位筛选。
- **管理报名**：申请待确认时可撤回，空位保持不变。发起人确认后扣减空位，也可以取消整条拼车。已取消的行程退出搜索，历史报名仍可在「我的」里查看。
- **同行小群**：发布者和已确认同行者可发文字、照片与一次性位置。取消后原成员可以查看历史。

路线、耗时和费用均为演示参考。出发日期和时间按北京时间处理。

## 双模拟器演示

1. 在项目根目录启动后端。Windows 可双击 `scripts/start-shared-demo.cmd`，也可在终端运行 `python scripts/shared_carpool_server.py`。后端只监听电脑的 `127.0.0.1:8765`，数据库保存在 `build/shared-carpool.sqlite3`。
2. 在 Android Studio 的 Build Variants 里选择 `sharedDemo`，在两台 Android 模拟器上都运行「校园拼车双机版」，分别登录同学 A 和同学 B。也可以用 `gradlew.bat assembleSharedDemo` 生成安装包。
3. A 发布后会进入拼车详情。A 返回主页，B 在「同学行程」点击「刷新」，打开同一条帖子并申请。A 停在主页面时会自动弹出申请提醒。A 确认后，B 停在主页时可查看「拼车动态」，也可以在拼车详情点击「刷新」查看结果。
4. 双机版同步拼车帖子、申请、撤回、确认、取消和座位。地点笔记、个人设置和保存的路线使用每台模拟器的本机数据。A 确认 B 后，双方在拼车详情点「进入同行小群」。群内约每两秒同步文字、照片和一次性位置。取消后只能查看历史。照片和坐标保存在电脑的演示数据库，请使用演示素材。

两台模拟器都通过 `10.0.2.2:8765` 访问电脑上的后端。电脑浏览器可以打开 `http://127.0.0.1:8765/health` 检查服务是否正在运行。演示后关闭后端窗口即可。

## 从源码运行

Gradle 使用 **JDK 25**，Java 源码兼容级别为 **Java 17**。需要 **Android SDK Platform 35**、Android SDK Build-Tools 36.0.0 和 Platform-Tools。工程通过 Gradle Wrapper 固定 Gradle 9.6.0，使用 Android Gradle Plugin 9.4.0。

```bash
git clone https://github.com/xiaopeng-he/campus-carpool-android.git
cd campus-carpool-android
```

用 Android Studio 打开克隆或解压后的根目录，使用内置 JDK 25 或已安装的 JDK 25 进行 Gradle 同步。Windows 上请把项目放在全英文路径下。启动模拟器或连接 Android 手机，然后运行 `app`。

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

1. 用同学 A 登录，在「地点笔记」发布一条关联北京园博园的图文笔记。切换到 B，打开笔记并评论、收藏。点「查看路线」，核对第二栏的目的地自动填为北京园博园。点直达打车方案的「去拼车」，核对大厅筛选为丰台校区到北京园博园。
2. 切回同学 A，在「拼车」点「发布拼车」。选丰台校区到北京园博园、次日 14:00–15:00，填写集合点、同行人数和占座数。占 3 座时剩余 1 个招募名额。
3. 换同学 B 登录，打开「筛选」。选同一方向和日期，时段填 14:30–15:30，检查结果中的共同出发时间为 14:30–15:00。打开帖子并申请。
4. 换回同学 A，首页弹出「拼车申请提醒」。点「查看申请」打开对应帖子，确认申请。如果多条拼车都有待确认的申请，会打开「我的发布」，每条拼车卡片显示其待确认数量。切回 B，从「我的申请」打开对应拼车，进入小群，发一条文字和照片。可在设备授予定位权限后确认发送一次性位置。
5. 用两条新帖子分别验证撤回和取消。B 撤回待确认的申请后，A 看到「已撤回」，剩余空位保持不变。A 取消另一条拼车后，B 在大厅搜不到该车，但能在历史申请里看到「已取消」。重启后再次核对状态。

## 源码与测试

| 路径 | 内容 |
|---|---|
| `app/src/main/java` | `ui` 负责界面与导航，`domain` 负责计价、时间和业务规则，`data` 负责 SQLite 与本机会话 |
| `app/src/main/res` | Android XML 布局、主题与图标 |
| `app/src/test`、`app/src/androidTest` | Java 计价单测，以及账号归属、报名事务、数据库恢复的设备测试 |
| `scripts/verify_ui.py` | 验证登录、直接发布、时间段筛选、申请和确认 |
| `scripts/verify_management.py` | 验证取消拼车、撤回申请以及重启后的历史状态 |
| `docs/acceptance.md` | Android 9、15 的实测结果和复现命令 |

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat connectedDebugAndroidTest
```

第二条命令需要连接设备或启动模拟器。更多测试细节见 [验收记录](docs/acceptance.md)。

运行界面脚本前，在专用模拟器上安装 Debug APK，并让 `adb` 和 Python 3 可从命令行运行。将下方的序列号替换为 `adb devices` 显示的测试模拟器序列号。`full` 模式需要在该模拟器开启飞行模式，会验证离线拼车流程。两份脚本都会创建测试记录。

```powershell
python scripts/verify_ui.py --serial emulator-5554 --mode full
python scripts/verify_management.py --serial emulator-5554
```

## 团队协作

用 Issue 记录待办和问题，从最新 `main` 开功能分支或 Fork，完成后向 `main` 提 PR。在 PR 中说明改动、测试结果和数据库影响。 [项目 Issues](https://github.com/xiaopeng-he/campus-carpool-android/issues) · [组员协作教程](docs/team-workflow.md) · [贡献指南](CONTRIBUTING.md)
