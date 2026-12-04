package com.suhel.llamabro.demo.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.suhel.llamabro.demo.designsystem.components.BarsVeilInstead
import com.suhel.llamabro.demo.designsystem.components.BottomBar
import com.suhel.llamabro.demo.designsystem.components.GlassFillsInstead
import com.suhel.llamabro.demo.designsystem.components.GlassPreview
import com.suhel.llamabro.demo.designsystem.components.GroupScope
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote
import com.suhel.llamabro.demo.designsystem.components.SegmentedSwitch
import com.suhel.llamabro.demo.designsystem.components.SliderRow
import com.suhel.llamabro.demo.designsystem.theme.BarGlass
import com.suhel.llamabro.demo.designsystem.theme.GlassPress
import com.suhel.llamabro.demo.designsystem.theme.GlassStyle
import com.suhel.llamabro.demo.designsystem.theme.GlassTheme
import com.suhel.llamabro.demo.designsystem.theme.GlassTier
import com.suhel.llamabro.demo.designsystem.theme.LocalGlass
import com.suhel.llamabro.demo.designsystem.theme.LocalGlassTier
import com.suhel.llamabro.demo.designsystem.theme.animationsDisabled
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun GlassScreen(onChange: (GlassTheme?) -> Unit, onBack: () -> Unit) {
    val glass = LocalGlass.current
    val context = LocalContext.current
    SettingsPage(
        "液态玻璃",
        onBack,
        Modifier.testTag("glass_settings"),
        bottomBar = { BottomBar { GlassPreview() } },
    ) {
        Notice("松手后立即在全应用生效并自动保存。向下滚动即可在下方预览条中查看效果。")
        if (LocalGlassTier.current == GlassTier.Light) {
            Notice(
                "本机采用轻量玻璃渲染以保持滚动流畅：顶/底栏采用轻量模糊（自动），芯片与面板不单独渲染模糊。",
            )
        }
        Section("栏位玻璃渲染方式") {
            val choices = listOf(null, false, true)
            SegmentedSwitch(
                listOf("自动", "各自独立", "由栏位统一绘制"),
                choices.indexOf(glass.mergedLens),
                { onChange(glass.copy(mergedLens = choices[it])) },
                Modifier.fillMaxWidth().testTag("glass_merged"),
            )
        }
        Section(
            "按压交互：玻璃对触控的反馈",
            action = "重置".takeIf { glass.press != GlassPress.Default },
            onAction = { onChange(glass.copy(press = GlassPress.Default)) },
        ) {
            SectionNote(
                if (animationsDisabled()) {
                    "当前系统已关闭动画效果，按压玻璃仅点亮高光，不会膨胀或形变。"
                } else {
                    "按住并拖动下方的示例按钮或面板：它会轻微膨胀、在指尖处点亮高光并随拖动拉伸，松手后回弹。"
                },
            )
            GroupedList { pressSliders(glass.press) { onChange(glass.copy(press = it)) } }
        }
        Section("芯片：图标按钮与标题栏") {
            GroupedList { styleSliders("chip", glass.chip) { onChange(glass.copy(chip = it)) } }
        }
        Section("面板：输入框、选项卡与悬浮按钮") {
            GroupedList { styleSliders("panel", glass.panel) { onChange(glass.copy(panel = it)) } }
        }
        if (!GlassFillsInstead && LocalGlassTier.current == GlassTier.Full) {
            Section("底部弹窗面板") {
                GroupedList { styleSliders("sheet", glass.sheet) { onChange(glass.copy(sheet = it)) } }
            }
        }
        Section("顶栏与底栏模糊") {
            GroupedList { barSliders(glass.bar) { onChange(glass.copy(bar = it)) } }
        }
        Section("参数值") {
            GroupedList {
                row {
                    ListRow("复制参数代码", subtitle = "复制为 Kotlin 代码形式的参数配置", onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Glass", describe(glass)))
                    })
                }
                row { ListRow("恢复默认设置", onClick = { onChange(null) }) }
            }
        }
    }
}

private fun GroupScope.styleSliders(kind: String, style: GlassStyle, onChange: (GlassStyle) -> Unit) {
    dp("$kind-bezel", "边缘宽度", style.bezel, MAX_EDGE) { onChange(style.copy(bezel = it)) }
    dp("$kind-refraction", "折射强度", style.refraction, MAX_BEND) { onChange(style.copy(refraction = it)) }
    share("$kind-dispersion", "色散程度", style.dispersion, MAX_SPLIT) { onChange(style.copy(dispersion = it)) }
    dp("$kind-blur", "模糊半径", style.blur, MAX_BLUR) { onChange(style.copy(blur = it)) }
    share("$kind-veil", "背景遮罩浓度", style.veil) { onChange(style.copy(veil = it)) }
    share("$kind-dome", "中心凸起感", style.dome) { onChange(style.copy(dome = it)) }
    share("$kind-vibrancy", "色彩鲜艳度", style.vibrancy) { onChange(style.copy(vibrancy = it)) }
    share("$kind-rim-light", "边缘高光强度", style.rimLight) { onChange(style.copy(rimLight = it)) }
    dp("$kind-rim", "高光边宽", style.rim, MAX_RIM, step = HALF) { onChange(style.copy(rim = it)) }
    if (GlassFillsInstead) {
        share("$kind-bare", "无透镜时填充浓度", style.bareVeil) {
            onChange(style.copy(bareVeil = it))
        }
    }
}

