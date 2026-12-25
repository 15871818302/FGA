package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.locations.ScriptAreaTransforms
import io.github.fate_grand_automata.scripts.locations.SkillLocations
import io.github.fate_grand_automata.scripts.modules.SkillLevel
import io.github.fate_grand_automata.scripts.modules.SkillLevelReader
import io.github.lib_automata.Location
import io.github.lib_automata.RealScale
import io.github.lib_automata.Region
import io.github.lib_automata.Size
import io.mockk.every
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertEquals

class SkillLevelReaderTest {
    private fun read(
        label: String,
        digits: String,
        recheckedLabel: String = "4 5/10",
        server: GameServer = GameServer.Cn,
    ): SkillLevel {
        val area = FgoGameAreaManager(Size(2400, 1080)) { Location() }
        val transforms = ScriptAreaTransforms(
            mockk { every { gameServer } returns server },
            RealScale(area),
            area,
            mockk { every { canLongSwipe } returns false },
        )
        val skill = SkillLocations(transforms)
        val api = mockk<IFgoAutomataApi>(relaxed = true)
        with(api) {
            every { locations.skill } returns skill
            val fullLabel = Region(1400, 545, 276, 56)
            every { fullLabel.detectText(upscale = true) } returns label
            every { fullLabel.detectText(upscale = true, threshold = 0.3) } returns recheckedLabel
            val numericCrop = Region(1504, 545, 172, 56)
            // MediaProjection frame from a Xiaomi 15 Pro at the default cutoff.
            every { numericCrop.detectText(upscale = true) } returns "S/N0"
            every { numericCrop.detectText(upscale = true, threshold = 0.3) } returns digits
        }
        return SkillLevelReader(api).read(1)
    }

    @Test
    fun recoversLevelFiveWhenTheNumericCropConfirmsIt() {
        // CN "等级 5/10" after the fourth enhancement on a Xiaomi 15 Pro.
        assertEquals(SkillLevel.Known(5), read("4 S/10", "5/10"))
    }

    @Test
    fun recoversMissingSlashOnlyWhenBothNewReadsAgree() {
        // The second skill on the same phone read "Sh S10" on three consecutive frames.
        assertEquals(SkillLevel.Known(5), read("Sh S10", "5/10", "4B 5/10"))
        assertEquals(SkillLevel.Unreadable, read("Sh S10", "5/10", "4B 6/10"))
        assertEquals(SkillLevel.Unreadable, read("Sh S10", "5/10", "Sh S10"))
        assertEquals(SkillLevel.Unreadable, read("Sh S10", "5/10", "4B 5/10", GameServer.En.Original))
    }

    @Test
    fun requiresACompleteLevelInBothCrops() {
        assertEquals(SkillLevel.Known(9), read("4 9N0", "9/10", "45 9/10"))
        assertEquals(SkillLevel.Unreadable, read("4 9N0", "9/1", "45 9/1"))
        assertEquals(SkillLevel.Unreadable, read("4 9N0", "9/10", "49/10"))
        assertEquals(SkillLevel.Unreadable, read("4 9N0", "0/10", "0/10"))
    }

    @Test
    fun neverGuessesFiveWhenTheNumericCropDisagrees() {
        assertEquals(SkillLevel.Unreadable, read("4 S/10", "4/10"))
        assertEquals(SkillLevel.Unreadable, read("4 S/10", "S/N0"))
        assertEquals(SkillLevel.Unreadable, read("4 S/10", ""))
        assertEquals(SkillLevel.Unreadable, read("4 9N0", "5/10", "45 9/10"))
    }

    @Test
    fun keepsReadableAndLockedLevelsEvenIfTheCropIsMisleading() {
        assertEquals(SkillLevel.Known(1), read("4 1/10", "4/10"))
        assertEquals(SkillLevel.Locked, read("", "5/10"))
    }
}
