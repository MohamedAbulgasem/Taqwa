package world.taqwa.app.feature.settings

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The Widgets screen's pictures draw a widget in the face the real widget has on this phone (spec
 * rules 7 to 9): the app's own face where the widget draws it (the iPhone's widgets), the system
 * face where it does not (the Android prayer-times widget, whose launcher-side `TextView` cannot
 * load the app's font).
 */
class WidgetFaceTest {

    private val manrope = FontFamily.Serif // any family that is not the default stands for Manrope

    @Test
    fun aWidgetThatDrawsTheAppFontIsPicturedInIt() {
        assertEquals(manrope, widgetPictureFamily(widgetDrawsAppFont = true, latinFamily = manrope))
    }

    @Test
    fun aWidgetThatDoesNotIsPicturedInTheSystemFace() {
        assertEquals(FontFamily.Default, widgetPictureFamily(widgetDrawsAppFont = false, latinFamily = manrope))
    }

    @Test
    fun aNonLatinInterfaceHasNoFamilyToGive() {
        assertNull(widgetPictureFamily(widgetDrawsAppFont = true, latinFamily = null))
    }

    @Test
    fun theStyleKeepsEverythingButItsFamily() {
        val style = TextStyle(
            fontFamily = manrope,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.02).em,
            fontFeatureSettings = "tnum",
        )
        assertEquals(style, widgetPictureStyle(style, widgetDrawsAppFont = true))
        assertEquals(style.copy(fontFamily = FontFamily.Default), widgetPictureStyle(style, widgetDrawsAppFont = false))
    }

    @Test
    fun anArabicUrduOrBengaliInterfaceIsLeftAsItWas() {
        // Its TaqwaText styles name no family: the platform's own face draws them on both phones.
        val style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold)
        assertEquals(style, widgetPictureStyle(style, widgetDrawsAppFont = true))
        assertEquals(style, widgetPictureStyle(style, widgetDrawsAppFont = false))
    }
}
