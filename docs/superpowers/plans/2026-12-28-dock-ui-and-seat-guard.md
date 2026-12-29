# Banana_Dock 四项 UI 与座椅 P 档保护 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 subagent-driven-development（推荐）或 executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 在 `CarDockBar` 中落地灵动岛帆书单行显示、Dock 专辑图 `18px` 圆角与温度 `°` 十字四分定位、音乐播放源 HOME+音乐卡融合镜像、以及记忆座椅 P 档实时检测与灰显拦截提示四项改造。

**架构：** 为每项需求把纯判定/几何计算抽离为无 Android 强依赖的内部辅助函数，先在 `app/src/test` 用 JUnit 4 跑红-绿 TDD，再接入 `DockItemViews`、`DockLayout`、`DockOverlayService`、`SeatPopup` 与 `VehicleController` 等视图与服务层，最后执行全量单测与 Gradle APK 编译验证。

**技术栈：** Kotlin、Android SDK 34（minSdk 28）、Gradle、JUnit 4.13.2。

**规格：** `docs/superpowers/specs/2026-12-28-dock-ui-and-seat-guard-design.md`

---

## 全局约束

- 帆书包名固定为 `io.dushu.car`；仅 OSN2.5 灵动岛在帆书来源时隐藏歌手，保留 `rawTitle`（方案 A），非帆书来源及 Dock 音乐卡不受影响。
- 专辑图四角圆角固定为 `18px`，右下角 `18px` 来源图标叠在上层不被裁切，且软/硬件渲染一致。
- 主/副驾温度数字排布不变，只移动 `°`：`°` 圆心水平对齐左数字视觉顶沿、垂直对齐 `.5` 视觉最右沿；整数温度隐藏 `.5` 但保留 `.5` 占位，与小数温度共用同一 `°` 坐标；风速与 `HI/LO/--` 不受影响。
- 音乐播放源融合态：触发条件为前台包名等于当前播放源包名且有活跃会话且 HOME 紧邻音乐卡左侧；取消左侧分割线、保留右侧分割线、原左线右侧显示 `回到桌面`、隐藏播放/暂停按钮、歌名/歌手右对齐贴近右侧专辑图；封面与来源角标仅位置镜像、像素正向不翻转；右侧分割线往左全区域单击立即返回系统桌面（无 300ms 延迟、禁用长按歌词）。
- 记忆座椅 P 档保护：仅管控 `记忆1 / 记忆2 / 记忆3`，通风/加热/一键全关不受影响；档位判定 `SensorBridge.readEvent(SensorBridge.GEAR) == AutomaticComfort.PARK` (`0x200230`)；弹窗打开首读 + 存活期 `250ms` 独立后台轮询（关窗即停）+ 点击瞬间二次复查；非 P 档或 `null` 按钮置灰，点击通过现有 `StatusPopWindow` 弹出 `请在P档时进行调节`。

## 审查重点（Review Focus）

1. **媒体刷新覆盖融合态布局**：每 2.5s `bindMedia()` 调用 `DockMusicView.render()` 时若无条件重置 `tvTitle.gravity = START` 或 `btnPlay.visibility = VISIBLE`，会在进入播放源 2.5 秒后把镜像布局和隐藏的播放键打回原形。→ 在任务 3 中把融合态布局状态与 `render()` 联动并单测覆盖。
2. **自定义 Dock 排序拆散 HOME 与音乐卡**：用户自定义布局把 HOME 和音乐卡移到非相邻位置（或删除其中一个）时，若仍强行隐藏左分割线或把非相邻区域绑定回桌面，会吞掉中间按钮。→ 在任务 3 中增加相邻性判定纯函数并单测覆盖「相邻 / 反转 / 间隔其他项 / 缺失」四种场景。
3. **帆书 `rawTitle` 为空时的兜底串味**：若帆书偶发 `rawTitle` 为空而 `rawArtist` 非空，`CabinDynamicIsland.buildSongText("", artist)` 若收到非空 `artist` 会显示歌手行；必须保证帆书来源下 `songArtist` 恒为空串 `""`。→ 在任务 1 单测中显式断言空 `rawTitle` 场景。
4. **温度 `DockValueView` 被风速与极值复用的串扰**：`DockValueView` 同时承载 `renderFan("3", null, "档")`、`renderTemp(28.5f → "HI")` 和 `renderTemp(null → "--")`；若 `.5` 占位或 `°` 叠加未在非数值温度态清理，会导致 `HI`/`LO`/`3 档` 错位或残留 `°`。→ 在任务 2 中将温度叠加态与非温度态解耦并单测覆盖状态切换。
5. **座椅弹窗关闭后后台轮询泄漏或非 P 档误写本地记忆索引**：弹窗 `hide()` / `destroy()` 后若未停止 250ms 轮询会导致后台持续调 Binder；此外 `VehicleController.applySeatMemory()` 若未在入口拦住非 P 档，可能写入 `Prefs.setSeatMemoryIndex` 污染高亮。→ 在任务 4 中用单测覆盖 P/D/R/N/`null` 判定与拦截路径，并验证轮询启停与退出清理。

