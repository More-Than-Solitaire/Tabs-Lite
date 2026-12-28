package com.gbros.tabslite.data

/** How many columns a song is shown in where there's room beside each other for them ([most] at most), or [Auto] for as many as suit it */
enum class SongColumns(val most: Int) {
    One(1),
    Two(2),
    Three(3),
    Auto(3),
}
