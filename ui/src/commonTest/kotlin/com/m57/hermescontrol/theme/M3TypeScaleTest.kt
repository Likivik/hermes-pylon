package com.m57.hermescontrol.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The whole scale must equal the Material 3 spec.
 *
 * These numbers are copied from the spec, not from this code base, deliberately: a test that reads
 * its expectations from the code it checks agrees with any drift. If the theme changes, this fails
 * and the change has to be argued.
 *
 * Two deviations were removed by decision — `bodySmall` 13 → 12 and `labelSmall` 12 → 11 — against
 * comments that argued one step above spec read better on a phone. If a future change wants that
 * back, it changes this test first.
 */
@OptIn(ExperimentalTestApi::class)
class M3TypeScaleTest {
    @Test
    fun the_scale_matches_the_material_3_spec() =
        runComposeUiTest {
            var type: Typography? = null
            setContent { type = pylonTypography() }
            val t = requireNotNull(type)

            assertEquals(57.sp to 64.sp, t.displayLarge.fontSize to t.displayLarge.lineHeight)
            assertEquals(45.sp to 52.sp, t.displayMedium.fontSize to t.displayMedium.lineHeight)
            assertEquals(36.sp to 44.sp, t.displaySmall.fontSize to t.displaySmall.lineHeight)

            assertEquals(32.sp to 40.sp, t.headlineLarge.fontSize to t.headlineLarge.lineHeight)
            assertEquals(28.sp to 36.sp, t.headlineMedium.fontSize to t.headlineMedium.lineHeight)
            assertEquals(24.sp to 32.sp, t.headlineSmall.fontSize to t.headlineSmall.lineHeight)

            assertEquals(22.sp to 28.sp, t.titleLarge.fontSize to t.titleLarge.lineHeight)
            assertEquals(16.sp to 24.sp, t.titleMedium.fontSize to t.titleMedium.lineHeight)
            assertEquals(14.sp to 20.sp, t.titleSmall.fontSize to t.titleSmall.lineHeight)

            assertEquals(16.sp to 24.sp, t.bodyLarge.fontSize to t.bodyLarge.lineHeight)
            assertEquals(14.sp to 20.sp, t.bodyMedium.fontSize to t.bodyMedium.lineHeight)
            assertEquals(12.sp to 16.sp, t.bodySmall.fontSize to t.bodySmall.lineHeight)

            assertEquals(14.sp to 20.sp, t.labelLarge.fontSize to t.labelLarge.lineHeight)
            assertEquals(12.sp to 16.sp, t.labelMedium.fontSize to t.labelMedium.lineHeight)
            assertEquals(11.sp to 16.sp, t.labelSmall.fontSize to t.labelSmall.lineHeight)
        }
}
