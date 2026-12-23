package com.gbros.tabslite

/** What kind of device a build runs on, so active users can be counted for each; the website reports `web`. */
enum class AppPlatform(
    /** Its value in the `app_platform` attribute of `app.active` */
    val metricName: String,
) {
    /** Phones, tablets and Chromebooks */
    ANDROID("android"),

    /** Android TV and Google TV */
    ANDROID_TV("android_tv"),

    /** The Amazon Appstore build */
    FIRE_TV("fire_tv"),

    /** iPhone and iPad */
    IOS("ios"),

    /** The tvOS app */
    APPLE_TV("apple_tv"),
}
