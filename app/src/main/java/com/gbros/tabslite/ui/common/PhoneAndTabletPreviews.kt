package com.gbros.tabslite.ui.common

import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview

/**
 * Previews a whole screen on a phone and on a tablet in both orientations. Use it instead of
 * `@Preview` on a screen's preview, so layouts are checked at tablet sizes too.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.ANNOTATION_CLASS, AnnotationTarget.FUNCTION)
@Preview(name = "Phone", group = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Tablet, landscape", group = "Tablet", device = Devices.PIXEL_TABLET, showBackground = true)
@Preview(name = "Tablet, portrait", group = "Tablet", device = TABLET_PORTRAIT, showBackground = true)
annotation class PhoneAndTabletPreviews

/**
 * The Pixel Tablet held upright (`Devices.PIXEL_TABLET` is landscape)
 */
const val TABLET_PORTRAIT = "spec:parent=pixel_tablet,orientation=portrait"
