// ┌──────────────────────────────────────────────────────────────┐
// │ ★ 本弹窗的可见元素编号（纯注释，不影响任何运行逻辑）★           │
// │  P14 起 —— 座椅弹窗                                    │
// └──────────────────────────────────────────────────────────────┘

package com.car.dockbar.ui

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.car.dockbar.R
import com.car.dockbar.util.Logx
import com.car.dockbar.vehicle.SeatMemoryGearPolicy
import com.car.dockbar.vehicle.VehicleController

/**
 * 座椅弹窗 —— 点击 Dock「座椅」按钮弹出（不再进座椅设置 App）。
 *
 * 布局（按用户示意图）：
 *  第一行：记忆1 / 记忆2 / 记忆3（座椅记忆位选择，选中项字体变蓝）
 *  第二行：主驾通风（档位）/ 副驾通风（档位）
 *  第三行：主驾加热（档位）/ 副驾加热（档位）
 *
 * 遵循 [DockPopupChrome] 统一规范，风格与 [AirDirectionPopup] 一致：
 *  bg_card 圆角卡、贴着触发图标、点弹窗外面关闭、无 × 按钮、8 秒自动消失。
 * 激活（档位 > 0 / 被选中）= 字体变蓝（[DockIconView.accentColor]）。
 */
