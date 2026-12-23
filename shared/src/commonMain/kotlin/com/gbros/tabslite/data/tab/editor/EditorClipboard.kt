package com.gbros.tabslite.data.tab.editor

/** The chords of the text copied last, which every tab editor in the app shares: the system's clipboard only gets the text */
class EditorClipboard {
    /** The text copied or cut last, or null if it had no chords */
    var copied: CopiedText? = null
}