---

## 文件结构

- 修改：`app/build.gradle` — 新增 `testImplementation 'junit:junit:4.13.2'`（已缓存于本机 Gradle 缓存）。
- 新建：`app/src/main/java/com/car/dockbar/ui/IslandSongPolicy.kt` — 灵动岛歌曲文字字段解析纯函数（任务 1）。
- 修改：`app/src/main/java/com/car/dockbar/ui/DockOverlayService.kt` — 接入灵动岛帆书过滤、音乐播放源融合同步与 `showStatusMessage()`（任务 1、3、4）。
- 新建：`app/src/main/java/com/car/dockbar/ui/TempDegreePlacement.kt` — 主副驾温度 `°` 十字四分坐标计算纯函数与模式判定（任务 2）。
- 修改：`app/src/main/res/drawable/bg_album.xml` — 圆角由 `7px` 改为 `18px`（任务 2）。
- 修改：`app/src/main/java/com/car/dockbar/ui/DockItemViews.kt` — `DockMusicView` 专辑图 `18px` 圆角裁剪与播放源融合镜像布局；`DockValueView` 接入 `TempDegreePlacement`（任务 2、3）。
- 新建：`app/src/main/java/com/car/dockbar/ui/MusicHomeFusionPolicy.kt` — HOME 与音乐卡相邻融合条件与点击动作纯判定（任务 3）。
- 修改：`app/src/main/java/com/car/dockbar/ui/DockEntryViewFactory.kt` — 新增 `BindKind.HOME`，暴露 HOME 立即回桌面能力与融合态分支（任务 3）。
- 修改：`app/src/main/java/com/car/dockbar/ui/DockLayout.kt` — 支持隐藏音乐卡左侧分割线与融合区统一按压态高亮（任务 3）。
- 新建：`app/src/main/java/com/car/dockbar/vehicle/SeatMemoryGearPolicy.kt` — 记忆座椅 P 档放行纯判定与提示常量（任务 4）。
- 修改：`app/src/main/java/com/car/dockbar/vehicle/VehicleController.kt` — 新增 `readIsParkGear(ctx)` 并在 `applySeatMemory(ctx, pos)` 入口做 P 档拦截并返回 `Boolean`（任务 4）。
- 修改：`app/src/main/java/com/car/dockbar/ui/SegmentedFuncButton.kt` — 支持灰显禁用视觉态 `dimmed: Boolean`（任务 4）。
- 修改：`app/src/main/java/com/car/dockbar/ui/SeatPopup.kt` — 接入打开首读、`250ms` 独立后台轮询、非 P 档灰显、点击二次复查及 `StatusPopWindow` 回调（任务 4）。
- 新建测试：`app/src/test/java/com/car/dockbar/ui/IslandSongPolicyTest.kt`、`TempDegreePlacementTest.kt`、`MusicHomeFusionPolicyTest.kt`、`app/src/test/java/com/car/dockbar/vehicle/SeatMemoryGearPolicyTest.kt`。

---

### 任务 1：灵动岛帆书来源仅显示歌曲名行（方案 A）

