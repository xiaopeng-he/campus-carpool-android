# 校园拼车团队协作教程

这份教程适用于第一次参与 Android 项目的组员。大家共享 GitHub 上的 `main` 作为可运行版本。每个任务先认领 Issue，再在独立分支修改，最后通过 Pull Request（PR）合并。 [项目仓库](https://github.com/xiaopeng-he/campus-carpool-android) · [Issue 列表](https://github.com/xiaopeng-he/campus-carpool-android/issues)

## 1. 先把项目在自己的电脑上跑起来

有仓库写入权限时，直接克隆团队仓库。

```powershell
git clone https://github.com/xiaopeng-he/campus-carpool-android.git
cd campus-carpool-android
git remote -v
```

若暂时只有读取权限，在 GitHub 仓库右上角点 **Fork**，然后克隆自己的副本。将命令中的 `YOUR_GITHUB_NAME` 换成你的用户名。

```powershell
git clone https://github.com/YOUR_GITHUB_NAME/campus-carpool-android.git
cd campus-carpool-android
git remote add upstream https://github.com/xiaopeng-he/campus-carpool-android.git
git remote -v
```

直接克隆时，`origin` 是团队仓库。使用 Fork 时，`origin` 是你能推送的副本，`upstream` 是团队仓库的最新代码来源。两种方式最后都向团队仓库的 `main` 提 PR。

按照 [项目 README](../README.md) 配置 JDK 17 和 Android SDK，在 Android Studio 打开项目根目录，等待 Gradle 同步。首次修改前先构建、启动并用同学 A 登录，确认本机环境正常。Windows PowerShell 可以直接运行以下检查。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
```

## 2. 认领任务并约定接口

在 Issue 写清页面或模块、预期行为和验收步骤。接手的人在 Issue 留言，例如「我负责地点类别筛选，验收时选择公园应只显示园博园」。如果另一位同学也需要改同一个页面，在动手前约定谁先提交。

下表中的 `ui/`、`domain/` 和 `data/` 都位于 `app/src/main/java/com/hexp/campuscarpool/` 下。

| 模块 | 主要代码 | 需要约定的接口或效果 |
|---|---|---|
| 登录和个人记录 | `ui/LoginActivity.java`、`data/Session.java`、`ui/MainActivity.java` | 切换账号后刷新记录，服务层使用当前会话身份 |
| 地点与路线 | `domain/Catalog.java`、`domain/Fare.java`、`ui/DetailActivity.java` | 地点到路线传 `placeId`，费用规则由 `Fare` 集中处理 |
| 计划和拼车 | `domain/CarpoolService.java`、`data/CarpoolStore.java` | 计划保存取得 `planId`，发帖和确认沿用服务层归属与报名校验 |
| 导航与联调 | `ui/MainActivity.java`、`ui/DetailActivity.java`、`app/src/main/res` | 做好各页面跳转，并按 README 跑一遍双账号流程 |

两个 Activity 是几个功能共用的文件。涉及共用界面、数据库字段或服务方法时，先在 Issue 同步改动，再请受影响的组员检查 PR。

## 3. 用功能分支开发

以下以 `feat/places-category` 为例。每人选择与自己任务对应的分支名。准备分支前先用 `git status` 确认当前工作区没有待提交的改动。

直接克隆团队仓库时，从团队仓库更新 `main`。

```powershell
git switch main
git pull --ff-only origin main
git switch -c feat/places-category
```

使用 Fork 时，从 `upstream` 更新本地 `main`。

```powershell
git fetch upstream
git switch main
git merge --ff-only upstream/main
git switch -c feat/places-category
```

修改完成后运行构建和相应测试。改动计划、报名或 SQLite 时，连接测试设备并运行设备测试。界面改动要实际打开受影响的页面。

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
.\gradlew.bat connectedDebugAndroidTest
```

检查差异，只暂存与本任务有关的文件。下面的路径以调整地点目录为例。

```powershell
git status --short
git diff
git add app/src/main/java/com/hexp/campuscarpool/domain/Catalog.java
git diff --staged
git commit -m "Improve place category filtering"
git push -u origin feat/places-category
```

## 4. 提 PR、复核、合并

在 GitHub 点 **Compare & pull request** 或进入仓库的 **Pull requests** 新建 PR。目标仓库选 `xiaopeng-he/campus-carpool-android`，目标分支选 `main`，来源选自己的功能分支。Fork 用户的来源仓库应为自己的副本。

PR 说明可以照这个格式写。

```text
改动
- 地点页增加或调整了什么。

关联 Issue
- #12（换成实际编号）

验证
- 构建和单测结果。
- 页面操作步骤和实测结果。
- 如有数据库修改，写明旧数据怎样保留。
```

由负责相邻模块的组员复核。复核时按 PR 的步骤实测，再由有权限的组员合并。若做的是报名功能，至少确认同学 B 的申请显示「待确认」，同学 A 确认后名额只减少一次。

## 5. 处理主分支更新和冲突

如果 PR 提示分支落后，先确认本地改动已提交，再把团队仓库的 `main` 合入自己的功能分支。

```powershell
git switch feat/places-category
git fetch origin
git merge origin/main
```

如果用 Fork，上面两条更新命令改为 `git fetch upstream` 和 `git merge upstream/main`。遇到冲突时，在 Android Studio 的冲突界面核对两边的改动，有业务疑问先和同一模块的组员确认。处理后用 `git add` 暂存、完成合并提交，重新运行检查，再推送到原分支，GitHub 会更新已有 PR。每次新任务重新从最新 `main` 开分支。
