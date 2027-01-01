package com.jinhuan.forhappy

import androidx.compose.ui.unit.dp
import com.jinhuan.forhappy.ui.components.ACCESSIBLE_MIN_TARGET_DP
import com.jinhuan.forhappy.ui.components.DEFAULT_TEXT_FIELD_ERROR_MESSAGE
import com.jinhuan.forhappy.ui.components.clampImagePanOffsets
import com.jinhuan.forhappy.ui.components.formatBellUnreadStateDescription
import com.jinhuan.forhappy.ui.components.formatReactionChipAccessibility
import com.jinhuan.forhappy.ui.components.formatReactionEmojiLabel
import com.jinhuan.forhappy.ui.components.formatTabUnreadStateDescription
import com.jinhuan.forhappy.ui.components.resolveAccessibleHandleHeight
import com.jinhuan.forhappy.ui.components.resolveFloorStepSize
import com.jinhuan.forhappy.ui.components.resolveIconActionTargetSize
import com.jinhuan.forhappy.ui.components.resolveTextFieldErrorMessage
import com.jinhuan.forhappy.ui.components.resolveTrackRatioFromPosition
import com.jinhuan.forhappy.ui.components.stepClampedDp
import com.jinhuan.forhappy.ui.components.stepClampedFloat
import com.jinhuan.forhappy.ui.components.stepClampedInt
import com.jinhuan.forhappy.ui.components.stepImagePanOffsets
import com.jinhuan.forhappy.ui.components.swapAdjacentItem
import com.jinhuan.forhappy.ui.theme.ForHappyDimens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AccessibilitySemanticsTest {
    @Test
    fun `formatTabUnreadStateDescription covers mentions counts dots and idle states`() {
        assertEquals("", formatTabUnreadStateDescription())
        assertEquals("有新动态", formatTabUnreadStateDescription(showDot = true))
        assertEquals("5 条未读", formatTabUnreadStateDescription(badgeCount = 5))
        assertEquals("99+ 条未读", formatTabUnreadStateDescription(badgeCount = 150))
        assertEquals("有 @提及", formatTabUnreadStateDescription(badgeCount = 0, badgeIsMention = true))
        assertEquals("有 @提及，3 条未读", formatTabUnreadStateDescription(badgeCount = 3, badgeIsMention = true))
    }

    @Test
    fun `formatBellUnreadStateDescription announces unread count or empty state`() {
        assertEquals("暂无未读通知", formatBellUnreadStateDescription(0))
        assertEquals("1 条未读通知", formatBellUnreadStateDescription(1))
        assertEquals("99+ 条未读通知", formatBellUnreadStateDescription(120))
    }

    @Test
    fun `formatReactionChipAccessibility formats unicode sticker and +1 reactions with toggle state`() {
        assertEquals("赞同", formatReactionEmojiLabel("+1"))
        assertEquals("表情 distorted face", formatReactionEmojiLabel("ld:distorted_face"))
        assertEquals("❤️", formatReactionEmojiLabel("❤️"))
        assertEquals("表情回应", formatReactionEmojiLabel("   "))

        val (selectedDesc, selectedState) = formatReactionChipAccessibility("❤️", count = 4, mine = true)
        assertEquals("❤️，4 人回应", selectedDesc)
        assertEquals("已回应", selectedState)

        val (unselectedDesc, unselectedState) = formatReactionChipAccessibility("+1", count = 0, mine = false)
        assertEquals("赞同", unselectedDesc)
        assertEquals("未回应", unselectedState)
    }

    @Test
    fun `resolveTextFieldErrorMessage uses explicit errorText or default fallback`() {
        assertEquals(DEFAULT_TEXT_FIELD_ERROR_MESSAGE, resolveTextFieldErrorMessage(null))
        assertEquals(DEFAULT_TEXT_FIELD_ERROR_MESSAGE, resolveTextFieldErrorMessage("   "))
        assertEquals("请输入有效邮箱", resolveTextFieldErrorMessage("  请输入有效邮箱  "))
    }

    @Test
    fun `resolveIconActionTargetSize enforces 48dp default and 24dp WCAG 2_2 minimum floor`() {
        assertEquals(ForHappyDimens.minTouchTarget, resolveIconActionTargetSize(compact = false))
        assertEquals(48.dp, resolveIconActionTargetSize(compact = false))
        assertEquals(28.dp, resolveIconActionTargetSize(compact = true))
        assertEquals(24.dp, resolveIconActionTargetSize(compact = true, minTargetSize = 16.dp))
        assertEquals(24.dp, resolveIconActionTargetSize(compact = false, minTargetSize = 12.dp))
        assertEquals(36.dp, resolveIconActionTargetSize(compact = true, minTargetSize = 36.dp))
    }

    @Test
    fun `resolveAccessibleHandleHeight enforces 24dp minimum touch target floor`() {
        assertEquals(ACCESSIBLE_MIN_TARGET_DP, resolveAccessibleHandleHeight(12.dp))
        assertEquals(24.dp, resolveAccessibleHandleHeight(0.dp))
        assertEquals(24.dp, resolveAccessibleHandleHeight(24.dp))
        assertEquals(32.dp, resolveAccessibleHandleHeight(32.dp))
    }

    @Test
    fun `stepClamped helpers step and clamp Float Dp and Int values safely`() {
        assertEquals(1.5f, stepClampedFloat(1f, 0.5f, 1f, 5f), 0.0001f)
        assertEquals(5f, stepClampedFloat(4.8f, 0.5f, 1f, 5f), 0.0001f)
        assertEquals(1f, stepClampedFloat(1.2f, -0.5f, 1f, 5f), 0.0001f)
        assertEquals(2f, stepClampedFloat(1f, 0.5f, 2f, 1f), 0.0001f)

        assertEquals(200.dp, stepClampedDp(160.dp, 40.dp, 160.dp, 360.dp))
        assertEquals(360.dp, stepClampedDp(340.dp, 40.dp, 160.dp, 360.dp))
        assertEquals(160.dp, stepClampedDp(180.dp, -40.dp, 160.dp, 360.dp))
        assertEquals(160.dp, stepClampedDp(160.dp, 40.dp, 160.dp, 120.dp))

        assertEquals(5, stepClampedInt(0, 5, 0, 20))
        assertEquals(20, stepClampedInt(18, 5, 0, 20))
        assertEquals(0, stepClampedInt(2, -5, 0, 20))
        assertEquals(3, stepClampedInt(1, 2, 3, 1))
    }

    @Test
    fun `resolveTrackRatioFromPosition normalizes tap and drag positions within 0 to 1`() {
        assertEquals(0f, resolveTrackRatioFromPosition(50f, 0f), 0.0001f)
        assertEquals(0f, resolveTrackRatioFromPosition(-10f, 200f), 0.0001f)
        assertEquals(0.5f, resolveTrackRatioFromPosition(100f, 200f), 0.0001f)
        assertEquals(1f, resolveTrackRatioFromPosition(250f, 200f), 0.0001f)
    }

    @Test
    fun `swapAdjacentItem swaps valid neighbors and ignores out-of-bounds moves`() {
        val items = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), swapAdjacentItem(items, 1, -1))
        assertEquals(listOf("a", "c", "b"), swapAdjacentItem(items, 1, 1))
        assertEquals(items, swapAdjacentItem(items, 0, -1))
        assertEquals(items, swapAdjacentItem(items, 2, 1))
        assertEquals(items, swapAdjacentItem(items, 1, 0))
        assertEquals(items, swapAdjacentItem(items, -1, 1))
    }

    @Test
    fun `clampImagePanOffsets and stepImagePanOffsets respect scale bounds`() {
        assertEquals(0f to 0f, clampImagePanOffsets(1f, 120f, -80f, 1000, 800))
        assertEquals(500f to -400f, clampImagePanOffsets(2f, 900f, -900f, 1000, 800))

        // At 1x scale, pan step stays at origin
        assertEquals(0f to 0f, stepImagePanOffsets(1f, 0f, 0f, -1f, 0f, 1000, 800))

        // At 2x scale (maxX = 500, maxY = 400), stepFraction = 0.22 moves by 220px X / 176px Y
        val (x1, y1) = stepImagePanOffsets(2f, 0f, 0f, -1f, 0f, 1000, 800)
        assertEquals(-220f, x1, 0.01f)
        assertEquals(0f, y1, 0.01f)

        val (x2, y2) = stepImagePanOffsets(2f, -450f, 350f, -1f, 1f, 1000, 800)
        assertEquals(-500f, x2, 0.01f)
        assertEquals(400f, y2, 0.01f)
    }

    @Test
    fun `resolveFloorStepSize scales cleanly with thread length`() {
        assertEquals(1, resolveFloorStepSize(1))
        assertEquals(1, resolveFloorStepSize(8))
        assertEquals(3, resolveFloorStepSize(24))
        assertEquals(10, resolveFloorStepSize(200))
    }

    @Test
    fun `UI sources contain zero unroled clickable modifiers and zero sub-24dp direct icon clickables`() {
        val uiRoot =
            listOf(
                File("src/main/kotlin/com/jinhuan/forhappy/ui"),
                File("app/src/main/kotlin/com/jinhuan/forhappy/ui"),
            ).firstOrNull { it.exists() && it.isDirectory }
        if (uiRoot == null) return

        val clickableRegex = Regex("""\.(combinedClickable|clickable)\s*[({]""")
        val sizeRegex = Regex("""\.size\(\s*(\d+(?:\.\d+)?)\.dp\s*\)""")
        val unroledViolations = mutableListOf<String>()
        val undersizedViolations = mutableListOf<String>()

        uiRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val lines = file.readLines()
                lines.forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("import ")) return@forEachIndexed
                    if (clickableRegex.containsMatchIn(line)) {
                        val window = lines.subList(idx, minOf(lines.size, idx + 35)).joinToString("\n")
                        if (!window.contains("Role.")) {
                            unroledViolations += "${file.name}:${idx + 1}: $trimmed"
                        }
                        val prevWindow = lines.subList(maxOf(0, idx - 3), idx + 1).joinToString("\n")
                        val lastSize =
                            sizeRegex
                                .findAll(prevWindow)
                                .lastOrNull()
                                ?.groupValues
                                ?.get(1)
                                ?.toFloatOrNull()
                        if (lastSize != null && lastSize < 24f) {
                            undersizedViolations += "${file.name}:${idx + 1} (${lastSize}dp): $trimmed"
                        }
                    }
                }
            }

        assertTrue(
            "Found unroled clickable/combinedClickable modifiers:\n${unroledViolations.joinToString("\n")}",
            unroledViolations.isEmpty(),
        )
        assertTrue(
            "Found sub-24dp direct clickable controls:\n${undersizedViolations.joinToString("\n")}",
            undersizedViolations.isEmpty(),
        )
    }

    @Test
    fun `UI sources do not expose internal retry protocol copy to end users`() {
        val uiRoot =
            listOf(
                File("src/main/kotlin/com/jinhuan/forhappy/ui"),
                File("app/src/main/kotlin/com/jinhuan/forhappy/ui"),
            ).firstOrNull { it.exists() && it.isDirectory }
        if (uiRoot == null) return

        val leakedCopyViolations = mutableListOf<String>()
        uiRoot
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                file.readLines().forEachIndexed { idx, line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("//") || trimmed.startsWith("import ")) return@forEachIndexed
                    if (line.contains("retry:true", ignoreCase = true)) {
                        leakedCopyViolations += "${file.name}:${idx + 1}: $trimmed"
                    }
                }
            }

        assertTrue(
            "Found internal retry:true protocol copy exposed in UI sources:\n${leakedCopyViolations.joinToString("\n")}",
            leakedCopyViolations.isEmpty(),
        )
    }
}
