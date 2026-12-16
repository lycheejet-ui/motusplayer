package com.motusplayer.ui.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

/** 手势区域（§8.3：左 40% / 中 20% / 右 40%） */
enum class GestureZone { LEFT, CENTER, RIGHT }

/** 手势层向上层报告的事件；具体数值换算交给播放页（便于单测与复用） */
sealed interface GestureEvent {
    /** 垂直拖动；[deltaFraction] 为本次位移占屏幕高度的比例（向上为正） */
    data class VerticalDrag(val zone: GestureZone, val deltaFraction: Float) : GestureEvent

    /** 水平拖动；[deltaFraction] 为累计位移占屏幕宽度的比例 */
    data class HorizontalDrag(val deltaFraction: Float) : GestureEvent

    data object HorizontalEnd : GestureEvent

    data class DoubleTap(val zone: GestureZone) : GestureEvent

    data object SingleTap : GestureEvent

    /** 长按开始/结束（临时倍速） */
    data class LongPress(val pressed: Boolean) : GestureEvent

    data class Pinch(val scale: Float, val pan: Offset) : GestureEvent
}

/**
 * 播放页手势层（PLAYER_SPEC §8.3）。
 *
 * 与内核无关：只把指针事件翻译成 [GestureEvent]，由播放页决定如何作用到
 * 亮度 / 音量 / seek / 倍速。这样手势逻辑可以在不启动播放器的情况下复用。
 *
 * 实现要点：
 * - 使用"方向锁"：首次位移超过阈值后锁定为水平或垂直，避免斜滑误触发；
 * - 单击与拖动共存：拖动一旦发生就置位 [dragged]，单击回调据此忽略；
 * - 触摸锁定时吞掉所有手势（§8.3 末行）。
 */
@Composable
fun Modifier.playerGestures(
    enabled: Boolean,
    locked: Boolean,
    thresholdPx: Float,
    onEvent: (GestureEvent) -> Unit
): Modifier {
    if (!enabled) return this

    val latestOnEvent by rememberUpdatedState(onEvent)
    var dragged by remember { mutableStateOf(false) }

    return this
        .pointerInput(locked) {
            if (locked) return@pointerInput

            var directionLocked = false
            var horizontal = false
            var accumulatedX = 0f
            var accumulatedY = 0f
            val width = size.width.toFloat().coerceAtLeast(1f)
            val height = size.height.toFloat().coerceAtLeast(1f)

            detectDragGestures(
                onDragStart = {
                    directionLocked = false
                    horizontal = false
                    accumulatedX = 0f
                    accumulatedY = 0f
                    dragged = false
                },
                onDragEnd = {
                    if (directionLocked && horizontal) {
                        latestOnEvent(GestureEvent.HorizontalEnd)
                    }
                },
                onDragCancel = {
                    if (directionLocked && horizontal) {
                        latestOnEvent(GestureEvent.HorizontalEnd)
                    }
                }
            ) { change, dragAmount ->
                change.consume()
                accumulatedX += dragAmount.x
                accumulatedY += dragAmount.y

                if (!directionLocked) {
                    if (abs(accumulatedX) < thresholdPx && abs(accumulatedY) < thresholdPx) return@detectDragGestures
                    horizontal = abs(accumulatedX) >= abs(accumulatedY)
                    directionLocked = true
                    dragged = true
                }

                if (horizontal) {
                    latestOnEvent(GestureEvent.HorizontalDrag(accumulatedX / width))
                } else {
                    // 向上拖为正值（增加亮度/音量）
                    val zone = zoneOf(change.position.x, width)
                    if (zone != GestureZone.CENTER) {
                        latestOnEvent(
                            GestureEvent.VerticalDrag(zone, -dragAmount.y / height)
                        )
                    }
                }
            }
        }
        .pointerInput(locked) {
            if (locked) return@pointerInput
            val width = size.width.toFloat().coerceAtLeast(1f)
            var longPressing = false

            detectTapGestures(
                onTap = {
                    if (!dragged) latestOnEvent(GestureEvent.SingleTap)
                },
                onDoubleTap = { offset ->
                    latestOnEvent(GestureEvent.DoubleTap(zoneOf(offset.x, width)))
                },
                onLongPress = {
                    if (!dragged) {
                        longPressing = true
                        latestOnEvent(GestureEvent.LongPress(true))
                    }
                },
                onPress = {
                    tryAwaitRelease()
                    if (longPressing) {
                        longPressing = false
                        latestOnEvent(GestureEvent.LongPress(false))
                    }
                }
            )
        }
}

/**
 * 双指缩放 + 平移（GES-06）。
 *
 * 实现要点（与单指手势共存的关键）：
 * - `Modifier.transformable` 会把**单指拖动**也当作 pan 消费，导致同一节点上的
 *   [playerGestures] 收不到拖动事件（seek 横滑失效）。Compose 1.7 的
 *   `transformable` 没有"仅双指"的门控参数，因此这里自实现检测。
 * - 只在触点 ≥ 2 时于 [PointerEventPass.Initial] 阶段消费事件：
 *   本 Modifier 位于手势层**之前**（父级），Initial 阶段先于子级执行，
 *   消费后子级拖动检测即被取消；单指时完全不消费，单击/双击/长按/拖动全部照常。
 */
@Composable
fun Modifier.pinchZoom(
    enabled: Boolean,
    onTransform: (zoomChange: Float, panChange: Offset) -> Unit
): Modifier {
    if (!enabled) return this
    val latestOnTransform by rememberUpdatedState(onTransform)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                // 单指不接管：留给下层的单击 / 双击 / 长按 / 亮度音量 / 横滑 seek
                if (event.changes.count { it.pressed } >= 2) {
                    val zoomChange = event.calculateZoom()
                    val panChange = event.calculatePan()
                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        latestOnTransform(zoomChange, panChange)
                    }
                    event.changes.forEach { if (it.pressed) it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

private fun zoneOf(x: Float, width: Float): GestureZone {
    val ratio = (x / width).coerceIn(0f, 1f)
    return when {
        ratio < 0.4f -> GestureZone.LEFT
        ratio > 0.6f -> GestureZone.RIGHT
        else -> GestureZone.CENTER
    }
}
