package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

const val MAX_SKILL_LEVEL = 10

sealed interface SkillLevel {
    /** The level label is empty. */
    data object Locked : SkillLevel

    /** OCR found text, but no level in it. */
    data object Unreadable : SkillLevel

    data class Known(val level: Int) : SkillLevel
}

/**
 * Reads the "Lv. N/10" label under a skill on the Skill Enhancement screen.
 */
@ScriptScope
class SkillLevelReader @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {

    /**
     * Reads the level of one skill from the current screen.
     *
     * @param skillNumber 1, 2 or 3
     */
    fun read(skillNumber: Int): SkillLevel {
        val hasFormBar = images[Images.SkillFormChange] in locations.skill.formChangeButtonRegion
        val region = locations.skill.skillLevelRegion(skillNumber, hasFormBar)

        val level = parseSkillLevel(region.detectText(upscale = true))
        if (level != SkillLevel.Unreadable || locations.skill.gameServer !is GameServer.Cn) {
            return level
        }

        // The same CN level can read as "4 S/10" or "Sh S10" depending on the slot.
        // Thinner strokes separate the slash from the 1 on 720p MediaProjection frames.
        val label = region.detectText(upscale = true, threshold = CN_RECHECK_THRESHOLD).trim()
        val fraction = completeLevel.find(label)?.groupValues?.get(1) ?: return SkillLevel.Unreadable

        // A numeric crop by itself can misread 1/10 as 4/10. Require the full fraction to agree.
        val digits = locations.skill.cnSkillLevelDigitsRegion(skillNumber, hasFormBar)
        val numericText = digits.detectText(upscale = true, threshold = CN_RECHECK_THRESHOLD).trim()
        return if (numericText == fraction) parseSkillLevel(fraction) else SkillLevel.Unreadable
    }
}

private const val CN_RECHECK_THRESHOLD = 0.3
private val completeLevel = Regex("""(?:^|\s)((?:[1-9]|10)/10)$""")
private val levelBeforeSlash = Regex("""(\d+)\s*/""")

/**
 * Extracts N from OCR text of a "Lv. N/10" label.
 *
 * Only the number in front of the slash counts. Without a slash the text is unreadable rather
 * than guessed at, since OCR turns the label prefix into stray digits, e.g. "4 9N0" for CN's
 * "等级 9/10".
 */
fun parseSkillLevel(text: String): SkillLevel {
    if (text.isBlank()) {
        return SkillLevel.Locked
    }

    // OCR confuses these letters with digits
    val cleaned = text.replace('O', '0').replace('o', '0')

    val number = levelBeforeSlash.find(cleaned)?.groupValues?.get(1)
    val level = number?.toIntOrNull()?.takeIf { it in 1..MAX_SKILL_LEVEL }
        ?: return SkillLevel.Unreadable

    return SkillLevel.Known(level)
}