**文件：**
- 修改：`app/build.gradle`
- 创建：`app/src/main/java/com/car/dockbar/ui/IslandSongPolicy.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockOverlayService.kt:1570-1582`
- 测试：`app/src/test/java/com/car/dockbar/ui/IslandSongPolicyTest.kt`

- [ ] **步骤 1：在 `app/build.gradle` 添加 JUnit 4 测试依赖**

在 `dependencies` 块加入 `testImplementation 'junit:junit:4.13.2'`。

- [ ] **步骤 2：编写失败的单元测试 `IslandSongPolicyTest.kt`**

```kotlin
package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class IslandSongPolicyTest {
    @Test
    fun fanshuSourceOmitsArtistAndKeepsRawTitle() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "io.dushu.car",
            rawTitle = "七里香歌词",
            rawArtist = "七里香"
        )
        assertEquals(IslandSongPolicy.SongFields("七里香歌词", ""), result)
    }

    @Test
    fun fanshuSourceWithEmptyRawTitleDoesNotFallBackToArtist() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "io.dushu.car",
            rawTitle = "",
            rawArtist = "七里香"
        )
        assertEquals(IslandSongPolicy.SongFields("", ""), result)
    }

    @Test
    fun otherSourceKeepsBothRawTitleAndRawArtist() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = true,
            sourcePackageName = "com.flyme.auto.music",
            rawTitle = "晴天",
            rawArtist = "周杰伦"
        )
        assertEquals(IslandSongPolicy.SongFields("晴天", "周杰伦"), result)
    }

    @Test
    fun nonMusicModeClearsBothFields() {
        val result = IslandSongPolicy.resolve(
            isMusicMode = false,
            sourcePackageName = "com.flyme.auto.music",
            rawTitle = "晴天",
            rawArtist = "周杰伦"
        )
        assertEquals(IslandSongPolicy.SongFields("", ""), result)
    }
}
```

- [ ] **步骤 3：运行测试验证红灯失败**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.IslandSongPolicyTest"`
预期：FAIL（`IslandSongPolicy` 尚未定义）。

- [ ] **步骤 4：创建 `IslandSongPolicy.kt` 并接入 `DockOverlayService.kt`**

- `IslandSongPolicy` 提供常量 `FANSHU_PACKAGE = "io.dushu.car"`、数据类 `SongFields(val title: String, val artist: String)` 以及 `resolve(isMusicMode: Boolean, sourcePackageName: String?, rawTitle: String, rawArtist: String): SongFields`。
- 在 `DockOverlayService.renderCabinTemperatureLabel()` 中用 `IslandSongPolicy.resolve(mode == CabinDynamicIsland.Mode.MUSIC, mi.sourcePackageName, mi.rawTitle, mi.rawArtist)` 计算传入 `island.show(...)` 的 `songTitle` 和 `songArtist`。

- [ ] **步骤 5：运行测试验证绿灯通过**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.IslandSongPolicyTest"`
预期：4/4 PASS。

---

### 任务 2：Dock 专辑图 18px 圆角 & 主副驾温度 `°` 十字四分固定定位

**文件：**
- 创建：`app/src/main/java/com/car/dockbar/ui/TempDegreePlacement.kt`
- 修改：`app/src/main/res/drawable/bg_album.xml`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockItemViews.kt`
- 测试：`app/src/test/java/com/car/dockbar/ui/TempDegreePlacementTest.kt`

- [ ] **步骤 1：编写失败的单元测试 `TempDegreePlacementTest.kt`**

```kotlin
package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TempDegreePlacementTest {
    @Test
    fun placesDegreeCenterAtSubRightAndMainTop() {
        val origin = TempDegreePlacement.computeOrigin(
            mainInkTopY = 10.0f,
            subInkRightX = 48.35f,
            degBoundsLeft = 0.50f,
            degBoundsTop = -10.47f,
            degBoundsRight = 5.34f,
            degBoundsBottom = -5.75f
        )
        // deg center local = (2.92, -8.11)
        assertEquals(48.35f - 2.92f, origin.drawX, 0.01f)
        assertEquals(10.0f - (-8.11f), origin.drawBaselineY, 0.01f)
        // Verify bottom-left 1/4 cut lines match exact spec
        val renderedCenterX = origin.drawX + (0.50f + 5.34f) / 2f
        val renderedCenterY = origin.drawBaselineY + (-10.47f + -5.75f) / 2f
        assertEquals(48.35f, renderedCenterX, 0.01f)
        assertEquals(10.0f, renderedCenterY, 0.01f)
    }

    @Test
    fun temperatureModeClassificationSeparatesNumericFromExtremesAndFan() {
        assertTrue(TempDegreePlacement.isNumericTemperature(main = "22", sub = ".5", unit = "°"))
        assertTrue(TempDegreePlacement.isNumericTemperature(main = "22", sub = null, unit = "°"))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "HI", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "LO", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "--", sub = null, unit = null))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "3", sub = null, unit = "档"))
        assertFalse(TempDegreePlacement.isNumericTemperature(main = "3", sub = null, unit = "A"))
    }
}
```

- [ ] **步骤 2：运行测试验证红灯失败**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.TempDegreePlacementTest"`
预期：FAIL（`TempDegreePlacement` 尚未定义）。