private fun GroupScope.barSliders(bar: BarGlass, onChange: (BarGlass) -> Unit) {
    dp("bar-blur", "模糊半径", bar.blur, MAX_BAR_BLUR) { onChange(bar.copy(blur = it)) }
    dp("bar-dispersion", "色散程度", bar.dispersion, MAX_BAR_SPLIT) { onChange(bar.copy(dispersion = it)) }
    share("bar-veil", "遮罩浓度", bar.veil) { onChange(bar.copy(veil = it)) }
    if (BarsVeilInstead) share("bar-bare", "无模糊时遮罩浓度", bar.bareVeil) { onChange(bar.copy(bareVeil = it)) }
    dp("bar-fade", "渐变过渡宽度", bar.fade, MAX_FADE) { onChange(bar.copy(fade = it)) }
    share("bar-hold", "完全模糊占比", bar.hold) { onChange(bar.copy(hold = it)) }
    share("bar-softness", "渐变柔和度", bar.softness) { onChange(bar.copy(softness = it)) }
}

private fun GroupScope.pressSliders(press: GlassPress, onChange: (GlassPress) -> Unit) {
    share("press-swell", "膨胀幅度", press.swell - 1f, MAX_SWELL) { onChange(press.copy(swell = 1f + it)) }
    share("press-light", "指尖高光亮度", press.light) { onChange(press.copy(light = it)) }
    dp("press-reach", "高光扩散半径", press.reach, MAX_REACH) { onChange(press.copy(reach = it)) }
    share("press-bend", "额外折射", press.bend, MAX_PRESS_BEND) { onChange(press.copy(bend = it)) }
    dp("press-pull", "拖动跟随位移", press.pull, MAX_PULL) { onChange(press.copy(pull = it)) }
    share("press-stretch", "拖动拉伸幅度", press.stretch, MAX_STRETCH) { onChange(press.copy(stretch = it)) }
    dp("press-resistance", "半拉伸所需拖动距离", press.resistance, MAX_RESISTANCE) {
        onChange(press.copy(resistance = it))
    }
}

private fun GroupScope.dp(
    key: String,
    title: String,
    value: Dp,
    max: Float,
    step: Float = 1f,
    onChange: (Dp) -> Unit,
) {
    slider(key, title, value.value, max, step, { "${trim(it)} dp" }) { onChange(it.dp) }
}

private fun GroupScope.share(
    key: String,
    title: String,
    value: Float,
    max: Float = 1f,
    onChange: (Float) -> Unit,
) {
    slider(key, title, value, max, HUNDREDTH, { String.format(Locale.ROOT, "%.2f", it) }, onChange)
}

private fun GroupScope.slider(
    key: String,
    title: String,
    value: Float,
    max: Float,
    step: Float,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
) {
    row(key = key) {
        SliderRow(
            title,
            value.coerceIn(0f, max),
            format,
            0f..max,
            steps = (max / step).roundToInt() - 1,
            onValueChange = { onChange((it / step).roundToInt() * step) },
            Modifier.testTag("glass_$key"),
        )
    }
}

private fun trim(value: Float): String = if (value % 1f == 0f) value.roundToInt().toString() else value.toString()

internal fun describe(glass: GlassTheme): String {
    fun style(s: GlassStyle) =
        "GlassStyle(bezel = ${trim(s.bezel.value)}.dp, refraction = ${trim(s.refraction.value)}.dp, " +
            "dispersion = ${s.dispersion}f, blur = ${trim(s.blur.value)}.dp, veil = ${s.veil}f, " +
            "rimLight = ${s.rimLight}f, rim = ${trim(s.rim.value)}.dp, bareVeil = ${s.bareVeil}f, dome = ${s.dome}f, " +
            "vibrancy = ${s.vibrancy}f)"
    val b = glass.bar
    val p = glass.press
    return "mergedLens = ${glass.mergedLens}\n" +
        "chip = ${style(glass.chip)}\n" +
        "panel = ${style(glass.panel)}\n" +
        "sheet = ${style(glass.sheet)}\n" +
        "bar = BarGlass(blur = ${trim(b.blur.value)}.dp, dispersion = ${trim(b.dispersion.value)}.dp, " +
        "veil = ${b.veil}f, bareVeil = ${b.bareVeil}f, fade = ${trim(b.fade.value)}.dp, hold = ${b.hold}f, " +
        "softness = ${b.softness}f)\n" +
        "press = GlassPress(swell = ${p.swell}f, light = ${p.light}f, reach = ${trim(p.reach.value)}.dp, " +
        "bend = ${p.bend}f, pull = ${trim(p.pull.value)}.dp, stretch = ${p.stretch}f, " +
        "resistance = ${trim(p.resistance.value)}.dp)"
}

private const val MAX_EDGE = 24f
private const val MAX_BEND = 32f
private const val MAX_SPLIT = 2f
private const val MAX_BLUR = 32f
private const val MAX_RIM = 4f
private const val MAX_BAR_BLUR = 48f
private const val MAX_BAR_SPLIT = 20f
private const val MAX_FADE = 64f
private const val MAX_SWELL = 0.25f
private const val MAX_PULL = 16f
private const val MAX_RESISTANCE = 160f
private const val MAX_STRETCH = 0.3f
private const val MAX_REACH = 96f
private const val MAX_PRESS_BEND = 2f
private const val HALF = 0.5f
private const val HUNDREDTH = 0.01f
