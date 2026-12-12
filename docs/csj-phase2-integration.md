# 拼车联动与同行小群（柴 sj）

基于公共分支 `feat/phase2-foundation` 的 `c7a19eb`。公共接口见 [第二阶段交接](phase2-foundation.md)。沿用组长的四栏导航、SQLite 7、消息表和权限判断；无需注册额外接口或创建另一套群库。演示范围是一台设备切换 A、B，不支持跨设备同步。

## 接入方式

- 路线页的「去拼车」调用 `PhaseTwoNavigation.rideSearch(this, "fengtai", "garden")`，传地点编号而不是名称。拼车页收到有效起终点后清除旧日期、时段和座位筛选，立即搜索。没有其他同学的匹配行程时，「发布这段拼车」调用 `PhaseTwoNavigation.publish`；只预填起终点，其他值由发布人选择。
- 拼车详情通过 `CommunityService.isRideGroupMember` 控制入口，用 `PhaseTwoNavigation.group(this, ride.id())` 打开群页。只传拼车 ID，账号来自应用会话。页面通过 `BaseActivity.query` 调用 `service.community()`，不直接读写表。
- `getRideGroup` 和 `listGroupMessages` 返回成员、行程和按时间及 ID 升序的消息。文字、照片和位置分别调用 `sendGroupText`、`sendGroupPhoto`、`sendGroupLocation`。取消后隐藏输入区，服务在写入时再次检查权限及状态；即使取消前已打开页面，也不能继续写入。
- 文字 1–200 字；照片和位置的说明可留空，最多 200 字。一次可选一张照片或拍照，先预览、可移除。应用只向相机授权临时文件。预览图在缓存目录经过解码、缩放和重新编码；发送时由公共服务另存正式副本。查看缩略图和大图均通过 `getGroupPhotoFile(rideId, messageId)`，不直接使用消息中保存的路径。
- 点击「发当前位置」才申请前台定位，单次获取坐标后先预览，明确确认才发送。授权被拒或定位失败可继续发文字；退出页面停止定位。没有后台追踪。

## 验收路径

1. 从园博园笔记点「查看路线」→ 直达打车「去拼车」。检查筛选为丰台校区 → 北京园博园。无匹配点「发布这段拼车」，只带入两地。有匹配时检查不混入其他目的地。
2. A 发布，B 申请。B 待确认或撤回时无入口，直接打开群页也不能读写。A 确认后，B 从「我的申请」进详情，发送文字、相册或拍照图片和一次性位置。确认前或点「暂不发送」时不保存位置。
3. 重启后切到 A，从「我的发布」进入详情，核对三种消息、点开图片并回复。A 取消拼车，B 从「我的申请」进入原群，检查「已取消」、原消息保留、无发送入口。

## 复测

先执行 `gradlew.bat testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest`。在专用测试模拟器上运行 `gradlew.bat connectedDebugAndroidTest`。CSJ 界面测试用独立库名，使用正式 CarpoolStore、CommunityService 和 SQLite 迁移；测试替身只负责向相机和选图回调提供项目示例图。真机相机、相册及实际定位需另测。

位置分支需打开模拟器定位并注入坐标，安装 debug 及 androidTest APK 后，在 instrumentation 命令中加 `-e csjLiveLocation true`。如需验证跨进程持久化，保持模拟器 GPS 有效，在同一台专用模拟器上用 PowerShell 分两次执行：

```powershell
$token = [guid]::NewGuid().ToString()
$case = 'com.hexp.campuscarpool.ui.CsjPhaseTwoUiTest#twoAccountsUseGroupAfterConfirmationAndCancelledHistoryIsReadOnly'
$runner = 'com.hexp.campuscarpool.test/androidx.test.runner.AndroidJUnitRunner'
adb emu geo fix 116.193939 39.866783
adb shell am instrument -w -e class $case -e csjLiveLocation true -e csjRestartToken $token -e csjRestartPhase write $runner
# 确认第一次测试通过，再停止进程；不要清除应用数据或卸载。
adb shell am force-stop com.hexp.campuscarpool
adb shell am instrument -w -e class $case -e csjLiveLocation true -e csjRestartToken $token -e csjRestartPhase read $runner
```

write 阶段仅保留该 UUID 对应的测试库和正式图片副本；read 阶段重新验证并清理测试记录。不要把重启参数用于整个测试套件。公共分支的版本 6 → 7 迁移测试使用构造的旧库，不代替在用户手机上覆盖安装。
