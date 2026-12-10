package dev.tvremote.focused

import dev.tvremote.phone.remote.reconcileLiveText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusedTextPolicyTest {
    @Test fun onlyAndroid9StandardEditTextCanTreatAnUnreportedEmptyValueAsEmpty() {
        assertEquals("", FocusedTextPolicy.readText(28, "android.widget.EditText", false, null, 1))
        assertNull(FocusedTextPolicy.readText(28, "android.webkit.WebView", false, null, 1))
        assertNull(FocusedTextPolicy.readText(28, "vendor.SearchField", false, null, 1))
        assertNull(FocusedTextPolicy.readText(28, "android.widget.EditText", false, null, 129))
        assertNull(FocusedTextPolicy.readText(29, "android.widget.EditText", false, null, 1))
    }

    @Test fun manualHanSendCanStartInAnEmptyAndroid9FieldWithoutHint() {
        val current = FocusedTextPolicy.readText(28, "android.widget.EditText", false, null, 1)
        assertEquals("你好ABC123", SelectionEdit.apply(current, -1, -1, "", "你好ABC123")?.value)
        assertEquals("前缀你好后缀", SelectionEdit.apply("前缀后缀", 2, 2, "", "你好")?.value)
    }

    @Test fun hintAndEmptyReadbackConfirmOnlyAnEmptyExpectedValue() {
        assertTrue(FocusedTextPolicy.matches(28, "android.widget.EditText", true, "Search", 1, ""))
        assertTrue(FocusedTextPolicy.matches(28, "android.widget.EditText", false, null, 1, ""))
        assertTrue(FocusedTextPolicy.matches(28, "android.widget.EditText", false, "", 1, ""))
        assertFalse(FocusedTextPolicy.matches(28, "android.widget.EditText", true, "Search", 1, "你"))
        assertFalse(FocusedTextPolicy.matches(28, "android.widget.EditText", false, null, 1, "你"))
        assertTrue(FocusedTextPolicy.matches(28, "android.widget.EditText", false, "你", 1, "你"))
    }

    @Test fun candidateSuffixesReconcileActualTvTextWithoutDuplicatingOrLeavingDeletedText() {
        val replacing = SelectionEdit.apply("前缀你好", 4, 4, "好", listOf(""), "们")
        assertEquals("前缀你们", replacing!!.value)

        val deleteBeforeReinsert = SelectionEdit.apply("你", 1, 1, "你", listOf(""), "新")
        assertEquals("新", deleteBeforeReinsert!!.value)

        val alreadyApplied = SelectionEdit.apply("前缀你", 3, 3, "你", listOf(""), "你")
        assertEquals("前缀你", alreadyApplied!!.value)
    }

    @Test fun unrelatedTvTextDoesNotMatchAReconciliationCandidate() {
        assertNull(SelectionEdit.apply("外部文字", 4, 4, "旧", listOf("新"), "目标"))
    }

    @Test fun overlappingHanCandidatesReconcileEitherActualTvValueWithoutLosingThePrefix() {
        val doubled = reconcileLiveText(listOf("谢谢", "谢"), "谢了")!!
        assertEquals("谢了", applyAtEnd("谢", doubled.previous, doubled.alternatives, doubled.typed))
        assertEquals("谢了", applyAtEnd("谢谢", doubled.previous, doubled.alternatives, doubled.typed))

        val repeated = reconcileLiveText(listOf("你", "你你"), "你你好")!!
        assertEquals("你你好", applyAtEnd("你", repeated.previous, repeated.alternatives, repeated.typed))
        assertEquals("你你好", applyAtEnd("你你", repeated.previous, repeated.alternatives, repeated.typed))
    }

    @Test fun multiCharacterCandidateSuffixesCannotConsumeARepeatedHanPrefix() {
        val doubled = reconcileLiveText(listOf("谢谢", "谢谢谢"), "谢谢谢了")!!
        assertEquals("谢谢谢了", applyAtEnd("谢谢", doubled.previous, doubled.alternatives, doubled.typed))
        assertEquals("谢谢谢了", applyAtEnd("谢谢谢", doubled.previous, doubled.alternatives, doubled.typed))

        val prefixed = reconcileLiveText(listOf("B谢谢", "B谢谢谢"), "B谢谢谢了")!!
        assertEquals("B谢谢谢了", applyAtEnd("B谢谢", prefixed.previous, prefixed.alternatives, prefixed.typed))
        assertEquals("B谢谢谢了", applyAtEnd("B谢谢谢", prefixed.previous, prefixed.alternatives, prefixed.typed))
    }

    private fun applyAtEnd(current: String, previous: String, alternatives: List<String>, typed: String): String? =
        SelectionEdit.apply(current, current.length, current.length, previous, alternatives, typed)?.value
}
