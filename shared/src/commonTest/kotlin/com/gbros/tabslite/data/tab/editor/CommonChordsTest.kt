package com.gbros.tabslite.data.tab.editor

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tests of [CommonChords] */
class CommonChordsTest {
    @Test
    fun allIsEveryRootInEachKindInOrder() {
        assertEquals(CommonChords.ROOTS.size * CommonChords.KINDS.size, CommonChords.ALL.size)
        assertEquals("C", CommonChords.ALL.first())
        assertEquals("Ab" + "aug", CommonChords.ALL.last())
        assertEquals(CommonChords.ALL.size, CommonChords.ALL.toSet().size)
    }
}
