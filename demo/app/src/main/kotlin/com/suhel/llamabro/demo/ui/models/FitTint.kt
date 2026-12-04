package com.suhel.llamabro.demo.ui.models

import com.suhel.llamabro.demo.designsystem.components.FitLevel
import com.suhel.llamabro.demo.models.FitLabel

/** The word a fit label shows (demo design §8.6). */
fun FitLabel.text(): String =
    when (this) {
        FitLabel.RunsGreat -> "运行流畅"
        FitLabel.RunsWell -> "可较好运行"
        FitLabel.SlowHere -> "运行较慢"
        FitLabel.TooBig -> "超出内存限制"
    }

/** The pace figure a row shows for this label. */
fun FitLabel.level(): FitLevel =
    when (this) {
        FitLabel.RunsGreat -> FitLevel.Great
        FitLabel.RunsWell -> FitLevel.Well
        FitLabel.SlowHere -> FitLevel.Slow
        FitLabel.TooBig -> FitLevel.TooBig
    }