class SeatPopup(
    private val ctx: Context,
    private val onShowStatusMessage: ((String) -> Unit)? = null
) {

    private var wm: WindowManager? = null
    @Volatile
    private var content: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null

    private val main = Handler(Looper.getMainLooper())
    private val dismissRunnable = Runnable { hide() }
    private val AUTO_DISMISS_MS = 5000L

    private val seatButtons = mutableListOf<SegmentedFuncButton>()
    /** 当前座椅记忆位置（1/2/3），读不到为 null —— 由 SEAT_NUM 0x2d410f00 主动读取 */
    private var currentSeat: Int? = null
    /** 当前是否处于 P 档（打开瞬间首读 + 弹窗存活期每 250ms 后台实时刷新） */
    @Volatile
    private var inParkGear: Boolean = false
    private val pollGate = SeatMemoryGearPolicy.PollGate()
    private var gearPollThread: HandlerThread? = null
    @Volatile
    private var gearPollHandler: Handler? = null
    private var seatRereadRunnable: Runnable? = null

    private var btnVentDriver: SegmentedFuncButton? = null
    /** 原「副驾通风」位 —— 2026-11-28 按用户要求改为一键关闭通风/加热 */
    private var btnCloseAll: SegmentedFuncButton? = null
    private var btnHeatDriver: SegmentedFuncButton? = null
    private var btnHeatPassenger: SegmentedFuncButton? = null

    var onDismissed: (() -> Unit)? = null

    val isShowing: Boolean
        get() = content != null

    private val listener: (VehicleController.State) -> Unit = { st ->
        main.post { render(st) }
    }

    fun show(anchor: View? = null) {
        main.post {
            // ★★ v1.4.67：抑制「同一手势的收尾」。
            //   弹窗带 FLAG_NOT_TOUCH_MODAL：点 Dock 图标时，down 让弹窗收到
            //   ACTION_OUTSIDE 而关闭，up 却照样落到图标上再触发一次 show()。
            //   不压制的话 = 弹窗关了又立刻弹回来，表现为「再点图标关不掉」。
            //   （原先只有 HvacControlPopup 做了这个压制，其余弹窗都漏了。）
            if (DockPopupChrome.shouldSuppressShow()) return@post
            if (content != null) {
                resetTimer()
                return@post
            }
            runCatching { buildAndShow(anchor) }
                .onFailure {
                    Logx.e("座椅弹窗：添加失败", it)
                    content = null
                }
        }
    }

    private fun buildAndShow(anchor: View?) {
        computeScale(ctx, 240)
        wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_dock_popup_card)
            val pad = dp(12)
            setPadding(pad, dp(8), pad, dp(8))
        }

        // 标题行（统一规范：不放 × 关闭按钮）
        // ★ 2026-11-28：标题居中显示（与下方三行按钮中心对齐）
        card.addView(TextView(ctx).apply {
            // ── [P14] 标题 ───────────────────────
            text = "座椅"
            setTextColor(DockIconView.popupFg)
            textSize = sp(15f)
            typeface = AppFont.bold(ctx)
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(6) }
        })

        // 第一行：记忆1 / 记忆2 / 记忆3 —— ★ 座椅记忆的三个位置，点击应用对应记忆位
        val seatRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        seatButtons.clear()
        for (i in 0 until 3) {
            // ── [P19] 记忆位按钮 ×3（2026-11-28：文案「座椅N」→「记忆N」，底部 1 段条指示当前记忆）──
            lateinit var seg: SegmentedFuncButton
            seg = segBtn("记忆${i + 1}", 1, minW = dp(64)) {
                val applied = VehicleController.applySeatMemory(ctx, i + 1)
                if (!applied) {
                    inParkGear = false
                    render(VehicleController.state)
                    Logx.d("座椅弹窗：非 P 档，拦截记忆${i + 1}切换")
                    onShowStatusMessage?.invoke(SeatMemoryGearPolicy.PARK_ONLY_HINT)
                    resetTimer()
                    return@segBtn
                }
                inParkGear = true
                // 视觉反馈：点击后短暂高亮；1.5 秒后重新按「当前实际位置」渲染
                seg.render("记忆${i + 1}", 0, true, dimmed = false)
                seatRereadRunnable?.let { main.removeCallbacks(it) }
                val reread = Runnable {
                    if (content == null) return@Runnable
                    currentSeat = VehicleController.readSeatMemoryIndex(ctx)
                    render(VehicleController.state)
                }
                seatRereadRunnable = reread
                main.postDelayed(reread, 1500L)
                resetTimer()
            }
            seatButtons.add(seg)
            seatRow.addView(seg.root, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
        card.addView(seatRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) })

        // 第二行：主驾通风 / 关闭所有通风/加热
        val ventRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        // ── [P15] 主驾座椅通风 ───────────────────
        btnVentDriver = segBtn("主驾通风 关", 4) {
            val cur = VehicleController.state.seatVent
            // ★ 用户要求：从高档位往低调（关 → 最高档 → … → 关）
            VehicleController.setSeatVentLevel(
                ctx, (cur + VehicleController.SEAT_LEVEL_MAX) % (VehicleController.SEAT_LEVEL_MAX + 1)
            )
            resetTimer()
        }
        // ── [P17] 关闭所有通风/加热（原「副驾通风」位，2026-11-28 用户要求改为一键全关）──
        //   动作（按用户逐项指定）：主驾通风 0 档 + 主驾加热 0 档 + 副驾加热 0 档。
        //   副驾通风不在用户列出的动作里，保持不动。
        btnCloseAll = segBtn("关闭所有通风/加热", 0) {
            VehicleController.setSeatVentLevel(ctx, 0)
            VehicleController.setSeatHeatLevel(ctx, 0)
            VehicleController.setSeatHeatLevelPassenger(ctx, 0)
            Logx.d("座椅弹窗：一键关闭通风/加热（主驾通风/加热 + 副驾加热 → 0 档）")
            resetTimer()
        }
        ventRow.addView(btnVentDriver?.root, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginStart = dp(3); marginEnd = dp(3)
        })
        ventRow.addView(btnCloseAll?.root, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginStart = dp(3); marginEnd = dp(3)
        })
        card.addView(ventRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(4) })

        // 第三行：主驾加热 / 副驾加热
        val heatRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        // ── [P16] 主驾座椅加热 ───────────────────
        btnHeatDriver = segBtn("主驾加热 关", 4) {
            val cur = VehicleController.state.seatHeat
            // ★ 从高档位往低调
            VehicleController.setSeatHeatLevel(
                ctx, (cur + VehicleController.SEAT_LEVEL_MAX) % (VehicleController.SEAT_LEVEL_MAX + 1)
            )
            resetTimer()
        }
        // ── [P18] 副驾座椅加热 ───────────────────
        btnHeatPassenger = segBtn("副驾加热 关", 4) {
            val cur = VehicleController.state.seatHeatPassenger
            VehicleController.setSeatHeatLevelPassenger(
                ctx, (cur + VehicleController.SEAT_LEVEL_MAX) % (VehicleController.SEAT_LEVEL_MAX + 1)
            )
            resetTimer()
        }
        heatRow.addView(btnHeatDriver?.root, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginStart = dp(3); marginEnd = dp(3)
        })
        heatRow.addView(btnHeatPassenger?.root, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginStart = dp(3); marginEnd = dp(3)
        })
        card.addView(heatRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        // 窗口参数：统一规范 —— 贴着触发图标
        val p = DockPopupChrome.anchoredParams(ctx, anchor, card)

        content = card
        params = p
        card.setOnTouchListener { _, ev -> DockPopupChrome.onOutsideTouch(ev) { hide() } }
        card.alpha = 0f
        wm?.addView(card, p)
        card.animate().alpha(1f).setDuration(180L).start()

        VehicleController.addListener(listener)
        // ★ 打开时先读一次当前座椅记忆位置与实时档位，首帧立即正确亮起或灰显
        currentSeat = VehicleController.readSeatMemoryIndex(ctx)
        inParkGear = VehicleController.readIsParkGear(ctx)
        render(VehicleController.state)
        startGearPolling()
        resetTimer()
        Logx.d("座椅弹窗：显示（当前记忆位=$currentSeat P档=$inParkGear；座椅选择 + 主副驾通风/加热档位）")
    }

    private fun startGearPolling() {
        stopGearPolling()
        val sessionToken = pollGate.startNewSession()
        val thread = HandlerThread("seat-gear-poll").apply { start() }
        val handler = Handler(thread.looper)
        gearPollThread = thread
        gearPollHandler = handler
        val sessionTask = object : Runnable {
            override fun run() {
                if (!pollGate.isActive(sessionToken)) return
                val nextPark = runCatching { VehicleController.readIsParkGear(ctx) }.getOrDefault(false)
                if (!pollGate.isActive(sessionToken)) return
                if (nextPark != inParkGear) {
                    inParkGear = nextPark
                    main.post {
                        if (pollGate.isActive(sessionToken) && content != null) {
                            render(VehicleController.state)
                        }
                    }
                }
                if (pollGate.isActive(sessionToken)) {
                    handler.postDelayed(this, SeatMemoryGearPolicy.POPUP_POLL_INTERVAL_MS)
                }
            }
        }
        handler.postDelayed(sessionTask, SeatMemoryGearPolicy.POPUP_POLL_INTERVAL_MS)
    }

    private fun stopGearPolling() {
        pollGate.stop()
        gearPollHandler?.removeCallbacksAndMessages(null)
        gearPollHandler = null
        gearPollThread?.quitSafely()
        gearPollThread = null
    }

    private fun segBtn(
        text: String,
        segments: Int,
        minW: Int = dp(96),
        onClick: () -> Unit
    ): SegmentedFuncButton = SegmentedFuncButton(
        ctx = ctx,
        initialText = text,
        segmentCount = segments,
        minWidthPx = minW,
        minHeightPx = dp(44),
        textSizeSp = sp(14f),
        barWidthPx = dp(when (segments) {
            1 -> 24
            4 -> 15
            else -> 20
        }),
        barHeightPx = dp(3),
        barGapPx = dp(4),
        barCornerPx = dp(2).toFloat(),
        barTopMarginPx = dp(4),
        padHPx = dp(6),
        padVPx = dp(4),
        onClick = onClick
    )

    private fun render(st: VehicleController.State) {
        // ★ 座椅记忆按钮：仅 P 档正常显示并高亮当前位；非 P 档全部变灰
        val cur = currentSeat
        val allowMemory = inParkGear
        seatButtons.forEachIndexed { i, btn ->
            btn.render("记忆${i + 1}", 0, allowMemory && cur != null && cur == i + 1, dimmed = !allowMemory)
        }

        btnVentDriver?.render(
            if (st.seatVent > 0) "主驾通风 ${st.seatVent} 档" else "主驾通风 关",
            st.seatVent,
            st.seatVent > 0
        )
        btnCloseAll?.render("关闭所有通风/加热", 0, false)
        btnHeatDriver?.render(
            if (st.seatHeat > 0) "主驾加热 ${st.seatHeat} 档" else "主驾加热 关",
            st.seatHeat,
            st.seatHeat > 0
        )
        btnHeatPassenger?.render(
            if (st.seatHeatPassenger > 0) "副驾加热 ${st.seatHeatPassenger} 档" else "副驾加热 关",
            st.seatHeatPassenger,
            st.seatHeatPassenger > 0
        )
    }

    fun hide() {
        main.removeCallbacks(dismissRunnable)
        seatRereadRunnable?.let { main.removeCallbacks(it) }
        seatRereadRunnable = null
        stopGearPolling()
        val box = content ?: return
        // ★ 立即置空：快速连点时 isShowing 能马上反映「已关」
        content = null
        params = null
        VehicleController.removeListener(listener)
        box.animate().alpha(0f).setDuration(180L).withEndAction {
            runCatching { wm?.removeViewImmediate(box) }
                .onFailure { Logx.e("座椅弹窗：移除失败", it) }
            onDismissed?.invoke()
        }.start()
    }

    fun destroy() {
        main.removeCallbacks(dismissRunnable)
        seatRereadRunnable?.let { main.removeCallbacks(it) }
        seatRereadRunnable = null
        stopGearPolling()
        val box = content
        content = null
        params = null
        if (box != null) {
            VehicleController.removeListener(listener)
            runCatching { wm?.removeViewImmediate(box) }
        }
    }

    private fun resetTimer() {
        main.removeCallbacks(dismissRunnable)
        main.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
    }

    // ★ v1.4.48：弹窗整体放大 2.5 倍
    private var SCALE = 2.5f

    /** 按屏幕可用高度收敛放大倍数（naturalHdp = 未放大时的内容总高估算，dp） */
    private fun computeScale(context: Context, naturalHdp: Int) {
        val dm = context.resources.displayMetrics
        val dockPx = com.car.dockbar.util.Prefs.dockHeightPx(context) +
                com.car.dockbar.util.Prefs.dockMarginPx(context)
        val avail = (dm.heightPixels - dockPx - 40 * dm.density).coerceAtLeast(dm.heightPixels / 2f)
        val naturalPx = naturalHdp * dm.density
        SCALE = minOf(2.5f, avail / naturalPx).coerceAtLeast(1f)
    }

    private fun dp(v: Int): Int = (v * SCALE * ctx.resources.displayMetrics.density).toInt()

    private fun sp(v: Float): Float = v * SCALE
}
