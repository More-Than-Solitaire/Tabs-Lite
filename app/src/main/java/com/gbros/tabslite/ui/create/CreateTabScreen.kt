package com.gbros.tabslite.ui.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import kotlinx.serialization.Serializable
import com.gbros.tabslite.appContainer
import com.gbros.tabslite.ui.theme.AppTheme
import com.gbros.tabslite.ui.search.SearchSuggestionsUiState
import com.gbros.tabslite.ui.search.TabsSearchBar
import com.gbros.tabslite.ui.search.TabSearchBarViewModel

/**
 * The first step of writing a new tab: picking its song
 */
@Serializable
data object CreateTabRoute

fun NavController.navigateToCreateTab() {
    navigate(CreateTabRoute)
}

fun NavGraphBuilder.createTabScreen(
    onNavigateBack: () -> Unit,
    onNavigateToSongSelection: (query: String) -> Unit,
    onNavigateToAccount: () -> Unit,
) {
    composable<CreateTabRoute> {
        val app = LocalContext.current.appContainer
        val scope = rememberCoroutineScope()
        val viewModel = remember { TabSearchBarViewModel(tabs = app.tabs, nowPlaying = app.nowPlaying, scope = scope) }
        val signedInUid by app.account.signedInUid.collectAsStateWithLifecycle()

        CreateTabScreen(
            navigateBack = onNavigateBack,
            searchBarQuery = viewModel.query,
            searchBarSuggestions = viewModel.suggestions.collectAsStateWithLifecycle().value,
            onQueryChange = viewModel::onQueryChange,
            onTurnOnNowPlaying = viewModel::onTurnOnNowPlaying,
            onDismissNowPlayingBanner = viewModel::onDismissNowPlayingBanner,
            onNavigateToSongSelection = onNavigateToSongSelection,
            isSignedIn = signedInUid != null,
            onSignIn = onNavigateToAccount,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateTabScreen(
    navigateBack: () -> Unit,
    searchBarQuery: String,
    searchBarSuggestions: SearchSuggestionsUiState,
    onQueryChange: (newQuery: String) -> Unit,
    onTurnOnNowPlaying: () -> Unit,
    onDismissNowPlayingBanner: () -> Unit,
    onNavigateToSongSelection: (query: String) -> Unit,
    isSignedIn: Boolean = true,
    onSignIn: () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Create New Tab") },
                navigationIcon = {
                    IconButton(onClick = navigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .padding(16.dp)
        ) {
            if (!isSignedIn) {
                SignInToSubmitCard(onSignIn = onSignIn, modifier = Modifier.padding(bottom = 16.dp))
            }

            // Flow/Stepper UI
            Step(
                stepNumber = "1",
                title = "Select a song",
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                isActive = true
            ) {
                // Content for Step 1
                Text("Note: to start with pre-filled tab content for an existing song, navigate to that song and select Edit from the options menu.")
                Spacer(Modifier.height(16.dp))
                TabsSearchBar(
                    leadingIcon = {},
                    query = searchBarQuery,
                    suggestions = searchBarSuggestions,
                    onQueryChange = onQueryChange,
                    onTurnOnNowPlaying = onTurnOnNowPlaying,
                    onDismissNowPlayingBanner = onDismissNowPlayingBanner,
                    onSearch = onNavigateToSongSelection
                )
            }

            Spacer(Modifier.height(16.dp))
            Step(
                stepNumber = "2",
                title = "Write the song",
                icon = Icons.Default.Edit,
                isActive = false
            ) {}
            Spacer(Modifier.height(16.dp))
            Step(
                stepNumber = "3",
                title = "Confirm and submit",
                icon = Icons.Default.Check,
                isActive = false
            ) {}
        }
    }
}

@Composable
private fun Step(
    stepNumber: String,
    title: String,
    icon: ImageVector,
    isActive: Boolean,
    content: @Composable () -> Unit
) {
    val cardColors = if (isActive) {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    } else {
        CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
            contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isActive) 4.dp else 1.dp),
        colors = cardColors
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = title)
                Spacer(Modifier.width(16.dp))
                Text(
                    text = "Step $stepNumber: $title",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal
                )
            }

            if (isActive) {
                Spacer(Modifier.height(16.dp))
                content()
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun CreateTabScreenPreview() {
    AppTheme {
        CreateTabScreen(
            navigateBack = {},
            searchBarQuery = "",
            searchBarSuggestions = SearchSuggestionsUiState(),
            onQueryChange = {},
            onTurnOnNowPlaying = {},
            onDismissNowPlayingBanner = {},
            onNavigateToSongSelection = {}
        )
    }
}