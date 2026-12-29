# Banana_Dock 四项 UI 与座椅 P 档保护设计文档

- **日期**：2026-12-28
- **目标仓库**：`CarDockBar` (`com.car.dockbar`)
- **配套可视化原型**：`requirements_diagram.html`（V3 真实字形版，已获确认）

## 1. 意图与范围

本次包含 4 项用户明确确认的交互与视觉优化：
1. **灵动岛帆书来源文案精简**：OSN2.5 样式灵动岛在来源为帆书（`io.dushu.car`）时仅显示原始歌曲名（`rawTitle`），不拼接歌手（`rawArtist`）。
2. **Dock 专辑图圆角与主副驾温度 `°` 精准定位**：专辑图四角裁剪 `18px`；主/副驾温度保持数字排布不动，仅将 `°` 移至小数点上方 1/4 精准坐标，整数温度保留 `.5` 占位使 `°` 停在同一坐标。
3. **音乐播放源态 HOME 与音乐卡融合镜像**：切入当前音乐播放源应用时，HOME 与音乐卡融为一体，取消左侧分割线、显示「回到桌面」、隐藏播放/暂停键，歌曲信息与专辑图整体右移镜像排布（图像/角标像素不翻转），右侧分割线往左全区域点击立即返回系统桌面。
4. **记忆座椅 P 档实时保护**：座椅弹窗第一行 `记忆1 / 记忆2 / 记忆3` 在打开与存活期间实时检测档位，仅 P 档允许切换；非 P 档按钮置灰，点击时通过 Dock 现有 `StatusPopWindow` 提示「请在P档时进行调节」。

## 2. 目标、非目标与约束

### 目标
- 零破坏现有车控/媒体/弹窗功能，保持与 `DockEditorPreviewView` 预览一致。
- 所有纯逻辑与几何定位规则具备 JVM 单元测试覆盖，且全量编译通过。

### 非目标
- 不改动 OSN2.0 灵动岛样式（其本身无文字）及 Dock 底部音乐卡的帆书两行映射。
- 不改动风速显示（`3 档 / 3 A / AUTO / OFF`）与温度极值（`HI / LO / --`）排布。
- 不对座椅弹窗中的通风、加热、一键关闭通风/加热增加档位限制。
- 不注册 ECarX 原生事件回调监听（避免历史 SIGSEGV 风险），档位读取继续走 `ISensor.getSensorEvent(0x200200)` 主动拉取。

### 关键约束
- 帆书包名常量：`io.dushu.car`。
- 专辑图圆角半径：`18px`（硬件 Dock 悬浮窗与软件 `DockEditorPreviewView` 均生效，右下角 `18px` 来源图标不被裁切）。
- 温度 `°` 对齐规则：将 `°` 十字均分 4 份，左下 1/4 上切割线（水平中线）对齐整数顶部，右切割线（垂直中线）对齐 `.5` 最右侧；整数温度保留 `.5` 占位，与小数温度共用同一 `°` 坐标。
- 融合态文案：`回到桌面`；仅位置镜像，封面图片与右下角来源图标均正向绘制不翻转；融合态单击立即返回桌面（不等 300ms 双击，不响应音乐卡长按切歌词）。
- 档位判断：`SensorBridge.readEvent(SensorBridge.GEAR) == AutomaticComfort.PARK` (`0x200230`)；单次读取约 `1ms`，弹窗存活期每 `250ms` 后台轻量轮询（关窗即停），点击瞬间再即时复查一次；非 P 档或读不到档位（`null`）默认拦截并灰显；提示弹窗复用 `StatusPopWindow`，固定文案：`请在P档时进行调节`。

## 3. 实现方案与取舍

### 方案选择（每项采用推荐方案）
1. **灵动岛帆书过滤**：在 `DockOverlayService` 传递 `songTitle/songArtist` 前通过纯函数 `resolveIslandSongFields` 判定，帆书来源置空 `songArtist`；不侵入 `CabinDynamicIsland` 绘图逻辑，也不影响 `MediaBridge` 给 Dock 卡提供的数据。
2. **专辑图圆角 + 温度 `°` 定位**：
   - 专辑图采用自绘路径裁剪 `ImageView`（`Canvas.clipPath` + `outlineProvider`），同步更新 `bg_album.xml` 为 `18px`，兼顾硬件加速悬浮窗与软件 `Bitmap` 预览，且不裁切外层 `sourceBadge`。
   - 温度 `°` 在 `DockValueView` 中保留 `tvMain` + `tvSub` 原有排版（整数时 `tvSub` 置 `INVISIBLE` 保留 `.5` 宽度），关闭 `tvUnit` 占位并在 `dispatchDraw` 按真实 `Paint.getTextBounds` 字形边界计算坐标绘制 `°`，坐标计算抽离为纯函数便于单测验证。
3. **HOME + 音乐卡融合镜像**：保持 `DockLayout` 子 View 结构与总宽度恒定（右侧其他控件零位移），由 `DockLayout` 控制左分割线显隐与融合区统一按压反馈，由 `DockMusicView` 切换内部子控件顺序与对齐方向（`removeAllViews` + 重排，零像素翻转），并在 `DockOverlayService` 联动前台变化与媒体变化同步更新。
4. **记忆座椅 P 档实时保护**：`SeatPopup` 内持有独立 `HandlerThread` 在弹窗存活期每 `250ms` 拉取 `SensorBridge.GEAR`（关窗即停），点击时二次实时复查并通过 `DockOverlayService` 的 `StatusPopWindow` 弹出「请在P档时进行调节」；同时在 `VehicleController.applySeatMemory` 入口加同一道 P 档兜底拦截。
