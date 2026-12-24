package com.gbros.tabslite.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.gbros.tabslite.R
import com.gbros.tabslite.data.tab.TabType
import com.gbros.tabslite.ui.create.NewTabKind
import com.gbros.tabslite.ui.theme.AppTheme

/** The name of this kind of tab, as shown to the user */
@Composable
fun TabType.label(): String = stringResource(
    when (this) {
        TabType.Chords -> R.string.tab_type_chords
        TabType.Tabs -> R.string.tab_type_tabs
        TabType.Ukulele -> R.string.tab_type_ukulele
        TabType.Bass -> R.string.tab_type_bass
        TabType.Drums -> R.string.tab_type_drums
    }
)

/** What a new tab is, as its chip and the review sheet show it */
@Composable
fun NewTabKind.label(): String = stringResource(
    when (this) {
        NewTabKind.Chords -> R.string.tab_type_chords
        NewTabKind.GuitarTabs -> R.string.create_tab_kind_guitar_tabs
        NewTabKind.SevenStringGuitarTabs -> R.string.create_tab_kind_seven_string_guitar_tabs
        NewTabKind.BassTabs -> R.string.create_tab_kind_bass_tabs
        NewTabKind.UkuleleTabs -> R.string.create_tab_kind_ukulele_tabs
        NewTabKind.BanjoTabs -> R.string.create_tab_kind_banjo_tabs
        NewTabKind.TenorBanjoTabs -> R.string.create_tab_kind_tenor_banjo_tabs
        NewTabKind.DrumTabs -> R.string.create_tab_kind_drum_tabs
    }
)

/** The name of a tab's kind, with its instrument if that has no type of its own ("Banjo tabs") */
@Composable
fun tabKindLabel(type: TabType, instrumentId: String): String {
    val kind = NewTabKind.of(type, instrumentId)
    return if (type == TabType.Tabs && kind != NewTabKind.GuitarTabs) kind.label() else type.label()
}

/** A small label, e.g. for the kind of a tab and how many versions of that kind a song has */
@Composable
fun TabTypeBadge(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Preview of [TabTypeBadge] with a kind and count */
@Composable @Preview
private fun TabTypeBadgePreview() {
    AppTheme {
        TabTypeBadge(text = stringResource(R.string.search_result_type_count, TabType.Chords.label(), 6))
    }
}
