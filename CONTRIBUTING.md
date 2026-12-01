# 参与开发

第一次加入团队时，先看 [组员协作教程](docs/team-workflow.md)，从克隆和分支开始逐步操作。

## 获取代码

用 Git 克隆后，在 Android Studio 打开项目根目录。环境和演示账号见 [README](README.md)。

```bash
git clone https://github.com/xiaopeng-he/campus-carpool-android.git
cd campus-carpool-android
```

有仓库写入权限的组员可以在原仓库开分支。其他贡献者可以先 Fork，再从自己的仓库提拉取请求。

## 协作流程

1. 在 Issue 写明要解决的问题、预计修改的模块和验收方式。接手后在 Issue 留言，避免多人同时改同一处。
2. 从最新的 `main` 创建功能分支。例如 `feat/ride-search` 或 `fix/plan-permissions`。
3. 改完后运行构建与相关测试。在本机或模拟器走一遍受影响的界面流程。修改 SQLite 或报名状态时，补跑 Android 设备测试。

   ```powershell
   .\gradlew.bat testDebugUnitTest lintDebug assembleDebug
   .\gradlew.bat connectedDebugAndroidTest
   ```

   macOS 或 Linux 上用 `./gradlew` 执行相同任务。

4. 向原仓库的 `main` 提拉取请求，写明改动、关联 Issue 和如何验证。涉及数据库结构时说明如何保留旧记录。请熟悉相邻模块的组员复核后再合并。

应用源码和测试都在 `app/src`。界面、业务规则和 SQLite 分别在 `ui`、`domain`、`data` 包。提交时保留可复现的源码和构建配置，将个人 SDK 路径、签名文件、构建输出和本地数据库留在本机。
