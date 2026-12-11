# 第二阶段路线规划与「我的」对接

本分支从交付提交 `1e66172` 开始，已汇入 `feat/phase2-foundation`。底栏顺序为「拼车」「路线规划」「地点笔记」「我的」。

- 地点笔记的「查看路线」调用 `PhaseTwoNavigation.routes(context, placeId, placeName, address)`。目录地点传编号，手填地点传空编号和实际名称、地址。
- 路线详情的「去拼车」调用 `PhaseTwoNavigation.rideSearch(context, originId, placeId)`。拼车页接收两个地点编号后更新筛选。
- 「我的笔记」和「我的收藏」通过当前账号的 `community().listMyNotes()` 和 `community().listFavoriteNotes()` 读取。点击笔记使用 `PhaseTwoNavigation.note(context, noteId)` 打开公共笔记详情。

园博园验收可先手选「北京园博园」，保存公交地铁方案后从「我的路线」打开，再选直达打车测试带入 `fengtai`、`garden`。设备测试用公共服务创建目录地点与自填地点的笔记，覆盖双账号笔记和收藏、笔记详情与路线跳转。完整笔记发布、评论等页面沿用地点笔记负责人的分工。
