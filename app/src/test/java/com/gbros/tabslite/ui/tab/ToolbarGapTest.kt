package com.gbros.tabslite.ui.tab

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where the toolbar's buttons go around a camera cutout, by its distance from the toolbar's end */
class ToolbarGapTest {
    @Test
    fun buttonsGoOnBothSidesOfACameraInTheMiddle() {
        // 3 buttons take 148 dp with the padding, and the 2 others start past the camera
        assertEquals(ToolbarGap(buttonsAfter = 3, width = 65.dp), toolbarGap(5, toolbarWidth = 376.dp, cutoutNear = 163.dp, cutoutFar = 213.dp))
    }

    @Test
    fun buttonsThatEndBeforeTheCameraStayTogether() {
        assertEquals(ToolbarGap(buttonsAfter = 3, width = 0.dp), toolbarGap(3, toolbarWidth = 376.dp, cutoutNear = 163.dp, cutoutFar = 213.dp))
    }

    @Test
    fun buttonsAllGoBeforeACameraInTheEndCorner() {
        assertEquals(ToolbarGap(buttonsAfter = 0, width = 46.dp), toolbarGap(5, toolbarWidth = 376.dp, cutoutNear = 10.dp, cutoutFar = 50.dp))
    }

    @Test
    fun theToolbarStaysBelowACutoutThatLeavesNoRoom() {
        // a wide notch, and a camera over the Back button
        assertNull(toolbarGap(5, toolbarWidth = 376.dp, cutoutNear = 90.dp, cutoutFar = 290.dp))
        assertNull(toolbarGap(5, toolbarWidth = 376.dp, cutoutNear = 330.dp, cutoutFar = 370.dp))
    }
}
