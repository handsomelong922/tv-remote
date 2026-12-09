package dev.tvremote.phone.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneTypingTest {
    @Test fun convertsOnlyPunctuation() {
        assertEquals("你好,TV123! (测试)? \"引号\". ...", phoneTypingText("你好，TV123！　（测试）？ “引号”。 …"))
        assertEquals("龘𠀀é🙂Ａ１￥", phoneTypingText("龘𠀀é🙂Ａ１￥"))
        assertEquals("a-1 @ https://a.example/?b=c", phoneTypingText("a-1 @ https://a.example/?b=c"))
    }

    @Test fun convertsCommonImeBracketsAndSymbols() {
        assertEquals("[a]<b>'c';d/e-f_g#h", phoneTypingText("【a】《b》‘c’；d／e—f＿g＃h"))
    }

    @Test fun leavesUnchangedMirroredFieldsAlone() {
        assertEquals("原文，", phoneTypingText("原文，", "原文，"))
        assertEquals("原文，新增?", phoneTypingText("原文，新增？", "原文，"))
        assertEquals("前缀:原文，", phoneTypingText("前缀：原文，", "原文，"))
    }
}