- [ ] **步骤 3：实现 `TempDegreePlacement.kt`、更新 `bg_album.xml` 与 `DockItemViews.kt`**

- `TempDegreePlacement` 提供：
  - `data class DrawOrigin(val drawX: Float, val drawBaselineY: Float)`
  - `fun isNumericTemperature(main: String, sub: String?, unit: String?): Boolean`（`unit == "°"` 且 `main.isNotEmpty()`）
  - `fun computeOrigin(mainInkTopY: Float, subInkRightX: Float, degBoundsLeft: Float, degBoundsTop: Float, degBoundsRight: Float, degBoundsBottom: Float): DrawOrigin`
  - `const val SUB_PLACEHOLDER = ".5"`
- `bg_album.xml`：`<corners android:radius="18px" />`。
- `DockMusicView`（`DockItemViews.kt`）：
  - 引入内部 `RoundedAlbumImageView`（`cornerRadiusPx = 18f`，在 `onDraw` 使用 `Path.addRoundRect` 裁剪，同时设置 `ViewOutlineProvider` + `clipToOutline = true`），替换原 `album` `ImageView`；`sourceBadge` 仍在 `albumFrame` 顶层右下角，不被裁切。
- `DockValueView`（`DockItemViews.kt`）：
  - `clipChildren = false`、`clipToPadding = false`。
  - 在 `render(...)` 中根据 `TempDegreePlacement.isNumericTemperature(main, sub, unit)` 开关 `drawDegreeOverlay`：
    - 数值温度态：`tvUnit.visibility = View.GONE`；有小数时 `tvSub` 设为 `sub` + `View.VISIBLE`，整数时 `tvSub` 设为 `".5"` + `View.INVISIBLE`（保留同等占位宽度，数字排布完全不动）；`invalidate()`。
    - 非数值温度态（`HI/LO/--/风速`）：`drawDegreeOverlay = false`，完全恢复原 `tvSub` / `tvUnit` 行为。
  - 在 `dispatchDraw(canvas)` 中当 `drawDegreeOverlay` 为真时，用与 `tvUnit` 同字体/字号/颜色/透明度的 `Paint` 实测 `tvMain` 字形顶沿、`".5"` 在 `tvSub` 内的字形右沿、以及 `"°"` 字形包围盒，调用 `TempDegreePlacement.computeOrigin(...)` 绘制 `"°"`；`refreshColors()` 同步更新画笔颜色并 `invalidate()`。

- [ ] **步骤 4：运行测试验证绿灯通过**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.TempDegreePlacementTest"`
预期：2/2 PASS。

---

### 任务 3：音乐播放源态 HOME 与音乐卡融合 + 镜像布局

**文件：**
- 创建：`app/src/main/java/com/car/dockbar/ui/MusicHomeFusionPolicy.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockEntryViewFactory.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockLayout.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockItemViews.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockOverlayService.kt`
- 测试：`app/src/test/java/com/car/dockbar/ui/MusicHomeFusionPolicyTest.kt`

