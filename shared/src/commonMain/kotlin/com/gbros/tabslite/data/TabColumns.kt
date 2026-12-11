package com.gbros.tabslite.data

/**
 * How many columns a tab is shown in on a wide screen, such as a tablet on a music stand
 */
enum class TabColumns {
    /**
     * Two columns on a wide landscape screen, one otherwise
     */
    Auto,

    /**
     * Always one column
     */
    One,

    /**
     * Two columns whenever the screen is wide enough for them
     */
    Two;

    /**
     * How many columns to show a tab in, in a window [widthDp] wide and [heightDp] tall. Phone-sized
     * windows (including a phone in landscape, which is wide but short) always get one column,
     * whatever the setting.
     */
    fun count(widthDp: Float, heightDp: Float): Int = when {
        heightDp < MIN_TWO_COLUMN_HEIGHT_DP -> 1
        else -> when (this) {
            One -> 1
            Two -> if (widthDp >= MIN_TWO_COLUMN_WIDTH_DP) 2 else 1
            Auto -> if (widthDp >= AUTO_TWO_COLUMN_WIDTH_DP && widthDp > heightDp) 2 else 1
        }
    }

    companion object {
        /**
         * The narrowest window that two columns are shown in when the user asks for them: a small
         * tablet or an unfolded phone (Material's medium width)
         */
        const val MIN_TWO_COLUMN_WIDTH_DP = 600f

        /**
         * The narrowest landscape window [Auto] shows two columns in: a tablet in landscape
         * (Material's expanded width)
         */
        const val AUTO_TWO_COLUMN_WIDTH_DP = 840f

        /**
         * The shortest window two columns are shown in: shorter is a phone in landscape
         * (Material's compact height), where a column would only show a few lines
         */
        const val MIN_TWO_COLUMN_HEIGHT_DP = 480f
    }
}
