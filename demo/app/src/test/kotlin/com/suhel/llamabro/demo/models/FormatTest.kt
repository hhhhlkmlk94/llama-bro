package com.suhel.llamabro.demo.models

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    @Test fun downloadCountFormats() {
        assertEquals("412", Format.downloads(412))
        assertEquals("880k", Format.downloads(880_000))
        assertEquals("1.2M", Format.downloads(1_234_567))
        assertEquals("0", Format.downloads(0))
        assertEquals("1M", Format.downloads(1_000_000))
        assertEquals("1.5k", Format.downloads(1_500))
        assertEquals("12k", Format.downloads(12_345))
    }

    @Test fun timeLeftTextFormats() {
        assertEquals("剩余不到 1 分钟", Format.timeLeftText(20))
        assertEquals("剩余 3 分钟", Format.timeLeftText(180))
    }

    @Test fun downloadTimeFormats() {
        assertEquals("不到 1 分钟", Format.downloadTime(100_000_000))
        assertEquals("不到 1 分钟", Format.downloadTime(479_999_999))
        assertEquals("约 1 分钟", Format.downloadTime(480_000_000))
        assertEquals("约 2 分钟", Format.downloadTime(480_000_001))
        assertEquals("约 3 分钟", Format.downloadTime(1_440_000_000))
        assertEquals("约 6 分钟", Format.downloadTime(2_740_937_888))
    }

    @Test fun sizeInGbHasOneDecimal() {
        assertEquals("2.7 GB", Format.sizeInGb(2_740_937_888))
        assertEquals("0.5 GB", Format.sizeInGb(532_517_120))
        assertEquals("5.7 GB", Format.sizeInGb(5_680_522_464))
        assertEquals("10.0 GB", Format.sizeInGb(10_000_000_000))
    }

    @Test fun timeLeftReadsInSecondsThenMinutes() {
        assertEquals("约 1 秒", Format.timeLeft(0))
        assertEquals("约 40 秒", Format.timeLeft(40))
        assertEquals("约 1 分钟", Format.timeLeft(60))
        assertEquals("约 3 分钟", Format.timeLeft(121))
    }

    @Test fun storageDropsTheDecimalFromTenGigabytes() {
        assertEquals("6.1 GB", Format.storageGb(6_100_000_000))
        assertEquals("120 GB", Format.storageGb(120_000_000_000))
        assertEquals("10 GB", Format.storageGb(10_000_000_000))
    }

    @Test fun arrivedSaysBothNumbersInTheTotalsUnit() {
        // one string, never a flip at 1 GB
        assertEquals("0.0 / 3.4 GB", Format.arrived(45_000_000, 3_400_000_000))
        assertEquals("0.9 / 3.4 GB", Format.arrived(900_000_000, 3_400_000_000))
        assertEquals("1.2 / 3.4 GB", Format.arrived(1_200_000_000, 3_400_000_000))
        assertEquals("35 / 740 MB", Format.arrived(35_000_000, 740_000_000))
        assertEquals("310 / 740 MB", Format.arrived(310_000_000, 740_000_000))
    }
}