- [ ] **步骤 1：编写失败的单元测试 `MusicHomeFusionPolicyTest.kt`**

```kotlin
package com.car.dockbar.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicHomeFusionPolicyTest {
    @Test
    fun fusesOnlyWhenInPlaybackSourceAndHomeImmediatelyPrecedesMusic() {
        assertTrue(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
    }

    @Test
    fun doesNotFuseWhenHomeAndMusicAreNotAdjacent() {
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 2
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 2,
                musicIndex = 1
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = true,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = -1,
                musicIndex = 0
            )
        )
    }

    @Test
    fun doesNotFuseWithoutActiveSessionOrOutsideSourceApp() {
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = false,
                foregroundPackage = "com.flyme.auto.music",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
        assertFalse(
            MusicHomeFusionPolicy.shouldFuse(
                hasSession = true,
                foregroundPackage = "com.android.launcher3",
                sourcePackage = "com.flyme.auto.music",
                homeIndex = 0,
                musicIndex = 1
            )
        )
    }

    @Test
    fun returnsCorrectElementOrderForNormalAndFusedModes() {
        assertEquals(
            listOf(
                MusicHomeFusionPolicy.MusicSlot.ALBUM,
                MusicHomeFusionPolicy.MusicSlot.TEXT_LEFT,
                MusicHomeFusionPolicy.MusicSlot.PLAY_BUTTON
            ),
            MusicHomeFusionPolicy.musicSlots(fused = false)
        )
        assertEquals(
            listOf(
                MusicHomeFusionPolicy.MusicSlot.RETURN_HOME_LABEL,
                MusicHomeFusionPolicy.MusicSlot.TEXT_RIGHT,
                MusicHomeFusionPolicy.MusicSlot.ALBUM
            ),
            MusicHomeFusionPolicy.musicSlots(fused = true)
        )
    }
}
```

- [ ] **步骤 2：运行测试验证红灯失败**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.MusicHomeFusionPolicyTest"`
预期：FAIL（`MusicHomeFusionPolicy` 尚未定义）。

- [ ] **步骤 3：实现 `MusicHomeFusionPolicy.kt` 并完成 Dock 融合镜像改动**

- `MusicHomeFusionPolicy` 提供：
  - `const val RETURN_HOME_TEXT = "回到桌面"`
  - `enum class MusicSlot { RETURN_HOME_LABEL, ALBUM, TEXT_LEFT, TEXT_RIGHT, PLAY_BUTTON }`
  - `fun shouldFuse(hasSession: Boolean, foregroundPackage: String?, sourcePackage: String?, homeIndex: Int, musicIndex: Int): Boolean`
  - `fun musicSlots(fused: Boolean): List<MusicSlot>`
- `DockEntryViewFactory.kt`：
  - `BindKind` 增加 `HOME`；`Builtin.HOME` 返回 `BindKind.HOME`。
  - 增加 `var playbackSourceFused: Boolean = false`（或在 `DockOverlayService` 通过回调控制）；融合态下：
    - HOME 单击取消 `homeSingleTap` 延迟，立即 `IntentLauncher.goHome(ctx)`；
    - MUSIC 单击立即 `IntentLauncher.goHome(ctx)`，长按返回 `false`（不切歌词）。
- `DockMusicView`（`DockItemViews.kt`）：
  - 新增 `tvReturnHome`（文案 `回到桌面`，粗体，随 `DockIconView.fgColor` 换色，字号随 `curTitlePx` / `18f * textScale` 缩放，不截断）。
  - 新增 `fun setPlaybackSourceMode(active: Boolean)`：
    - 仅在状态变更时按 `MusicHomeFusionPolicy.musicSlots(active)` 重排子 View 顺序，调整 padding（常规 `(15, 0, rightPadding, 0)`；融合 `(15, 0, 15, 0)`）、`tvTitle/tvArtist` 对齐（`START` vs `END`）、`btnPlay` 显隐（融合态 `GONE`）以及 `tvReturnHome` 显隐（融合态 `VISIBLE`）。
    - `albumFrame`（含 18px 圆角 `album` 与右下角 `sourceBadge`）**严禁设置任何负 `scaleX`**，保证图片与角标像素正向不翻转。
    - `render()` 与 `renderEmpty()` 严格尊重当前 `playbackSourceMode`，防止每 2.5s 媒体刷新重置对齐或把播放键刷回 `VISIBLE`。
    - `refreshColors()` 同步刷新 `tvReturnHome` 颜色。
