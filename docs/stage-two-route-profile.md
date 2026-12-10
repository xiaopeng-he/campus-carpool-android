# 第二阶段路线规划与「我的」对接

本分支从交付提交 `1e66172` 开始。预览版在现有底栏加入「路线规划」，第三栏保留 v1.5 的「发现地点」入口，方便独立运行。

- 地点笔记的「查看路线」调用 `StageTwoNavigation.routePlanning(context, placeId, placeName, address)`。目录地点传编号，手填地点传空编号和实际名称、地址。
- 路线详情的「去拼车」调用 `StageTwoNavigation.rideSearch(context, originId, placeId)`。拼车页接收两个地点编号后更新筛选。
- 「我的笔记」查询 `place_notes.author_id`。「我的收藏」通过 `note_favorites.user_id` 和 `note_id` 关联笔记。两处读取 `place_notes` 的 `id`、`title`、`place_name`、`created_at`，沿用当前账号。数据库表由公共分支迁移创建。
- 两个列表的卡片发送同一应用内的 `StageTwoNavigation.OPEN_NOTE`，通过 `StageTwoNavigation.NOTE_ID` 携带 `long` 类型的笔记编号。笔记详情 Activity 在清单中为该操作注册 `DEFAULT` 类别，并使用 `android:exported="false"`。

园博园验收可先手选「北京园博园」，保存公交地铁方案后从「我的路线」打开，再选直达打车测试带入 `fengtai`、`garden`。笔记测试覆盖目录地点、自填地点和两账号各自的笔记与收藏。合并公共数据、笔记页面和四栏后，用同一篇真实笔记重新走一遍联动。
