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

    @Test fun uncertainLiveEditsKeepOnlyObservedStatesAndPutEmptyFallbackLast() {
        val partial = reconcileLiveText(listOf("猫a", "猫b", "猫"), "猫c")!!
        assertEquals("a", partial.previous)
        assertEquals(listOf("b", ""), partial.alternatives)
        assertEquals("c", partial.typed)

        val deletedThenTyped = reconcileLiveText(listOf("你", ""), "新")!!
        assertEquals("你", deletedThenTyped.previous)
        assertEquals(listOf(""), deletedThenTyped.alternatives)
        assertEquals("新", deletedThenTyped.typed)
    }

    @Test fun repeatedHanCandidatesBackOffAnOverlappingCommonPrefix() {
        val doubled = reconcileLiveText(listOf("谢谢", "谢"), "谢了")!!
        assertEquals("谢谢", doubled.previous)
        assertEquals(listOf("谢"), doubled.alternatives)
        assertEquals("谢了", doubled.typed)

        val repeated = reconcileLiveText(listOf("你", "你你"), "你你好")!!
        assertEquals("你你", repeated.previous)
        assertEquals(listOf("你"), repeated.alternatives)
        assertEquals("你你好", repeated.typed)
    }

    @Test fun overlappingRepeatedHanCandidatesBackOffUntilTheirSuffixesAreDistinct() {
        val doubled = reconcileLiveText(listOf("谢谢", "谢谢谢"), "谢谢谢了")!!
        assertEquals("谢谢谢", doubled.previous)
        assertEquals(listOf("谢谢"), doubled.alternatives)
        assertEquals("谢谢谢了", doubled.typed)

        val prefixed = reconcileLiveText(listOf("B谢谢", "B谢谢谢"), "B谢谢谢了")!!
        assertEquals("B谢谢谢", prefixed.previous)
        assertEquals(listOf("B谢谢"), prefixed.alternatives)
        assertEquals("B谢谢谢了", prefixed.typed)
    }
}