- `DockLayout.kt`：
  - 新增 `setMusicHomeFusion(homeView: View?, musicView: DockMusicView?, active: Boolean)`：
    - 融合态时在 `onDraw` 跳过音乐卡左侧分割线（保留右侧分割线）；
    - 为融合区 `[home.left .. music.right]` 提供统一按压视觉反馈（融合时取消两视图各自局部水波纹背景，在 `dispatchTouchEvent` / `onDraw` 统一绘制整块圆角按压高亮；退出融合态恢复 `R.drawable.bg_item_press`）。
- `DockOverlayService.kt`：
  - `clearBindings()` 清理 `homeViews` / `dockEntryFactory`；`buildDock()` 记录 `homeViews` 与 `dockEntryFactory`；
  - 新增 `syncMusicPlaybackSourceMode(mi: MediaBridge.MediaInfo = MediaBridge.info)`，在 `applyKeepShownForForeground()`、`bindMedia()` 与 `buildDock()` 末尾调用，使用 `MusicHomeFusionPolicy.shouldFuse(...)` 计算相邻融合态并同步给 `factory`、`root` 与 `musicViews`。

- [ ] **步骤 4：运行测试验证绿灯通过**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.ui.MusicHomeFusionPolicyTest"`
预期：4/4 PASS。

---

### 任务 4：记忆座椅 P 档实时检测、非 P 档灰显与 StatusPopWindow 提示

**文件：**
- 创建：`app/src/main/java/com/car/dockbar/vehicle/SeatMemoryGearPolicy.kt`
- 修改：`app/src/main/java/com/car/dockbar/vehicle/VehicleController.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/SegmentedFuncButton.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/SeatPopup.kt`
- 修改：`app/src/main/java/com/car/dockbar/ui/DockOverlayService.kt`
- 测试：`app/src/test/java/com/car/dockbar/vehicle/SeatMemoryGearPolicyTest.kt`

- [ ] **步骤 1：编写失败的单元测试 `SeatMemoryGearPolicyTest.kt`**

```kotlin
package com.car.dockbar.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeatMemoryGearPolicyTest {
    @Test
    fun allowsOnlyParkGearInRealMode() {
        assertTrue(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.PARK, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.DRIVE, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = AutomaticComfort.REVERSE, simulate = false))
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = 0x200210, simulate = false)) // N
        assertFalse(SeatMemoryGearPolicy.canAdjust(rawGear = null, simulate = false))
    }

    @Test
    fun allowsInSimulateModeForUiTesting() {
        assertTrue(SeatMemoryGearPolicy.canAdjust(rawGear = null, simulate = true))
    }

    @Test
    fun exposesExactBlockedToastTextAndPollInterval() {
        assertEquals("请在P档时进行调节", SeatMemoryGearPolicy.PARK_ONLY_HINT)
        assertEquals(250L, SeatMemoryGearPolicy.POPUP_POLL_INTERVAL_MS)
    }
}
```

- [ ] **步骤 2：运行测试验证红灯失败**

运行：`.\gradlew.bat :app:testDebugUnitTest --tests "com.car.dockbar.vehicle.SeatMemoryGearPolicyTest"`
预期：FAIL（`SeatMemoryGearPolicy` 尚未定义）。

- [ ] **步骤 3：实现 `SeatMemoryGearPolicy.kt` 并接入 `VehicleController`、`SegmentedFuncButton`、`SeatPopup` 与 `DockOverlayService`**

- `SeatMemoryGearPolicy` 提供：
  - `const val PARK_ONLY_HINT = "请在P档时进行调节"`
  - `const val POPUP_POLL_INTERVAL_MS = 250L`
  - `fun canAdjust(rawGear: Int?, simulate: Boolean): Boolean = simulate || rawGear == AutomaticComfort.PARK`
