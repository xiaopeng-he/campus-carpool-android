# 第二阶段页面和数据交接

底部导航顺序为「拼车」「路线规划」「地点笔记」「我的」。公共导航由 `MainActivity` 接入，其他成员可以先在自己的页面分支开发。地点编号沿用 `Catalog`，例如丰台校区为 `fengtai`，北京园博园为 `garden`。

## 页面怎么接

以下方法返回 Android Intent，在活动里用 `startActivity(...)` 打开。笔记和路线页的跳转会切换底部标签。

| 场景 | 调用 |
|---|---|
| 从地点笔记查看路线 | `PhaseTwoNavigation.routes(this, placeId, placeName, address)`。手填的地点传空编号，路线页保留名称和地址。 |
| 从直达打车方案找拼车 | `PhaseTwoNavigation.rideSearch(this, originId, placeId)`。大厅用两个地点编号筛选。 |
| 发布筛选条件对应的拼车 | `PhaseTwoNavigation.publish(this, originId, placeId)`。发布表单预填起终点。 |
| 从「我的」打开笔记 | `PhaseTwoNavigation.note(this, noteId)`。打开地点笔记的对应内容。 |
| 打开同行小群 | `PhaseTwoNavigation.group(this, rideId)`。详情页只给发布者和已确认成员显示入口。 |

钱可以接手地点笔记页的完整列表、投稿和详情。周可以把现有路线对比继续移入路线栏，接上「我的」里的笔记和收藏。柴可以在 `RideGroupActivity` 接入发送、图片预览和定位操作。现有页面提供基础入口和数据预览。

## 数据接口

在页面上沿用 `BaseActivity.query`。传进去的任务里调用 `service.community()` 即可拿到当前账号的接口，回调在界面线程执行。账号身份和发送时间由服务填写。

| 用途 | 方法 |
|---|---|
| 发笔记 | `publishNote(placeId, placeName, address, category, title, content, photos)`。已有地点只需提供编号，手填地点需要名称和地址，照片使用系统选图返回的 Uri 列表。 |
| 读笔记 | `listNotes(keyword, category)`、`getNote(noteId)`、`listMyNotes()`、`listFavoriteNotes()`。空分类表示全部。 |
| 读笔记图片 | `getNotePhotoFile(photoId)`。图片编号在笔记的 `photos()` 列表里。 |
| 评论和收藏 | `listComments(noteId)`、`addComment(noteId, content)`、`deleteMyComment(commentId)`、`isNoteFavorite(noteId)`、`setNoteFavorite(noteId, favorite)`。 |
| 群成员和消息 | `getRideGroup(rideId)`、`listGroupMessages(rideId)`、`getGroupPhotoFile(rideId, messageId)`。 |
| 发送群消息 | `sendGroupText(rideId, text)`、`sendGroupPhoto(rideId, photoUri, caption)`、`sendGroupLocation(rideId, latitude, longitude, caption)`。照片和位置说明选填。 |

数据库升级到 7，旧计划、帖子和申请按已有迁移路径保留。照片复制到应用内部目录，页面用对应记录编号读取。新消息只允许发布者和已确认成员发送。取消后保留原成员的查阅权限，所有发送操作都会被拒绝。当前使用同一台设备切换两个演示账号。