- `VehicleController.kt`：
  - 新增 `fun readIsParkGear(ctx: Context): Boolean`（模拟模式直接 true；实车模式先在 `VehicleBridge.isReady && !SensorBridge.isReady` 时调 `SensorBridge.init(ctx)`，再读 `SensorBridge.readEvent(SensorBridge.GEAR)` 交给 `SeatMemoryGearPolicy.canAdjust`）。
  - 修改 `applySeatMemory(ctx: Context, pos: Int): Boolean`：写前调用 `readIsParkGear(ctx)` 复查，非 P 档记录日志并直接返回 `false`（不发车控指令、不改 `Prefs.setSeatMemoryIndex`）；P 档放行执行并返回 `true`。
- `SegmentedFuncButton.kt`：
  - 扩展 `render(text: String, activeIndex: Int, isActive: Boolean, dimmed: Boolean = false)`：当 `dimmed == true` 时，`root.alpha = 0.45f`、文字使用 `DockIconView.popupOff`、底部指示条统一使用 `dimColor`（无蓝高亮）；`dimmed == false` 时恢复 `root.alpha = 1f` 与原有渲染逻辑。
- `SeatPopup.kt`：
  - 构造函数新增可选回调 `private val onShowStatusMessage: ((String) -> Unit)? = null`。
  - 维护 `private var inParkGear: Boolean = false`、独立后台 `HandlerThread("seat-gear-poll")` 与 `250ms` 轮询 `Runnable`：
    - `buildAndShow()` 打开时首读一次 `inParkGear = VehicleController.readIsParkGear(ctx)`（~1ms）后立刻 `render()`，并启动 `250ms` 后台轮询（变化时切回主线程更新 `inParkGear` 并重绘记忆按钮）。
    - `hide()` / `destroy()` 立刻取消轮询并 `quitSafely()` 释放线程，防止泄漏。
    - `render()` 中记忆 1/2/3 调用 `btn.render("记忆${i + 1}", 0, inParkGear && cur != null && cur == i + 1, dimmed = !inParkGear)`；通风/加热/一键关闭不受影响。
    - 点击 `记忆1 / 记忆2 / 记忆3` 时立即再读一次 `val nowPark = VehicleController.readIsParkGear(ctx)`（~1ms）：
      - 若 `!nowPark`：同步 `inParkGear = false` 重绘灰显，调用 `onShowStatusMessage?.invoke(SeatMemoryGearPolicy.PARK_ONLY_HINT)`，`resetTimer()`，直接返回；
      - 若 `nowPark`：调用 `VehicleController.applySeatMemory(ctx, i + 1)`，仅返回 `true` 时执行原高亮与 1.5s 回读；若返回 `false` 同样弹出提示并刷新灰显。
- `DockOverlayService.kt`：
  - 新增 `private fun showStatusMessage(text: String, durationMs: Long = 2000L)` 复用现有 `StatusPopWindow` 定位与展示（仅在 `Prefs.safeLevel(this) < 1` 时显示）；
  - `showSeatPopup()` 构建 `SeatPopup(this) { msg -> showStatusMessage(msg) }`。

- [ ] **步骤 4：运行全量单元测试与 APK 编译验证**

运行：
```powershell
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```
预期：全部单元测试 PASS（0 failures），`:app:assembleDebug` BUILD SUCCESSFUL（exit code 0）。

---

## 自检记录

- **规格覆盖度**：4 项需求 + 全部 4 条用户 V2/V3 确认细节（方案 A、18px 圆角、温度数字不动且整数共占 `.5` 1/4 位、仅位置镜像像素正向、`250ms` 实时检测 + 灰显 + `StatusPopWindow` 文案「请在P档时进行调节」）均映射到对应任务。
- **审查重点闭环**：5 条 Review Focus 全部落实为任务 1~4 中的显式断言或状态同步逻辑。
- **类型一致性**：`IslandSongPolicy`、`TempDegreePlacement`、`MusicHomeFusionPolicy`、`SeatMemoryGearPolicy`、`BindKind.HOME`、`VehicleController.readIsParkGear`、`VehicleController.applySeatMemory(): Boolean` 在各任务间签名一致。
